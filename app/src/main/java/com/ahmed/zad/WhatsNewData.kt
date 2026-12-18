package com.ahmed.zad

/**
 * What changed, in the shape the "الجديد في زاد" screen needs: a kind, a title, one line, and an
 * optional jump target so the user can try the thing right away.
 *
 * The counts on the screen are computed from this list, so they are exactly what the screen shows.
 */
internal enum class ReleaseKind { ADDED, FIXED, SOON }

internal sealed class ReleaseTarget {
    data class Screen(val overlay: Overlay) : ReleaseTarget()
    data class Tab(val tab: ZadTab) : ReleaseTarget()
}

internal data class ReleaseItem(
    val kind: ReleaseKind,
    val title: String,
    val line: String,
    val icon: Int,
    val target: ReleaseTarget? = null,
)

internal data class ZadRelease(val code: Long, val version: String, val items: List<ReleaseItem>)

internal val zadReleases: List<ZadRelease> = listOf(
    ZadRelease(22, "٢٫٠٫١٠", listOf(
        ReleaseItem(ReleaseKind.ADDED, "خمسين سر", "خمسين سر مخبّى في البرنامج، بصفحة ومقفولين لحد ما تلاقي المفتاح.", R.drawable.ic_sparkle, ReleaseTarget.Screen(Overlay.Secrets)),
        ReleaseItem(ReleaseKind.ADDED, "هدايا الخمسين", "أربع هدايا تفتح لما تلاقي الخمسين كلهم، وتفضل معاك للأبد.", R.drawable.ic_cat_gift, ReleaseTarget.Screen(Overlay.Gifts)),
        ReleaseItem(ReleaseKind.ADDED, "أيقونات مرسومة", "كل الأيقونات في البرنامج بقت مرسومة بنفس أسلوب زاد، بدل الرموز.", R.drawable.ic_target),
        ReleaseItem(ReleaseKind.FIXED, "صفر إيموجي", "مفيش أي رمز تعبيري في أي مكان بيظهر للمستخدم.", R.drawable.ic_note),
    )),
    ZadRelease(21, "٢٫٠٫٩", listOf(
        ReleaseItem(ReleaseKind.ADDED, "وجه توتال المصاريف", "كارت الرئيسية بقى تلات أوجه: الرئيسي، حساباتك، وتوتال المصاريف لفترة تختارها.", R.drawable.ic_chart, ReleaseTarget.Tab(ZadTab.HOME)),
        ReleaseItem(ReleaseKind.ADDED, "فترة من جوه الكارت", "تحدد بداية ونهاية الفترة من الكارت نفسه، والاختيار بيتحفظ.", R.drawable.ic_type_expense, ReleaseTarget.Tab(ZadTab.HOME)),
    )),
    ZadRelease(20, "٢٫٠٫٨", listOf(
        ReleaseItem(ReleaseKind.ADDED, "زر رجّع", "خمس ثواني بعد أي حفظ أو تعديل أو حذف، في التطبيق ومن الإدخال السريع.", R.drawable.ic_type_transfer, ReleaseTarget.Screen(Overlay.FullLog)),
        ReleaseItem(ReleaseKind.ADDED, "تنبيه ٧٥٪ و٩٠٪", "إشعار واحد لكل عتبة في الشهر، من غير تكرار.", R.drawable.ic_coins, ReleaseTarget.Tab(ZadTab.SETTINGS)),
        ReleaseItem(ReleaseKind.ADDED, "ميزانية يومية", "الباقي من الشهر مقسوم على الأيام المتبقية، في الرئيسية والودجت.", R.drawable.ic_target, ReleaseTarget.Tab(ZadTab.HOME)),
        ReleaseItem(ReleaseKind.ADDED, "إغلاق الشهر", "تقفل الشهر وتحفظ مقارنة بالفترة اللي قبله، والحركات القديمة بتفضل زي ما هي.", R.drawable.ic_cat_savings, ReleaseTarget.Tab(ZadTab.SETTINGS)),
        ReleaseItem(ReleaseKind.FIXED, "ملخص أسبوعي أوضح", "بقى فيه مقارنة بالأسبوع اللي فات وأيام من غير تسجيل.", R.drawable.ic_note),
    )),
    ZadRelease(19, "٢٫٠٫٧", listOf(
        ReleaseItem(ReleaseKind.FIXED, "المبالغ الكبيرة في الودجت", "المبلغ ما بقاش يتقص في الودجت الصغير، والرقم الكامل موجود لقارئ الشاشة.", R.drawable.ic_cat_savings),
        ReleaseItem(ReleaseKind.FIXED, "توقع الشهر", "حساب التوقع ما بقاش يعدي الحد على المبالغ الضخمة.", R.drawable.ic_chart),
        ReleaseItem(ReleaseKind.FIXED, "دقة التصدير", "أرقام CSV بقت بتطلع كاملة من غير تقريب.", R.drawable.ic_download),
    )),
    ZadRelease(18, "٢٫٠٫٦", listOf(
        ReleaseItem(ReleaseKind.ADDED, "الخطط", "تعدّل خططك وتخصيصاتها أو تحذفها من غير حذف المصاريف المسجلة.", R.drawable.ic_target, ReleaseTarget.Tab(ZadTab.PLANS)),
        ReleaseItem(ReleaseKind.ADDED, "أرقام عربية", "المبالغ والتواريخ بقت بأرقام عربية-هندية في كل التطبيق، والبحث بيقبل العربي واللاتيني.", R.drawable.ic_coins),
        ReleaseItem(ReleaseKind.FIXED, "إدارة السجل", "تعدّل الديون والالتزامات ودفعاتها وترجع عن تخطي أي استحقاق.", R.drawable.ic_type_debt, ReleaseTarget.Tab(ZadTab.DEBTS)),
    )),
    ZadRelease(17, "٢٫٠٫٥", listOf(
        ReleaseItem(ReleaseKind.ADDED, "١٢ ودجت", "ودجتس للشاشة الرئيسية، منها لوحة تسجيل المصروف وملخص اليوم.", R.drawable.ic_type_expense),
        ReleaseItem(ReleaseKind.ADDED, "تسجيل سريع", "تسجيل مصروف من الإشعار ومن الودجت، وتذكير مسائي بعدد المصاريف.", R.drawable.ic_type_income, ReleaseTarget.Tab(ZadTab.HOME)),
    )),
)

/** Anything still coming. Kept separate so the tabs stay honest about what shipped. */
internal val zadComing: List<ReleaseItem> = listOf(
    ReleaseItem(ReleaseKind.SOON, "تصدير أوسع", "تصدير الحركات بصيغة يقرأها Excel على طول.", R.drawable.ic_download),
    ReleaseItem(ReleaseKind.SOON, "تذكيرات أذكى", "تذكير على حسب عاداتك، مش على وقت ثابت.", R.drawable.ic_cat_bills),
)

internal fun releaseCounts(releases: List<ZadRelease> = zadReleases): Triple<Int, Int, Int> {
    val added = releases.sumOf { release -> release.items.count { it.kind == ReleaseKind.ADDED } }
    val fixed = releases.sumOf { release -> release.items.count { it.kind == ReleaseKind.FIXED } }
    return Triple(added, fixed, releases.size)
}

/** The line Ahmed chose, verbatim, without the emoji: the drawn heart sits beside it. */
internal const val ZAD_PERSONAL_LINE = "زاد… بدأت أحبه رغم إنه تاني أصعب حاجة اشتغلت عليها."
