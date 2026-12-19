package com.ahmed.zad

import android.content.Context
import android.net.Uri
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Exports the local database file to a user-picked destination. */
suspend fun exportDatabase(context: Context, dbPath: String, target: Uri) =
    BackupFile.exportTo(context, dbPath, target)

/**
 * Replaces the local database with a plain backup file, then stops the process.
 * The file is copied to a temp file and checked (SQLite header, integrity, Zad
 * tables, schema version and Room identity) before anything is replaced, and the
 * previous database is kept as a rollback copy until the swap succeeds. The app
 * must be reopened after a successful restore.
 *
 * Encrypted backups go through [EncryptedBackup.restore], which ends in the same
 * validation and swap.
 */
suspend fun importDatabase(context: Context, dbPath: String, source: Uri) = withContext(Dispatchers.IO) {
    val temp = File(dbPath + ".restore")
    temp.delete()
    try {
        val input = context.contentResolver.openInputStream(source)
            ?: throw IllegalStateException("cannot read")
        input.use { ins -> temp.outputStream().use { out -> ins.copyTo(out) } }
        BackupFile.validateDatabaseFile(context, temp)
        BackupFile.swapDatabase(context, dbPath, temp)
    } catch (e: Throwable) {
        temp.delete()
        throw e
    }
}
