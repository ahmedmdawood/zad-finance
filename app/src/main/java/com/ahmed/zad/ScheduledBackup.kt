package com.ahmed.zad

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Scheduled encrypted backups, written into one folder the user picks through the
 * Storage Access Framework.
 *
 * ZAD itself never asks for a server: the folder can be on the SD card, or a local
 * folder that Google Drive, OneDrive, Nextcloud or Syncthing already syncs. The
 * app only writes files into it, which is why it still needs no internet
 * permission of its own.
 *
 * Rotation keeps the last 7 daily files and the last 4 weekly files.
 */
internal class ScheduledBackupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val prefs = ZadPrefs(context)
        val tree = prefs.backupTreeUri ?: return Result.success()
        val password = BackupPasswordStore.read(context) ?: return Result.failure()
        val weekly = inputData.getBoolean(KEY_WEEKLY, false)
        return try {
            val folder = DocumentFile.fromTreeUri(context, Uri.parse(tree))
                ?: return Result.failure()
            val temp = File(context.cacheDir, "zad-scheduled.zadbak")
            temp.delete()
            try {
                temp.outputStream().use { out ->
                    EncryptedBackup.write(
                        context,
                        context.getDatabasePath("zad.db").absolutePath,
                        password,
                        prefs.backupIncludeReceipts,
                        foundSecrets(context),
                        out,
                    )
                }
                rotate(folder, weekly)
                val name = if (weekly) weeklyName() else dailyName()
                val document = folder.createFile("application/octet-stream", name)
                    ?: return Result.retry()
                context.contentResolver.openOutputStream(document.uri)?.use { out ->
                    temp.inputStream().use { it.copyTo(out) }
                } ?: return Result.retry()
            } finally {
                temp.delete()
            }
            prefs.lastScheduledBackupAt = System.currentTimeMillis()
            Result.success()
        } catch (e: Throwable) {
            Result.retry()
        }
    }

    private fun foundSecrets(context: Context): Int =
        ZadPrefs(context).foundSecretsCsv.split(',').count { it.isNotBlank() }

    private fun dailyName(): String =
        "zad-daily-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + ".zadbak"

    private fun weeklyName(): String {
        val week = LocalDate.now().get(WeekFields.ISO.weekOfWeekBasedYear())
        val year = LocalDate.now().get(WeekFields.ISO.weekBasedYear())
        return "zad-weekly-%04d-W%02d.zadbak".format(Locale.US, year, week)
    }

    /** Deletes the oldest files beyond the retention count for this cadence. */
    private fun rotate(folder: DocumentFile, weekly: Boolean) {
        val prefix = if (weekly) "zad-weekly-" else "zad-daily-"
        val keep = if (weekly) WEEKLY_KEEP else DAILY_KEEP
        val existing = folder.listFiles()
            .filter { it.name?.startsWith(prefix) == true }
            .sortedBy { it.name }
        if (existing.size < keep) return
        for (document in existing.dropLast(keep - 1)) document.delete()
    }

    companion object {
        const val KEY_WEEKLY = "weekly"
        const val DAILY_KEEP = 7
        const val WEEKLY_KEEP = 4
    }
}

internal object BackupScheduler {

    private const val DAILY_WORK = "zad-backup-daily"
    private const val WEEKLY_WORK = "zad-backup-weekly"

    /** Turns scheduled backups on for the chosen folder and keeps the password safely. */
    fun enable(context: Context, treeUri: Uri, password: CharArray) {
        BackupPasswordStore.save(context, password)
        ZadPrefs(context).backupTreeUri = treeUri.toString()
        val constraints = Constraints.Builder().setRequiresBatteryNotLow(true).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            DAILY_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<ScheduledBackupWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build(),
        )
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WEEKLY_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<ScheduledBackupWorker>(7, TimeUnit.DAYS)
                .setConstraints(constraints)
                .setInputData(androidx.work.workDataOf(ScheduledBackupWorker.KEY_WEEKLY to true))
                .build(),
        )
    }

    fun disable(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(DAILY_WORK)
        WorkManager.getInstance(context).cancelUniqueWork(WEEKLY_WORK)
        ZadPrefs(context).backupTreeUri = null
        BackupPasswordStore.clear(context)
    }

    fun isEnabled(context: Context): Boolean = ZadPrefs(context).backupTreeUri != null
}
