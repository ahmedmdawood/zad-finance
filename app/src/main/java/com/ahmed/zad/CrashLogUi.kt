package com.ahmed.zad

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Settings row that opens the local crash report. */
@Composable
fun CrashLogSettingsCard() {
    val context = LocalContext.current
    val report = remember { CrashLog.read(context) }
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (report == null) "مفيش عطل مسجل على الجهاز."
            else "في تقرير لعطل حصل على الجهاز، من غير أي مبالغ أو أسماء حسابات أو رسائل بنكية.",
            fontSize = 13.sp,
        )
        Text(
            "التقرير بيتحفظ على جهازك بس، ومحدش بيشوفه غيرك لما تبعته بنفسك.",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Full screen: the last crash with a copy button and a share button. */
@Composable
fun CrashLogScreen(vm: MainViewModel) {
    val context = LocalContext.current
    var report by remember { mutableStateOf(CrashLog.read(context)) }
    var status by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "آخر عطل محلي",
                fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { vm.closeOverlay() }) { Text("رجوع") }
        }

        val text = report
        if (text == null) {
            Text("مفيش عطل مسجل. لو البرنامج قفل فجأة، هيتكتب هنا تلقائيًا.", fontSize = 13.sp)
        } else {
            Text(
                "ده تقرير تقني بحت: إصدار التطبيق ورقم البناء، طراز الجهاز، إصدار أندرويد، وقت العطل، ونص الاستثناء مع مسار التنفيذ. مفيش أي مبلغ أو اسم حساب أو فئة أو نص رسالة بنكية.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("ZAD crash report", text))
                    status = "اتنسخ التقرير."
                }) { Text("نسخ التقرير") }
                Button(onClick = {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "تقرير عطل زاد")
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(share, "مشاركة التقرير عبر"))
                }) { Text("مشاركة") }
            }
            if (status.isNotBlank()) Text(status, fontSize = 12.sp)
        }
    }
}
