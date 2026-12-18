package com.ahmed.zad

import java.time.LocalDate
import java.time.ZoneId

internal const val SECRET_TOTAL = 50
internal const val SECRET_HINTS_TOTAL = 10
internal const val SECRET_GATE_PHRASE = "يارب احمد يجيب gpa 4"

/** Where a secret lives in the app, so the guide can group secrets by screen. */
internal enum class SecretGroup(val label: String) {
    HOME("الرئيسية"),
    NOTES("الملاحظات المثبتة"),
    LOG("السجل"),
    ADD("إضافة حركة"),
    REPORTS("التقارير"),
    DEBTS("الديون والالتزامات"),
    PLANS("الخطط"),
    SETTINGS("الإعدادات"),
    WIDGETS("الودجتس"),
    SEARCH("البحث"),
    START("شاشة الترحيب"),
}

/** How the secret is triggered, which also decides how its hint sentence is built. */
internal enum class SecretKind(val connector: String) {
    TAP("على"),
    LONG_PRESS("على"),
    SWIPE("من"),
    TYPE("في"),
    AMOUNT("في"),
    SAVE("في"),
    STATE(""),
}

/**
 * One record per secret, and the only place a secret is described: id, name, screen, element,
 * the action and its count/text, and the hint built from those same fields. The in-app hints and
 * the printed guide both read this list, so a guide can never drift from what the code does.
 */
internal data class ZadSecret(
    val id: Int,
    val title: String,
    val group: SecretGroup,
    val screen: String,
    val element: String,
    val action: String,
    val kind: SecretKind,
    val count: Int = 0,
    val text: String? = null,
) {
    /** The hint shown in the app, generated from the fields above. */
    val hint: String
        get() = when {
            element.isBlank() -> "$action."
            kind.connector.isBlank() -> "$action في $screen."
            else -> "$action ${kind.connector} $element."
        }
}

/** Trimmed, digit-normalised, single-spaced and lower-cased, so Arabic and Latin typing both match. */
internal fun normalizeSecretInput(text: String): String =
    latinDigits(text).trim().replace(Regex("\\s+"), " ").lowercase()

internal fun isSecretGatePhrase(text: String): Boolean =
    normalizeSecretInput(text) == normalizeSecretInput(SECRET_GATE_PHRASE)

/** The developer's birthday, accepted as 15/2/2008 in any of the separators and digit sets. */
internal fun isBirthdaySecret(text: String): Boolean {
    val parts = latinDigits(text).trim().replace('-', '/').replace('.', '/').split('/').filter { it.isNotBlank() }
    if (parts.size != 3) return false
    val day = parts[0].trim().toIntOrNull() ?: return false
    val month = parts[1].trim().toIntOrNull() ?: return false
    val year = parts[2].trim().toIntOrNull() ?: return false
    return day == 15 && month == 2 && year == 2008
}

/** Whole calendar years between two dates, counted the way people count birthdays. */
internal fun ageOn(birth: LocalDate, today: LocalDate): Int {
    var years = today.year - birth.year
    if (today.monthValue < birth.monthValue ||
        (today.monthValue == birth.monthValue && today.dayOfMonth < birth.dayOfMonth)
    ) years -= 1
    return years
}

internal fun developerAge(today: LocalDate = LocalDate.now(ZoneId.systemDefault())): Int =
    ageOn(LocalDate.of(2008, 2, 15), today)

/** The counter-aware line under secret 50's main message. */
internal fun secretFiftyCounterLine(found: Int, total: Int = SECRET_TOTAL): String = when {
    found <= 1 -> "دي أول مرة تلاقي سر، لسه فاضل ${arabicDigits((total - 1).toString())}"
    found >= total -> "خلّصت كل الأسرار، ${arabicDigits(total.toString())} من ${arabicDigits(total.toString())}"
    else -> "بقى عندك ${arabicDigits(found.toString())} من ${arabicDigits(total.toString())}، " +
        "فاضل ${arabicDigits((total - found).toString())}"
}

