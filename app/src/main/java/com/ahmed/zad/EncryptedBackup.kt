package com.ahmed.zad

import android.content.Context
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Building, checking and restoring the encrypted backups.
 *
 * Nothing here talks to the network and nothing is written in the clear: the
 * database and the receipt images go straight into the AES-256-GCM stream.
 */
internal object EncryptedBackup {

    private const val DB_NAME = "zad.db"

    data class Plan(val databaseBytes: Long, val receiptsBytes: Long, val receiptsCount: Int) {
        val totalBytes: Long get() = BackupCrypto.estimatedSize(databaseBytes, receiptsBytes)
        val includesReceipts: Boolean get() = receiptsCount > 0
    }

    /** What the backup will weigh, so the user can see it before exporting. */
    fun plan(context: Context, dbPath: String, includeReceipts: Boolean): Plan {
        val db = File(dbPath)
        val receipts = if (includeReceipts) receiptFiles(context) else emptyList()
        return Plan(
            databaseBytes = if (db.exists()) db.length() else 0L,
            receiptsBytes = receipts.sumOf { it.length() },
            receiptsCount = receipts.size,
        )
    }

    private fun receiptFiles(context: Context): List<File> {
        val dir = File(context.filesDir, "receipts")
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()?.filter { it.isFile } ?: emptyList()
    }

    private fun counts(context: Context): IntArray {
        val out = IntArray(6)
        val db = ZadDatabase.get(context).openHelper.readableDatabase
        fun count(table: String): Int =
            db.query("SELECT COUNT(*) FROM $table").use { if (it.moveToFirst()) it.getInt(0) else 0 }
        out[0] = count("accounts")
        out[1] = count("transactions")
        out[2] = count("debts")
        out[3] = count("obligation_occurrences")
        out[4] = count("financial_plans")
        out[5] = 0
        return out
    }

    private fun schema(context: Context): Pair<Int, String?> {
        val db = ZadDatabase.get(context).openHelper.readableDatabase
        val hash = db.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        return db.version to hash
    }

