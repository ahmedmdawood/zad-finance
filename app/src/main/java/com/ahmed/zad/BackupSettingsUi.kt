package com.ahmed.zad

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The encrypted backup section in Settings: password, one-off export, restore,
 * integrity check, and the scheduled copy into a folder the user picks.
 */
@Composable
fun EncryptedBackupSettings(vm: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { ZadPrefs(context) }
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var includeReceipts by remember { mutableStateOf(prefs.backupIncludeReceipts) }
    var scheduled by remember { mutableStateOf(BackupScheduler.isEnabled(context)) }
    var pendingExport by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf(false) }

    val plan = remember(includeReceipts) {
        runCatching { EncryptedBackup.plan(context, vm.dbPath(), includeReceipts) }.getOrNull()
    }

    fun passwordOrNull(): CharArray? {
        if (password.length < 6) {
            status = "كلمة السر لازم ٦ حروف على الأقل"
            return null
        }
        return password.toCharArray()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pass = passwordOrNull() ?: return@rememberLauncherForActivityResult
        busy = true
        status = ""
        scope.launch {
            status = try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        EncryptedBackup.write(
                            context, vm.dbPath(), pass, includeReceipts,
                            vm.foundSecrets.value.size, out,
                        )
                    } ?: throw IllegalStateException("مش قادر أكتب الملف")
                }
                "اتحفظت النسخة المشفّرة."
            } catch (e: Throwable) {
                "فشل النسخ: ${e.message ?: "خطأ غير متوقع"}"
            }
            busy = false
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pass = passwordOrNull() ?: return@rememberLauncherForActivityResult
        busy = true
        status = ""
        scope.launch {
            status = try {
                val file = withContext(Dispatchers.IO) {
                    val temp = File(context.cacheDir, "zad-restore-source.zadbak")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        temp.outputStream().use { input.copyTo(it) }
                    } ?: throw IllegalStateException("مش قادر أقرأ الملف")
                    temp
                }
                EncryptedBackup.inspect(file, pass)
                EncryptedBackup.restore(context, vm.dbPath(), file, pass, includeReceipts)
                "تمت الاستعادة. افتح زاد من جديد."
            } catch (e: Throwable) {
                "فشل الاستعادة: ${e.message ?: "خطأ غير متوقع"}"
            }
            busy = false
        }
    }

    val verifyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pass = passwordOrNull() ?: return@rememberLauncherForActivityResult
        busy = true
        status = ""
        scope.launch {
            status = try {
                val manifest = withContext(Dispatchers.IO) {
                    val temp = File(context.cacheDir, "zad-verify.zadbak")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        temp.outputStream().use { input.copyTo(it) }
                    } ?: throw IllegalStateException("مش قادر أقرأ الملف")
                    EncryptedBackup.inspect(temp, pass).also { temp.delete() }
                }
                val whenText = Instant.ofEpochMilli(manifest.createdAt)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                buildString {
                    appendLine("النسخة سليمة ✓")
                    appendLine("التاريخ: $whenText")
                    appendLine("إصدار التطبيق: ${manifest.appVersion}")
                    appendLine("الحسابات: ${manifest.accounts} · الحركات: ${manifest.transactions}")
                    appendLine("الديون: ${manifest.debts} · الالتزامات: ${manifest.obligations} · الخطط: ${manifest.plans}")
                    appendLine("الأسرار المكتشفة: ${manifest.secretsFound}")
                    append(if (manifest.includesReceipts) "صور الفواتير: ${manifest.receiptsCount} صورة" else "من غير صور فواتير")
                }
            } catch (e: Throwable) {
                "النسخة مش سليمة: ${e.message ?: "الملف تالف أو كلمة السر غلط"}"
            }
            busy = false
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pass = passwordOrNull() ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        BackupScheduler.enable(context, uri, pass)
        scheduled = true
        status = "النسخ المجدول اتفعّل: يومي (آخر ٧) وأسبوعي (آخر ٤) في الفولدر اللي اخترته."
    }

    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("نسخة مشفّرة", fontWeight = FontWeight.SemiBold)
        Text(
            "النسخة بتتشفّر بكلمة سر انت تختارها (AES-256-GCM). من غيرها الملف مش بيتقرا، ومفيش أي حاجة بتطلع على الإنترنت.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it.take(64) },
            label = { Text("كلمة سر النسخة") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("شمل صور الفواتير", fontSize = 13.sp, modifier = Modifier.weight(1f))
            Switch(checked = includeReceipts, onCheckedChange = {
                includeReceipts = it
                prefs.backupIncludeReceipts = it
            })
        }
        if (plan != null) {
            Text(
                "الحجم المتوقع: ${formatBytes(plan.totalBytes)}" +
                    if (plan.includesReceipts) " (فيهم ${plan.receiptsCount} صورة فاتورة)" else "",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    pendingExport = true
                    runCatching { exportLauncher.launch("zad-backup.zadbak") }.onFailure {
                        pendingExport = false
                        status = "مفيش تطبيق ملفات على الجهاز"
                    }
                },
                enabled = !busy,
                modifier = Modifier.weight(1f),
            ) { Text("نسخة مشفّرة", fontSize = 13.sp) }
            OutlinedButton(
                onClick = {
                    pendingRestore = true
                    runCatching { restoreLauncher.launch(arrayOf("*/*")) }.onFailure {
                        pendingRestore = false
                        status = "مفيش تطبيق ملفات على الجهاز"
                    }
                },
                enabled = !busy,
                modifier = Modifier.weight(1f),
            ) { Text("استعادة", fontSize = 13.sp) }
        }
        OutlinedButton(
            onClick = { runCatching { verifyLauncher.launch(arrayOf("*/*")) } },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("تحقق من سلامة نسخة", fontSize = 13.sp) }

        Text("النسخ المجدول", fontWeight = FontWeight.SemiBold)
        Text(
            "اختار فولدر (بطاقة الذاكرة أو فولدر محلي بيزامن نفسه مع درايف أو OneDrive). زاد بيكتب نسخة مشفّرة كل يوم وكل أسبوع جواه.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { runCatching { folderLauncher.launch(null) } },
                enabled = !busy,
                modifier = Modifier.weight(1f),
            ) { Text(if (scheduled) "تغيير الفولدر" else "اختار فولدر", fontSize = 13.sp) }
            if (scheduled) {
                TextButton(onClick = {
                    BackupScheduler.disable(context)
                    scheduled = false
                    status = "النسخ المجدول اتوقف، وكلمة السر المحفوظة اتشالت."
                }) { Text("إيقاف", fontSize = 13.sp) }
            }
        }
        val lastRun = prefs.lastScheduledBackupAt
        Text(
            if (lastRun > 0) {
                "آخر نسخة مجدولة: " + Instant.ofEpochMilli(lastRun).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            } else {
                "لسه مفيش نسخة مجدولة اتعملت."
            },
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (status.isNotBlank()) Text(status, fontSize = 12.sp)
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f ميجا", bytes / 1024.0 / 1024.0)
    bytes >= 1024L -> String.format(java.util.Locale.US, "%.0f كيلو", bytes / 1024.0)
    else -> "$bytes بايت"
}
