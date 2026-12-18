package com.ahmed.zad

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.math.BigInteger
import java.time.ZonedDateTime

internal enum class ZadWidget(val layout: Int) {
    TODAY(R.layout.widget_today), RECENT(R.layout.widget_balance), SHORTCUTS(R.layout.widget_shortcuts),
    BUDGET(R.layout.widget_budget), CATEGORIES(R.layout.widget_categories), BALANCE(R.layout.widget_total_balance),
    LOGGED(R.layout.widget_logged), DASHBOARD(R.layout.widget_dashboard), KEYPAD(R.layout.widget_keypad),
    CALENDAR(R.layout.widget_calendar), GOALS(R.layout.widget_goals), COMPARE(R.layout.widget_compare),
}

internal data class WidgetActivity(val id: Long, val label: String)
internal data class WidgetCategory(val name: String, val amount: BigInteger, val percent: Int)
internal data class WidgetGoal(val name: String, val percent: Int)
internal data class WidgetSnapshot(
    val balance: String, val today: String, val todayCount: Int, val month: String,
    val activities: List<WidgetActivity>, val remaining: BigInteger?, val usedPercent: Int,
    val categories: List<WidgetCategory>, val accountIds: Set<Long>, val hidden: Boolean,
    val monthDays: Set<Int> = emptySet(), val goals: List<WidgetGoal> = emptyList(),
    val lastMonth: String = MASKED_MONEY, val relativeChange: String = MASKED_MONEY,
)

private val currencyZero = BigInteger.ZERO
internal fun widgetMoney(piasters: BigInteger) = arabicDigits(BigDecimal(piasters, 2).toPlainString()) + " ج.م"
private fun sumExpenses(rows: Iterable<TransactionEntity>) = rows.fold(currencyZero) { sum, row -> sum + BigInteger.valueOf(row.amountPiasters) }
private fun ratio(part: BigInteger, total: BigInteger): Int = if (total.signum() <= 0) 0 else
    ((part * BigInteger.valueOf(100)) / total).coerceIn(currencyZero, BigInteger.valueOf(100)).toInt()

/** Very large amounts cannot fit in two launcher cells even at the smallest readable size. */
internal fun compactWidgetAmount(full: String): String {
    val number = latinDigits(full).removeSuffix(" ج.م").toBigDecimalOrNull() ?: return full
    val magnitude = number.abs().precision() - number.scale() - 1
    if (magnitude < 10) return full
    val mantissa = number.movePointLeft(magnitude).setScale(1, java.math.RoundingMode.DOWN).toPlainString()
    return "≈${arabicDigits(mantissa)}×١٠^${arabicDigits(magnitude.toString())}"
}