    private fun versionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    }.getOrDefault("?")

    /**
     * Writes one encrypted backup to [output]. [dbPath] is the live database file;
     * it is checkpointed first so nothing that was committed is left in the WAL.
     */
    suspend fun write(
        context: Context,
        dbPath: String,
        password: CharArray,
        includeReceipts: Boolean,
        secretsFound: Int,
        output: OutputStream,
    ): BackupCrypto.Manifest = withContext(Dispatchers.IO) {
        ZadDatabase.get(context).openHelper.writableDatabase
            .query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        val dbFile = File(dbPath)
        if (!dbFile.exists()) throw IllegalStateException("مفيش قاعدة بيانات تتصدّر")

        val receipts = if (includeReceipts) receiptFiles(context) else emptyList()
        val zip = if (receipts.isEmpty()) null else File.createTempFile("zad-receipts", ".zip", context.cacheDir)
        try {
            if (zip != null) {
                zip.outputStream().use { out ->
                    ZipOutputStream(out).use { zos ->
                        for (file in receipts) {
                            zos.putNextEntry(ZipEntry(file.name))
                            file.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                }
            }
            val (schemaVersion, identityHash) = schema(context)
            val counted = counts(context)
            val manifest = BackupCrypto.Manifest(
                createdAt = System.currentTimeMillis(),
                appVersion = versionName(context),
                schemaVersion = schemaVersion,
                identityHash = identityHash,
                databaseBytes = dbFile.length(),
                receiptsBytes = zip?.length() ?: 0L,
                receiptsCount = receipts.size,
                includesReceipts = zip != null,
                accounts = counted[0],
                transactions = counted[1],
                debts = counted[2],
                obligations = counted[3],
                plans = counted[4],
                secretsFound = secretsFound,
            )
            val json = manifest.toJson().toByteArray(Charsets.UTF_8)
            BackupCrypto.write(
                output,
                password,
                if (zip != null) BackupCrypto.FLAG_RECEIPTS else 0,
            ) { encrypted ->
                BackupCrypto.writePayloadLength(encrypted, json.size)
                encrypted.write(json)
                dbFile.inputStream().use { it.copyTo(encrypted) }
                zip?.inputStream()?.use { it.copyTo(encrypted) }
            }
            manifest
        } finally {
            zip?.delete()
        }
    }

    /**
     * Reads the manifest and decrypts the whole payload to verify the GCM tag, so
     * a damaged or edited file is caught here rather than during a restore. The
     * live database is not touched.
     */
    suspend fun inspect(file: File, password: CharArray): BackupCrypto.Manifest = withContext(Dispatchers.IO) {
        val header = BackupCrypto.readHeader(file)
        file.inputStream().use { raw ->
            raw.skipFully(8 + 1 + 1 + header.salt.size + header.iv.size)
            BackupCrypto.read(raw, password, header).use { payload ->
                val length = BackupCrypto.readPayloadLength(payload)
                if (length <= 0 || length > 1_000_000) throw IllegalArgumentException("ترويسة النسخة تالفة")
                val json = ByteArray(length)
                readFully(payload, json)
                val manifest = BackupCrypto.Manifest.fromJson(String(json, Charsets.UTF_8))
                // Consume the rest: the tag is only checked at the end of the stream.
                val buffer = ByteArray(64 * 1024)
                while (payload.read(buffer) >= 0) { /* verify */ }
                manifest
            }
        }
    }

    /**
     * Restores a backup over the live database. The decrypted file is validated
     * exactly like a plain restore (SQLite header, integrity, Zad tables, schema
     * version and Room identity) before anything is replaced.
     */
    suspend fun restore(
        context: Context,
        dbPath: String,
        file: File,
        password: CharArray,
        includeReceipts: Boolean,
    ) = withContext(Dispatchers.IO) {
        val header = BackupCrypto.readHeader(file)
        val temp = File(dbPath + ".restore")
        temp.delete()
        var zipTemp: File? = null
        try {
            file.inputStream().use { raw ->
                raw.skipFully(8 + 1 + 1 + header.salt.size + header.iv.size)
                BackupCrypto.read(raw, password, header).use { payload ->
                    val length = BackupCrypto.readPayloadLength(payload)
                    if (length <= 0 || length > 1_000_000) throw IllegalArgumentException("ترويسة النسخة تالفة")
                    val json = ByteArray(length)
                    readFully(payload, json)
                    val manifest = BackupCrypto.Manifest.fromJson(String(json, Charsets.UTF_8))
                    temp.outputStream().use { out -> copyExactly(payload, out, manifest.databaseBytes) }
                    if (manifest.includesReceipts && includeReceipts) {
                        zipTemp = File.createTempFile("zad-restore", ".zip", context.cacheDir)
                        zipTemp.outputStream().use { out -> payload.copyTo(out) }
                    } else {
                        // Drain so the GCM tag is checked even when receipts are skipped.
                        val buffer = ByteArray(64 * 1024)
                        while (payload.read(buffer) >= 0) { /* verify */ }
                    }
                }
            }
            BackupFile.validateDatabaseFile(context, temp)
            BackupFile.installReceipts(context, zipTemp)
            BackupFile.swapDatabase(context, dbPath, temp)
        } catch (e: Throwable) {
            temp.delete()
            zipTemp?.delete()
            throw e
        }
    }

    private fun copyExactly(input: InputStream, output: OutputStream, bytes: Long) {
        var left = bytes
        val buffer = ByteArray(64 * 1024)
        while (left > 0) {
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            if (n < 0) throw IllegalArgumentException("النسخة ناقصة")
            output.write(buffer, 0, n)
            left -= n
        }
    }

    private fun readFully(input: InputStream, target: ByteArray) {
        var got = 0
        while (got < target.size) {
            val n = input.read(target, got, target.size - got)
            if (n < 0) throw IllegalArgumentException("النسخة ناقصة")
            got += n
        }
    }

    private fun InputStream.skipFully(count: Int) {
        var left = count.toLong()
        while (left > 0) {
            val skipped = skip(left)
            if (skipped <= 0) throw IllegalArgumentException("النسخة ناقصة")
            left -= skipped
        }
    }
}
