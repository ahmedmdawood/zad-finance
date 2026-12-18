package com.ahmed.zad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

data class ZadReleaseNotes(val code: Long, val version: String, val items: List<String>)

internal val zadReleaseNotes = listOf(
    ZadReleaseNotes(21, "٢٫٠٫٩", listOf(
        "كارت الرئيسية بقى ٣ أوجه: الكارت الرئيسي، حساباتك، وتوتال المصاريف.",
        "وجه المصاريف بيعرض مصاريف فترة تختارها من جوه الكارت، والاختيار بيتحفظ.",
        "الافتراضي آخر ٣٠ يوم، ولو الفترة فاضية بيقولك كده بدل ما يعرض صفر.",
    )),
    ZadReleaseNotes(20, "٢٫٠٫٨", listOf(
        "زر «رجّع» خمس ثواني بعد أي حفظ أو تعديل أو حذف، في التطبيق ومن الإدخال السريع.",
        "تنبيه عند ٧٥٪ و٩٠٪ من ميزانية الشهر، مرة واحدة لكل عتبة.",
        "ميزانية يومية: الباقي من الشهر مقسوم على الأيام المتبقية.",
        "ملخص أسبوعي أغنى: مقارنة بالأسبوع اللي فات وأيام من غير تسجيل.",
        "إغلاق الشهر يدوي مع مقارنة محفوظة بالفئات اللي زادت والجديدة.",
    )),
    ZadReleaseNotes(19, "٢٫٠٫٧", listOf(
        "المبالغ الكبيرة بتظهر أوضح في الودجتس، وترتيب الاسم والمبلغ اتصحّح.",
        "اتصلح حساب توقع مصاريف آخر الشهر ودقة المبالغ في تصدير CSV.",
    )),
    ZadReleaseNotes(18, "٢٫٠٫٦", listOf(
        "عدّل خططك وتخصيصاتها أو احذفها، من غير حذف المصاريف المسجلة.",
        "صحّح الديون ودفعاتها والالتزامات ودفعها من شاشاتها، وارجع عن تخطي أي استحقاق.",
        "عدّل تاريخ الحركة من السجل، واسم ورمز الفئات وأنواع الحسابات المخصصة.",
    )),
    ZadReleaseNotes(17, "٢٫٠٫٥", listOf(
        "١٢ ودجت للشاشة الرئيسية، منها لوحة تسجيل المصروف وملخص اليوم.",
        "تسجيل سريع وتذكير مسائي بعدد المصاريف وإجماليها واقتراح محلي للمصاريف المتكررة.",
        "أيقونة زاد البنفسجية الجديدة.",
    )),
)

internal fun newReleaseNotes(code: Long, seen: Long, isUpdate: Boolean): List<ZadReleaseNotes> = when {
    seen >= code || (seen == 0L && !isUpdate) -> emptyList()
    seen == 0L -> zadReleaseNotes.firstOrNull { it.code <= code }?.let(::listOf).orEmpty()
    else -> zadReleaseNotes.filter { it.code in (seen + 1)..code }
}

@Composable
internal fun WhatsNewDialog(releases: List<ZadReleaseNotes>, done: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text("الجديد في زاد", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 390.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                releases.forEach { release ->
                    Text("إصدار ${release.version}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    release.items.forEachIndexed { index, item -> Text("${arabicDigits((index + 1).toString())}. $item") }
                }
            }
        },
        confirmButton = { Button(onClick = done) { Text("تمام") } },
    )
}