internal fun widgetSnapshot(
    accounts: List<AccountEntity>, transactions: List<TransactionEntity>, budgets: List<BudgetEntity>, hidden: Boolean,
    now: ZonedDateTime = ZonedDateTime.now(), plans: List<PlanEntity> = emptyList(),
    allocations: List<AllocationEntity> = emptyList(),
): WidgetSnapshot {
    if (hidden) return WidgetSnapshot(MASKED_MONEY, MASKED_MONEY, 0, MASKED_MONEY, emptyList(), null, 0, emptyList(), emptySet(), true)
    val active = transactions.filter { it.deletedAt == null }
    val liquid = accounts.filterNot { it.type == "CREDIT" }
    val total = runCatching {
        liquid.fold(currencyZero) { sum, account -> sum + BigInteger.valueOf(accountBalance(account, active)) }
    }.getOrNull()
    val day = now.toLocalDate()
    fun start(date: java.time.LocalDate) = date.atStartOfDay(now.zone).toInstant().toEpochMilli()
    val month = day.withDayOfMonth(1)
    val visible = active.filterNot { it.hidden }
    val expenses = visible.filter { it.type == "EXPENSE" || it.type == "CARD_PURCHASE" }
    val dayRange = start(day) until start(day.plusDays(1))
    val monthRange = start(month) until start(month.plusMonths(1))
    val today = expenses.filter { it.createdAt in dayRange }
    val monthly = expenses.filter { it.createdAt in monthRange }
    val monthlyTotal = sumExpenses(monthly)
    val budget = budgets.fold(currencyZero) { sum, row -> sum + BigInteger.valueOf(row.limitPiasters) }
    // Match the app's budget definition: recorded cash expenses, not credit spending or repayments.
    val budgetUsed = sumExpenses(monthly.filter { it.type == "EXPENSE" })
    val categories = monthly.groupBy { if (it.type == "CARD_PURCHASE" && it.category == "أخرى") "شراء بالبطاقة" else it.category }
        .map { (category, rows) ->
            val subtotal = sumExpenses(rows)
            WidgetCategory(category, subtotal, ratio(subtotal, monthlyTotal))
        }.sortedWith(compareByDescending<WidgetCategory> { it.amount }.thenBy { it.name }).take(3)
    val activities = visible.sortedWith(compareByDescending<TransactionEntity> { it.createdAt }.thenByDescending { it.id })
        .take(5).map { row ->
            val kind = when (row.type) {
                "EXPENSE" -> row.category.takeIf { it.isNotBlank() && it != "أخرى" } ?: "مصروف"
                "INCOME" -> "دخل"
                "TRANSFER" -> "تحويل"
                "CARD_PURCHASE" -> "شراء بالبطاقة"
                "CARD_PAYMENT" -> "سداد البطاقة"
                "DEBT_GIVEN", "DEBT_BORROWED" -> "دين"
                "DEBT_COLLECTED", "DEBT_REPAID" -> "سداد دين"
                else -> "حركة"
            }
            val amount = formatMoney(row.amountPiasters)
            WidgetActivity(row.id, if (kind.length > 18) "$amount · $kind" else "$kind · $amount")
        }
    val goals = plans.filter { it.status == "ACTIVE" && it.targetPiasters > 0L }
        .sortedBy { it.createdAt }.take(2).map { plan ->
            val reserved = runCatching { BigInteger.valueOf(planAllocated(plan.id, allocations)) }.getOrDefault(currencyZero)
            WidgetGoal(plan.name, ratio(reserved, BigInteger.valueOf(plan.targetPiasters)))
        }
    val last = sumExpenses(expenses.filter { it.createdAt in start(month.minusMonths(1)) until start(month) })
    val diffLabel = if (last.signum() == 0) "مفيش أساس للمقارنة" else {
        val delta = ((monthlyTotal - last) * BigInteger.valueOf(100)) / last
        if (monthlyTotal == last) "مفيش فرق" else {
            val direction = if (monthlyTotal > last) "أعلى" else "أقل"
            val magnitude = if (delta.signum() == 0) "أقل من ١" else arabicDigits(delta.abs().toString())
            "$magnitude٪ $direction"
        }
    }
    val expenseDays = monthly.map { java.time.Instant.ofEpochMilli(it.createdAt).atZone(now.zone).dayOfMonth }.toSet()
    return WidgetSnapshot(total?.let(::widgetMoney) ?: "غير متاح", widgetMoney(sumExpenses(today)), today.size,
        widgetMoney(monthlyTotal), activities, if (budget.signum() > 0) budget - budgetUsed else null,
        ratio(budgetUsed, budget), categories, liquid.map { it.id }.toSet(), false, expenseDays, goals, widgetMoney(last), diffLabel)
}

abstract class ZadWidgetProvider : AppWidgetProvider() {
    internal abstract val widget: ZadWidget
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        ZadBackground.launch("widget", pending) { BalanceWidgetProvider.refreshNow(context.applicationContext, widget) }
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        onUpdate(context, manager, intArrayOf(id))
    override fun onDisabled(context: Context) {
        val pending = goAsync()
        ZadBackground.launch("widget", pending) { BalanceWidgetProvider.refreshNow(context.applicationContext) }
    }
}

