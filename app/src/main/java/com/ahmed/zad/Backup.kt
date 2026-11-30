package com.ahmed.zad

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Exports the local database file to a user-picked destination. */
suspend fun exportDatabase(context: Context, dbPath: String, target: Uri) = withContext(Dispatchers.IO) {
    val db = ZadDatabase.get(context)
    db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
    val source = java.io.File(dbPath)
    if (!source.exists()) throw IllegalStateException("no database")
    context.contentResolver.openOutputStream(target)?.use { out ->
        source.inputStream().use { it.copyTo(out) }
    } ?: throw IllegalStateException("cannot write")
}

/**
 * Replaces the local database with a backup file, then stops the process.
 * The backup is copied to a temp file and checked (SQLite header, integrity,
 * Zad tables, schema version and Room identity) before anything is replaced.
 * The previous database is kept as a rollback copy until the swap succeeds.
 * The app must be reopened after a successful restore.
 */
suspend fun importDatabase(context: Context, dbPath: String, source: Uri) = withContext(Dispatchers.IO) {
    val temp = java.io.File(dbPath + ".restore")
    temp.delete()
    try {
        val input = context.contentResolver.openInputStream(source) ?: throw IllegalStateException("cannot read")
        input.use { ins -> temp.outputStream().use { out -> ins.copyTo(out) } }

        val header = "SQLite format 3".toByteArray()
        val head = ByteArray(header.size)
        val complete = temp.inputStream().use { ins ->
            var got = 0
            while (got < head.size) {
                val n = ins.read(head, got, head.size - got)
                if (n < 0) break
                got += n
            }
            got == head.size
        }
        if (temp.length() < 100 || !complete || !head.contentEquals(header)) {
            throw IllegalArgumentException("not a sqlite database")
        }

        val liveVersion: Int
        val liveHash: String?
        val liveDb = ZadDatabase.get(context).openHelper.readableDatabase
        liveVersion = liveDb.version
        liveHash = liveDb.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use {
            if (it.moveToFirst()) it.getString(0) else null
        }

        val check = try {
            android.database.sqlite.SQLiteDatabase.openDatabase(
                temp.absolutePath, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY
            )
        } catch (e: Exception) {
            throw IllegalArgumentException("not a valid database")
        }
        check.use { db ->
            val ok = db.rawQuery("PRAGMA integrity_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
            if (!ok) throw IllegalArgumentException("backup is damaged")
            val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
                buildSet { while (c.moveToNext()) add(c.getString(0)) }
            }
            if (!tables.containsAll(listOf("accounts", "transactions", "room_master_table"))) {
                throw IllegalArgumentException("not a Zad backup")
            }
            val version = db.version
            if (version < 1 || version > liveVersion) throw IllegalArgumentException("unsupported backup version")
            if (version == liveVersion) {
                val hash = db.rawQuery("SELECT identity_hash FROM room_master_table WHERE id = 42", null).use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
                if (hash == null || hash != liveHash) throw IllegalArgumentException("backup schema mismatch")
            }
        }
    } catch (e: Throwable) {
        temp.delete()
        throw e
    }

    // Fold the live WAL into the main file so nothing committed is lost when -wal/-shm are removed.
    // If the checkpoint fails or is blocked, abort now: nothing has been touched yet.
    try {
        val busy = ZadDatabase.get(context).openHelper.writableDatabase
            .query("PRAGMA wal_checkpoint(TRUNCATE)").use { c ->
                if (c.moveToFirst()) c.getInt(0) else 1
            }
        if (busy != 0) throw java.io.IOException("database busy, checkpoint incomplete")
    } catch (e: Throwable) {
        temp.delete()
        throw e
    }
    ZadDatabase.closeInstance()
    val dbFile = java.io.File(dbPath)
    val rollback = java.io.File(dbPath + ".prerestore")
    val wal = java.io.File(dbPath + "-wal")
    val shm = java.io.File(dbPath + "-shm")
    rollback.delete()
    val hadDb = dbFile.exists()
    try {
        if (dbFile.exists()) {
            dbFile.copyTo(rollback, overwrite = true)
            if (rollback.length() != dbFile.length()) throw java.io.IOException("rollback copy incomplete")
        }
        wal.delete()
        shm.delete()
        if (!temp.renameTo(dbFile)) {
            temp.copyTo(dbFile, overwrite = true)
            temp.delete()
        }
    } catch (e: Throwable) {
        // Put the previous database back and clear stale journal files, then restart cleanly:
        // the old database handle is already closed, so the process must not keep running.
        runCatching {
            wal.delete()
            shm.delete()
            if (rollback.exists()) rollback.copyTo(dbFile, overwrite = true)
            else if (!hadDb) dbFile.delete() // no previous database: never leave a partial file behind
            temp.delete()
        }
        // The old database handle is closed, so end the process; the rethrow only runs if the
        // kill is delayed, so the caller still sees the failure.
        android.os.Process.killProcess(android.os.Process.myPid())
        throw e
    }
    android.os.Process.killProcess(android.os.Process.myPid())
}
