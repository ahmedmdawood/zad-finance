package com.ahmed.zad

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The plain-database half of backup and restore: validation, the swap, and the
 * receipt images. The encrypted container in [EncryptedBackup] reuses all of it.
 */
internal object BackupFile {

    private const val SQLITE_HEADER = "SQLite format 3"

    /** Throws with a readable reason if [file] is not a Zad database this app can open. */
    fun validateDatabaseFile(context: Context, file: File) {
        if (file.length() < 100) throw IllegalArgumentException("الملف فاضي أو ناقص")
        val header = SQLITE_HEADER.toByteArray(Charsets.US_ASCII)
        val head = ByteArray(header.size)
        val complete = file.inputStream().use { input ->
            var got = 0
            while (got < head.size) {
                val n = input.read(head, got, head.size - got)
                if (n < 0) break
                got += n
            }
            got == head.size
        }
        if (!complete || !head.contentEquals(header)) {
            throw IllegalArgumentException("الملف ده مش قاعدة بيانات زاد")
        }

        val live = ZadDatabase.get(context).openHelper.readableDatabase
        val liveVersion = live.version
        val liveHash = live.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use {
            if (it.moveToFirst()) it.getString(0) else null
        }

        val check = try {
            android.database.sqlite.SQLiteDatabase.openDatabase(
                file.absolutePath, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY,
            )
        } catch (e: Exception) {
            throw IllegalArgumentException("قاعدة البيانات تالفة")
        }
        check.use { db ->
            val ok = db.rawQuery("PRAGMA integrity_check", null).use {
                it.moveToFirst() && it.getString(0) == "ok"
            }
            if (!ok) throw IllegalArgumentException("النسخة تالفة")
            val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
                buildSet { while (c.moveToNext()) add(c.getString(0)) }
            }
            if (!tables.containsAll(listOf("accounts", "transactions", "room_master_table"))) {
                throw IllegalArgumentException("دي مش نسخة زاد")
            }
            val version = db.version
            if (version < 1 || version > liveVersion) throw IllegalArgumentException("إصدار النسخة غير مدعوم")
            if (version == liveVersion) {
                val hash = db.rawQuery("SELECT identity_hash FROM room_master_table WHERE id = 42", null).use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
                if (hash == null || hash != liveHash) throw IllegalArgumentException("مخطط النسخة مختلف عن الحالي")
            }
        }
    }

    /**
     * Replaces the live database with [source], keeping a rollback copy until the
     * swap succeeds. The process is killed afterwards so no stale handle survives.
     */
    fun swapDatabase(context: Context, dbPath: String, source: File) {
        val busy = ZadDatabase.get(context).openHelper.writableDatabase
            .query("PRAGMA wal_checkpoint(TRUNCATE)").use { c ->
                if (c.moveToFirst()) c.getInt(0) else 1
            }
        if (busy != 0) throw java.io.IOException("قاعدة البيانات مشغولة، جرّب تاني")
        ZadDatabase.closeInstance()
        val dbFile = File(dbPath)
        val rollback = File(dbPath + ".prerestore")
        val wal = File(dbPath + "-wal")
        val shm = File(dbPath + "-shm")
        rollback.delete()
        val hadDb = dbFile.exists()
        try {
            if (dbFile.exists()) {
                dbFile.copyTo(rollback, overwrite = true)
                if (rollback.length() != dbFile.length()) throw java.io.IOException("نسخة الرجوع ناقصة")
            }
            wal.delete()
            shm.delete()
            if (!source.renameTo(dbFile)) {
                source.copyTo(dbFile, overwrite = true)
                source.delete()
            }
        } catch (e: Throwable) {
            runCatching {
                wal.delete()
                shm.delete()
                if (rollback.exists()) rollback.copyTo(dbFile, overwrite = true)
                else if (!hadDb) dbFile.delete()
                source.delete()
            }
            android.os.Process.killProcess(android.os.Process.myPid())
            throw e
        }
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    /** Unpacks the receipt images from a restored archive, replacing the folder. */
    fun installReceipts(context: Context, zip: File?) {
        if (zip == null || !zip.exists()) return
        val dir = File(context.filesDir, "receipts")
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        ZipInputStream(zip.inputStream()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = File(entry.name).name
                if (name.isNotBlank() && !entry.isDirectory) {
                    File(dir, name).outputStream().use { out -> zis.copyTo(out) }
                }
                zis.closeEntry()
            }
        }
        zip.delete()
    }

    suspend fun exportTo(context: Context, dbPath: String, target: Uri) = withContext(Dispatchers.IO) {
        val db = ZadDatabase.get(context)
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        val source = File(dbPath)
        if (!source.exists()) throw IllegalStateException("no database")
        context.contentResolver.openOutputStream(target)?.use { out ->
            source.inputStream().use { it.copyTo(out) }
        } ?: throw IllegalStateException("cannot write")
    }
}