class TodayWidgetProvider : ZadWidgetProvider() { override val widget get() = ZadWidget.TODAY }
class ShortcutsWidgetProvider : ZadWidgetProvider() { override val widget get() = ZadWidget.SHORTCUTS }
class BudgetWidgetProvider : ZadWidgetProvider() { override val widget get() = ZadWidget.BUDGET }
class CategoriesWidgetProvider : ZadWidgetProvider() { override val widget get() = ZadWidget.CATEGORIES }
class TotalBalanceWidgetProvider : ZadWidgetProvider() { override val widget get() = ZadWidget.BALANCE }
class LoggedWidgetProvider : ZadWidgetProvider() { override val widget get() = ZadWidget.LOGGED }
class KeypadWidgetProvider : ZadWidgetProvider() {
    override val widget get() = ZadWidget.KEYPAD
    override fun onDeleted(context: Context, appWidgetIds: IntArray) { appWidgetIds.forEach { WidgetKeys.clear(context, it) } }
}
class CalendarWidgetProvider : ZadWidgetProvider() { override val widget get() = ZadWidget.CALENDAR }
class GoalsWidgetProvider : ZadWidgetProvider() { override val widget get() = ZadWidget.GOALS }
class CompareWidgetProvider : ZadWidgetProvider() { override val widget get() = ZadWidget.COMPARE }
class DashboardWidgetProvider : ZadWidgetProvider() { override val widget get() = ZadWidget.DASHBOARD }

/** Original receiver name stays in place so installed widgets upgrade in place. */
class BalanceWidgetProvider : ZadWidgetProvider() {
    override val widget get() = ZadWidget.RECENT