/** Fifty findable secrets. This list is the single source for the app and for the printed guide. */
internal val zadSecrets: List<ZadSecret> = listOf(
    ZadSecret(1, "مؤسس زاد", SecretGroup.HOME, "كارت الرئيسية", "اسم «زاد»", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(2, "زاد من أول يوم", SecretGroup.HOME, "كارت الرئيسية", "الشعار", "١٠ دوسات", SecretKind.TAP, count = 10),
    ZadSecret(3, "كشف يومك", SecretGroup.HOME, "كارت الرئيسية", "كلمة «النهارده»", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(4, "اليومي المسموح", SecretGroup.HOME, "كارت الرئيسية", "سطر «المتبقي من ميزانيتك الشهرية»", "دوسة مطوّلة", SecretKind.LONG_PRESS),
    ZadSecret(5, "إطار البروفايل", SecretGroup.HOME, "كارت الرئيسية", "صورتك", "٥ دوسات", SecretKind.TAP, count = 5),
    ZadSecret(6, "أزرار ملوّنة", SecretGroup.HOME, "كارت الرئيسية", "عنوان «إجراءات سريعة»", "دوسة مطوّلة", SecretKind.LONG_PRESS),
    ZadSecret(7, "حكمة الرزق", SecretGroup.HOME, "كارت الرئيسية", "تنبيه الميزانية لما يظهر", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(8, "يوم كامل", SecretGroup.HOME, "الرئيسية", "أعلى الرئيسية", "اسحب لأسفل ٣ مرات في نفس اليوم", SecretKind.SWIPE, count = 3),
    ZadSecret(9, "الطبقة المخفية", SecretGroup.SEARCH, "بحث السجل", "", "اكتب «كل حاجة»", SecretKind.TYPE, text = "كل حاجة"),
    ZadSecret(10, "آلة الزمن", SecretGroup.LOG, "السجل بالكامل", "تاريخ أي حركة", "دوسة مطوّلة", SecretKind.LONG_PRESS),
    ZadSecret(11, "دفتر زاد", SecretGroup.LOG, "السجل بالكامل", "عنوان «السجل بالكامل»", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(12, "مؤرخ القهوة", SecretGroup.SEARCH, "بحث السجل", "", "ابحث «قهوة» ٥ مرات في يوم واحد", SecretKind.TYPE, count = 5, text = "قهوة"),
    ZadSecret(13, "الحركة المحبوبة", SecretGroup.LOG, "السجل بالكامل", "أي حركة", "٧ دوسات", SecretKind.TAP, count = 7),
    ZadSecret(14, "أول صفحة", SecretGroup.LOG, "السجل بالكامل", "السجل", "انزل لآخر السجل لحد أقدم حركة", SecretKind.SWIPE),
    ZadSecret(15, "فين فلوسي", SecretGroup.SEARCH, "بحث السجل", "", "اكتب «فين فلوسي»", SecretKind.TYPE, text = "فين فلوسي"),
    ZadSecret(16, "الوضع المخفي", SecretGroup.LOG, "السجل بالكامل", "سطر الشرح اللي تحت العنوان", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(17, "نبض الشهور", SecretGroup.REPORTS, "التقارير", "عنوان «مقارنة الشهور»", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(18, "متوسط الفئة", SecretGroup.REPORTS, "التقارير", "عنوان «أعلى الفئات هذا الشهر»", "دوسة مطوّلة", SecretKind.LONG_PRESS),
    ZadSecret(19, "الرسم الراقص", SecretGroup.REPORTS, "التقارير", "أي عمود في المقارنة", "٥ دوسات", SecretKind.TAP, count = 5),
    ZadSecret(20, "نسبة من دخلك", SecretGroup.REPORTS, "التقارير", "عنوان «أعلى الفئات هذا الشهر»", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(21, "محقق مصاريف", SecretGroup.REPORTS, "التقارير", "", "اسحب سريع ٥ مرات", SecretKind.SWIPE, count = 5),
    ZadSecret(22, "التقرير السري", SecretGroup.REPORTS, "التقارير", "عنوان «التقارير»", "٧ دوسات", SecretKind.TAP, count = 7),
    ZadSecret(23, "شرح العتبات", SecretGroup.REPORTS, "التقارير", "أي شريط نسبة", "دوسة مطوّلة", SecretKind.LONG_PRESS),
    ZadSecret(24, "أصغر مبلغ", SecretGroup.ADD, "شاشة الإضافة", "خانة المبلغ", "احفظ حركة بأصغر مبلغ ممكن (قرش واحد)", SecretKind.STATE),
    ZadSecret(25, "الصدقة", SecretGroup.ADD, "شاشة الإضافة", "خانة المبلغ", "اكتب مبلغ ٧٧٧", SecretKind.AMOUNT, text = "777"),
    ZadSecret(26, "أرقام من أول يوم", SecretGroup.ADD, "شاشة الإضافة", "خانة المبلغ", "اكتب مبلغ ١٢٣٤", SecretKind.AMOUNT, text = "1234"),
    ZadSecret(27, "الآلة الحاسبة", SecretGroup.ADD, "شاشة الإضافة", "خانة المبلغ", "اكتب تعبير زي ١+١", SecretKind.TYPE, text = "1+1"),
    ZadSecret(28, "لون المصروف", SecretGroup.HOME, "الرئيسية", "زرار «مصروف» في إجراءات سريعة", "دوسة مطوّلة", SecretKind.LONG_PRESS),
    ZadSecret(29, "المراجعة قبل الحفظ", SecretGroup.ADD, "شاشة الإضافة", "زر الحفظ", "دوسة مطوّلة", SecretKind.LONG_PRESS),
    ZadSecret(30, "يوم مزدحم", SecretGroup.ADD, "شاشة الإضافة", "", "سجّل ١٠ حركات في يوم واحد", SecretKind.STATE, count = 10),
    ZadSecret(31, "نص مليون", SecretGroup.ADD, "شاشة الإضافة", "خانة المبلغ", "اكتب مبلغ ٥٠٠٠٠٠", SecretKind.AMOUNT, text = "500000"),
    ZadSecret(32, "صفّيتها", SecretGroup.DEBTS, "شاشة الديون", "", "سدّد دين لحد ما يوصل صفر", SecretKind.STATE),
    ZadSecret(33, "أقدم دين", SecretGroup.DEBTS, "شاشة الديون", "اسم شخص", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(34, "الجاي في ٧ أيام", SecretGroup.DEBTS, "شاشة الالتزامات", "تاريخ أي التزام", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(35, "ملتزم", SecretGroup.DEBTS, "شاشة الالتزامات", "", "خلّي كل الاستحقاقات المطلوبة مدفوعة", SecretKind.STATE),
    ZadSecret(36, "ختم الحلم", SecretGroup.PLANS, "الخطط", "", "خطة توصل ١٠٠٪ من هدفها", SecretKind.STATE, count = 100),
    ZadSecret(37, "حلمك بدأ في", SecretGroup.PLANS, "الخطط", "اسم خطة", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(38, "حالم", SecretGroup.PLANS, "الخطط", "", "٥ خطط نشطة في نفس الوقت", SecretKind.STATE, count = 5),
    ZadSecret(39, "الذهب الليلي", SecretGroup.SETTINGS, "الإعدادات", "رقم الإصدار تحت عنوان الإعدادات", "٧ دوسات", SecretKind.TAP, count = 7),
    ZadSecret(40, "الفرق بين الإغلاق والحذف", SecretGroup.SETTINGS, "الإعدادات", "عنوان «إغلاق الشهر»", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(41, "مطر العملات", SecretGroup.SETTINGS, "«عن التطبيق»", "بلوك «زاد»", "٥ دوسات", SecretKind.TAP, count = 5),
    ZadSecret(42, "من أول نسخة", SecretGroup.SETTINGS, "«عن التطبيق»", "سطر «Created with care by ahmed dawood»", "٧ دوسات", SecretKind.TAP, count = 7),
    ZadSecret(43, "بداية الحكاية", SecretGroup.SETTINGS, "«عن التطبيق»", "سطر رقم الإصدار", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(44, "الهوية الخاصة", SecretGroup.START, "شاشة الترحيب", "خانة الاسم", "اكتب ٥ نقط كاسم", SecretKind.TYPE, text = "....."),
    ZadSecret(45, "اقتباس اليوم", SecretGroup.WIDGETS, "ودجت «مصاريف اليوم»", "اسم اليوم", "٥ دوسات", SecretKind.TAP, count = 5),
    ZadSecret(46, "اليومي في الودجت", SecretGroup.WIDGETS, "ودجت الميزانية", "شريط التقدم", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(47, "مقارنة سريعة", SecretGroup.WIDGETS, "ودجت الداشبورد", "اسم الشهر", "٣ دوسات", SecretKind.TAP, count = 3),
    ZadSecret(48, "حمد لله على السلامة", SecretGroup.SETTINGS, "قفل التطبيق", "", "٣ محاولات كلمة سر غلط بعدين الصح", SecretKind.STATE, count = 3),
    ZadSecret(49, "ملاحظة بعد يوم", SecretGroup.NOTES, "الملاحظات المثبتة", "خانة الملاحظة", "ملاحظة مكتوب فيها ٣ نقط بس", SecretKind.TYPE, text = "..."),
    ZadSecret(50, "فاكره؟", SecretGroup.SEARCH, "بحث السجل", "", "اكتب تاريخ ميلاد المطور", SecretKind.TYPE, text = "15/2/2008"),
)

internal fun zadSecret(id: Int): ZadSecret? = zadSecrets.firstOrNull { it.id == id }

/** Hints come from the unfound secrets only, in id order, and never more than the lifetime ten. */
internal fun nextSecretHint(found: Set<Int>): ZadSecret? = zadSecrets.firstOrNull { it.id !in found }

/** CSV in prefs keeps the found set small and stable across restarts and updates. */
internal fun decodeFoundSecrets(text: String): Set<Int> =
    text.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..SECRET_TOTAL }.toSet()

internal fun encodeFoundSecrets(ids: Set<Int>): String = ids.sorted().joinToString(",")

/** The same fifty secrets grouped by screen, in the order the guide prints them. */
internal fun zadSecretsByGroup(): List<Pair<SecretGroup, List<ZadSecret>>> =
    SecretGroup.entries.map { g -> g to zadSecrets.filter { it.group == g } }.filter { it.second.isNotEmpty() }

/** Marks a secret found from outside the app (a widget tap), using the same prefs store. */
internal fun markSecretFoundOutside(prefs: ZadPrefs, id: Int): Boolean {
    if (!prefs.secretsUnlocked) return false
    val current = decodeFoundSecrets(prefs.foundSecretsCsv)
    if (id in current || id !in 1..SECRET_TOTAL) return false
    prefs.foundSecretsCsv = encodeFoundSecrets(current + id)
    return true
}

/** One tap on a widget element: returns true when this tap completed the secret. */
internal fun bumpWidgetSecretTap(prefs: ZadPrefs, id: Int, needed: Int): Boolean {
    val counts = prefs.widgetSecretTaps.split(',').mapNotNull { part ->
        val bits = part.trim().split(':')
        if (bits.size == 2) bits[0].toIntOrNull()?.let { key -> key to (bits[1].toIntOrNull() ?: 0) } else null
    }.toMap().toMutableMap()
    val next = (counts[id] ?: 0) + 1
    if (next >= needed) {
        counts.remove(id)
        prefs.widgetSecretTaps = counts.entries.joinToString(",") { "${it.key}:${it.value}" }
        return markSecretFoundOutside(prefs, id)
    }
    counts[id] = next
    prefs.widgetSecretTaps = counts.entries.joinToString(",") { "${it.key}:${it.value}" }
    return false
}