    companion object {
        const val DAY_CHANGED = "com.ahmed.zad.WIDGET_DAY_CHANGED"
        private val variants = listOf(
            TodayWidgetProvider::class.java to ZadWidget.TODAY,
            BalanceWidgetProvider::class.java to ZadWidget.RECENT,
            ShortcutsWidgetProvider::class.java to ZadWidget.SHORTCUTS,
            BudgetWidgetProvider::class.java to ZadWidget.BUDGET,
            CategoriesWidgetProvider::class.java to ZadWidget.CATEGORIES,
            TotalBalanceWidgetProvider::class.java to ZadWidget.BALANCE,
            LoggedWidgetProvider::class.java to ZadWidget.LOGGED,
            DashboardWidgetProvider::class.java to ZadWidget.DASHBOARD,
            KeypadWidgetProvider::class.java to ZadWidget.KEYPAD,
            CalendarWidgetProvider::class.java to ZadWidget.CALENDAR,
            GoalsWidgetProvider::class.java to ZadWidget.GOALS,
            CompareWidgetProvider::class.java to ZadWidget.COMPARE,
        )
        private val rowIds = listOf(R.id.widget_latest, R.id.widget_second, R.id.widget_third, R.id.widget_fourth, R.id.widget_fifth)
        private val categoryIds = listOf(R.id.widget_category1, R.id.widget_category2, R.id.widget_category3)
        private val categoryBars = listOf(R.id.widget_category_bar1, R.id.widget_category_bar2, R.id.widget_category_bar3)
        private val shortcutIds = listOf(R.id.widget_coffee, R.id.widget_transit, R.id.widget_food)

        private val monthNames = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
        private val dayIds = listOf(R.id.widget_day_0, R.id.widget_day_1, R.id.widget_day_2, R.id.widget_day_3, R.id.widget_day_4, R.id.widget_day_5, R.id.widget_day_6, R.id.widget_day_7, R.id.widget_day_8, R.id.widget_day_9, R.id.widget_day_10, R.id.widget_day_11, R.id.widget_day_12, R.id.widget_day_13, R.id.widget_day_14, R.id.widget_day_15, R.id.widget_day_16, R.id.widget_day_17, R.id.widget_day_18, R.id.widget_day_19, R.id.widget_day_20, R.id.widget_day_21, R.id.widget_day_22, R.id.widget_day_23, R.id.widget_day_24, R.id.widget_day_25, R.id.widget_day_26, R.id.widget_day_27, R.id.widget_day_28, R.id.widget_day_29, R.id.widget_day_30, R.id.widget_day_31, R.id.widget_day_32, R.id.widget_day_33, R.id.widget_day_34, R.id.widget_day_35, R.id.widget_day_36, R.id.widget_day_37, R.id.widget_day_38, R.id.widget_day_39, R.id.widget_day_40, R.id.widget_day_41)

        fun refresh(context: Context) {
            val app = context.applicationContext
            ZadBackground.launch("widget") { refreshNow(app) }
        }

        internal suspend fun refreshNow(context: Context, only: ZadWidget? = null) {
            val manager = AppWidgetManager.getInstance(context)
            val all = variants.mapNotNull { (provider, variant) ->
                val ids = manager.getAppWidgetIds(ComponentName(context, provider))
                if (ids.isEmpty()) null else variant to ids
            }
            val now = ZonedDateTime.now()
            scheduleDayChange(context, now, all.isNotEmpty())
            val targets = all.filter { only == null || it.first == only }
            if (targets.isEmpty()) return
            val prefs = ZadPrefs(context)
            val visible = if (prefs.privacyHidden || prefs.appLockEnabled) null else {
                val db = ZadDatabase.get(context)
                val dao = db.dao()
                db.withTransaction {
                    widgetSnapshot(dao.accountsFlow().first(), dao.transactionsFlow().first(), dao.budgetsFlow().first(), false, now,
                        if (targets.any { it.first == ZadWidget.GOALS }) dao.plansFlow().first() else emptyList(),
                        if (targets.any { it.first == ZadWidget.GOALS }) dao.allocationsFlow().first() else emptyList())
                }
            }
            val masked = prefs.privacyHidden || prefs.appLockEnabled || visible == null
            val snapshot = if (masked) widgetSnapshot(emptyList(), emptyList(), emptyList(), true, now) else checkNotNull(visible)
            val palette = themeScheme(prefs.themeId, prefs.darkOverride)
            for ((variant, ids) in targets) {
                if (variant == ZadWidget.KEYPAD) {
                    ids.forEach { id -> manager.updateAppWidget(id, renderWidget(context, variant, snapshot, now, palette, id)) }
                } else manager.updateAppWidget(ids, renderWidget(context, variant, snapshot, now, palette))
            }
        }

        /** The production renderer is also used by the preview tests, with seeded data. */
        internal fun renderWidget(context: Context, variant: ZadWidget, snapshot: WidgetSnapshot, now: ZonedDateTime,
                                  palette: androidx.compose.material3.ColorScheme, widgetId: Int = 0): RemoteViews {
            val masked = snapshot.hidden
            if (variant == ZadWidget.KEYPAD) return WidgetKeys.views(context, widgetId, palette, masked)
            val prefs = ZadPrefs(context)
            val quick = ZadNotifications.openExpenseIntent(context, 40, "OPEN_WIDGET")
            val budget = openMain(context, "WIDGET_BUDGET", MainActivity.EXTRA_WIDGET_BUDGET, null)
            val primary = palette.primary.toArgb()
            val subtle = palette.onSurfaceVariant.toArgb()
            val onSurface = palette.onSurface.toArgb()
            return RemoteViews(context.packageName, variant.layout).apply {
                setInt(R.id.widget_bg, "setColorFilter", palette.surface.toArgb())
                setTextColor(R.id.widget_title, subtle)
                when (variant) {
                    ZadWidget.TODAY, ZadWidget.BALANCE, ZadWidget.LOGGED -> {
                        if (variant == ZadWidget.TODAY) {
                            val day = now.dayOfWeek.getDisplayName(
                                java.time.format.TextStyle.FULL, java.util.Locale("ar"),
                            )
                            setTextViewText(R.id.widget_title, "$day · ${context.getString(R.string.widget_name_today)}")
                            setOnClickPendingIntent(R.id.widget_title, secretTapIntent(context, 45, 5))
                        }
                        val amount = when (variant) {
                            ZadWidget.TODAY -> snapshot.today
                            ZadWidget.BALANCE -> snapshot.balance
                            else -> if (masked) MASKED_MONEY else "${arabicDigits(snapshot.todayCount.toString())} مصاريف"
                        }
                        setTextViewText(R.id.widget_amount, compactWidgetAmount(amount))
                        setContentDescription(R.id.widget_amount, amount)
                        setTextColor(R.id.widget_amount, onSurface)
                        if (variant != ZadWidget.BALANCE) {
                            setOnClickPendingIntent(R.id.widget_root, quick)
                            setInt(R.id.widget_add, "setColorFilter", primary)
                            setOnClickPendingIntent(R.id.widget_add, quick)
                        }
                    }
                    ZadWidget.RECENT, ZadWidget.DASHBOARD -> {
                        if (variant == ZadWidget.DASHBOARD) {
                            val month = now.month.getDisplayName(
                                java.time.format.TextStyle.FULL, java.util.Locale("ar"),
                            )
                            setTextViewText(R.id.widget_title, month)
                            setOnClickPendingIntent(R.id.widget_title, secretTapIntent(context, 47, 3))
                            setTextViewText(R.id.widget_amount, "النهارده: ${snapshot.today}")
                            setTextViewText(R.id.widget_month_amount, "الشهر: ${snapshot.month}")
                            setTextColor(R.id.widget_amount, onSurface)
                            setTextColor(R.id.widget_month_amount, onSurface)
                        }
                        rowIds.take(if (variant == ZadWidget.DASHBOARD) 5 else 4).forEachIndexed { index, id ->
                            val row = snapshot.activities.getOrNull(index)
                            setViewVisibility(id, if (row == null && index > 0) View.GONE else View.VISIBLE)
                            setTextViewText(id, row?.label ?: if (masked) "الحركات مخفية" else "مفيش حركات مسجلة")
                            setTextColor(id, onSurface)
                            setOnClickPendingIntent(id, row?.let { openMain(context, "WIDGET_EDIT", MainActivity.EXTRA_WIDGET_EDIT, it.id) })
                        }
                    }
                    ZadWidget.CATEGORIES -> categoryIds.forEachIndexed { index, id ->
                        val category = snapshot.categories.getOrNull(index)
                        setViewVisibility(id, if (category == null && index > 0) View.GONE else View.VISIBLE)
                        setTextViewText(id, category?.let { "${arabicDigits(it.percent.toString())}٪ · ${it.name}" }
                            ?: if (masked) "الفئات مخفية" else "مفيش مصاريف الشهر ده")
                        setTextColor(id, onSurface)
                        val bar = categoryBars[index]
                        setViewVisibility(bar, if (category == null) View.GONE else View.VISIBLE)
                        setProgressBar(bar, 100, category?.percent ?: 0, false)
                    }
                    ZadWidget.CALENDAR -> {
                        val first = now.toLocalDate().withDayOfMonth(1)
                        val offset = (first.dayOfWeek.value + 1) % 7 // Arabic calendar starts Saturday.
                        setTextViewText(R.id.widget_calendar_month, "${monthNames[now.monthValue - 1]} ${arabicDigits(now.year.toString())}")
                        setTextColor(R.id.widget_calendar_month, onSurface)
                        dayIds.forEachIndexed { index, id ->
                            val day = index - offset + 1
                            val text = if (day in 1..first.lengthOfMonth()) arabicDigits(day.toString()) else ""
                            val spent = !masked && day in snapshot.monthDays
                            setTextViewText(id, text)
                            setContentDescription(id, if (spent) "$text، فيه مصروف" else text)
                            setTextColor(id, if (spent) palette.onPrimary.toArgb() else onSurface)
                            setInt(id, "setBackgroundColor", if (spent) primary else android.graphics.Color.TRANSPARENT)
                        }
                    }
                    ZadWidget.GOALS -> listOf(R.id.widget_goal1 to R.id.widget_goal_bar1, R.id.widget_goal2 to R.id.widget_goal_bar2)
                        .forEachIndexed { index, (label, bar) ->
                            val goal = snapshot.goals.getOrNull(index)
                            setViewVisibility(label, if (goal == null && index > 0) View.GONE else View.VISIBLE)
                            setTextViewText(label, goal?.let { "${arabicDigits(it.percent.toString())}٪ · ${it.name}" }
                                ?: if (masked) "الأهداف مخفية" else "مفيش أهداف ادخار نشطة")
                            setTextColor(label, onSurface)
                            setViewVisibility(bar, if (goal == null) View.GONE else View.VISIBLE)
                            setProgressBar(bar, 100, goal?.percent ?: 0, false)
                        }
                    ZadWidget.COMPARE -> {
                        setTextViewText(R.id.widget_compare_amounts, "الحالي: ${snapshot.month} · اللي فات: ${snapshot.lastMonth}")
                        setTextViewText(R.id.widget_compare_ratio, snapshot.relativeChange)
                        setTextColor(R.id.widget_compare_amounts, onSurface)
                        setTextColor(R.id.widget_compare_ratio, primary)
                    }
                    else -> Unit
                }
                if (variant == ZadWidget.BUDGET || variant == ZadWidget.DASHBOARD) {
                    val remaining = snapshot.remaining
                    val indicator = when {
                        masked -> MASKED_MONEY
                        remaining == null -> "حدد ميزانية"
                        remaining.signum() < 0 -> "فوق الميزانية بـ ${widgetMoney(remaining.abs())}"
                        else -> "فاضل ${widgetMoney(remaining)}"
                    }
                    setTextViewText(R.id.widget_budget_amount, indicator)
                    setTextColor(R.id.widget_budget_amount, if (remaining == null && !masked) primary else onSurface)
                    setViewVisibility(R.id.widget_budget_progress, if (remaining == null) View.GONE else View.VISIBLE)
                    setProgressBar(R.id.widget_budget_progress, 100, snapshot.usedPercent, false)
                    setOnClickPendingIntent(R.id.widget_budget_progress, secretTapIntent(context, 46, 3))
                    if (variant == ZadWidget.BUDGET) {
                        val daily = runCatching { dailyBudgetPiasters(snapshot.remaining?.longValueExact(), daysLeftInMonth(java.time.ZonedDateTime.now())) }.getOrNull()
                        setTextViewText(
                            R.id.widget_daily_amount,
                            when {
                                masked -> MASKED_MONEY
                                daily == null -> "حدد ميزانية تعرف مصروفك اليومي"
                                else -> "اليومي: ${widgetMoney(java.math.BigInteger.valueOf(daily))}"
                            },
                        )
                    }
                    setOnClickPendingIntent(R.id.widget_budget_amount, budget)
                    if (variant == ZadWidget.BUDGET) setOnClickPendingIntent(R.id.widget_root, budget)
                }
                if (variant == ZadWidget.SHORTCUTS || variant == ZadWidget.DASHBOARD) {
                    val account = prefs.quickPresetAccountId.takeIf { it in snapshot.accountIds } ?: 0L
                    WidgetPreset.entries.forEachIndexed { index, preset ->
                        val id = shortcutIds[index]
                        val amount = if (account > 0L) prefs.presetAmount(preset.name) else 0L
                        setTextViewText(id, if (amount > 0L) "${preset.label}\n${arabicDigits(BigDecimal.valueOf(amount, 2).stripTrailingZeros().toPlainString())}" else preset.label)
                        setTextColor(id, primary)
                        setOnClickPendingIntent(id, ZadNotifications.openExpenseIntent(context, 50 + index,
                            "OPEN_WIDGET_PRESET_$index", preset = preset.name, shortcutAmount = amount, shortcutAccount = account))
                    }
                    setTextColor(R.id.widget_custom, primary)
                    setOnClickPendingIntent(R.id.widget_custom, quick)
                }
            }
        }

        /** A tap that counts towards a secret, handled by the alarm receiver. */
        private fun secretTapIntent(context: Context, secretId: Int, needed: Int): PendingIntent {
            val intent = Intent(context, ZadAlarmReceiver::class.java)
                .setAction(ZadNotifications.ACTION_SECRET_TAP)
                .putExtra(ZadNotifications.EXTRA_SECRET_ID, secretId)
                .putExtra(ZadNotifications.EXTRA_SECRET_NEEDED, needed)
            return PendingIntent.getBroadcast(
                context, 9100 + secretId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun openMain(context: Context, source: String, key: String, transactionId: Long?): PendingIntent {
            val route = Intent(context, MainActivity::class.java).apply {
                action = "com.ahmed.zad.$source"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (transactionId != null) {
                    data = android.net.Uri.parse("zad-internal://widget/transaction/$transactionId")
                    putExtra(key, transactionId)
                } else putExtra(key, true)
            }
            return PendingIntent.getActivity(context, 56, route, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        private fun scheduleDayChange(context: Context, now: ZonedDateTime, hasWidgets: Boolean) {
            val alarm = context.getSystemService(AlarmManager::class.java)
            val intent = Intent(context, ZadAlarmReceiver::class.java).setAction(DAY_CHANGED)
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
            if (!hasWidgets) {
                PendingIntent.getBroadcast(context, 61, intent, flags or PendingIntent.FLAG_NO_CREATE)?.let { alarm.cancel(it); it.cancel() }
                return
            }
            val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli()
            PendingIntent.getBroadcast(context, 61, intent, flags or PendingIntent.FLAG_UPDATE_CURRENT)?.let {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC, next, it)
            }
        }
    }
}
