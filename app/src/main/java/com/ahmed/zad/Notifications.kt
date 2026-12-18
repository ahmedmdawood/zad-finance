package com.ahmed.zad

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.LocalDateTime
import java.time.ZoneId

object ZadNotifications {

    const val CHANNEL_DIGEST = "zad_digest"
    const val CHANNEL_REMINDER = "zad_reminder"
    const val CHANNEL_QUICK_ADD = "zad_quick_add"
    const val CHANNEL_BUDGET = "zad_budget"

    const val ACTION_WEEKLY_DIGEST = "com.ahmed.zad.WEEKLY_DIGEST"
    const val ACTION_UNDO_QUICK = "com.ahmed.zad.UNDO_QUICK"

    /** A tap on a widget element that counts towards a secret. */
    const val ACTION_SECRET_TAP = "com.ahmed.zad.SECRET_TAP"
    const val EXTRA_SECRET_ID = "secret_id"
    const val EXTRA_SECRET_NEEDED = "secret_needed"
    const val EXTRA_TRANSACTION_ID = "transaction_id"
    const val EXTRA_OPEN_ADD_EXPENSE = "open_add_expense"

    private fun manager(context: Context): NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun createChannels(context: Context) {
        manager(context).createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_DIGEST, "الملخص الأسبوعي", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CHANNEL_REMINDER, "تذكير بتسجيل المصاريف", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CHANNEL_QUICK_ADD, "إضافة سريعة", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_BUDGET, "تنبيهات الميزانية", NotificationManager.IMPORTANCE_DEFAULT),
            )
        )
    }

    /** Persistent low-priority notification that opens the add-expense form directly. */
    fun showQuickAdd(context: Context, show: Boolean) {
        try {
            if (!show) {
                manager(context).cancel(100)
                return
            }
            if (androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled().not()) return
        val pending = openExpenseIntent(context, 10, "OPEN_QUICK_ADD")
        val notification = NotificationCompat.Builder(context, CHANNEL_QUICK_ADD)
            .setSmallIcon(android.R.drawable.ic_input_add)
            .setContentTitle("زاد")
            .setContentText("اضغط لتسجيل مصروف بسرعة")
            .setContentIntent(pending)
            .setOngoing(true)
            .setSilent(true)
            .build()
            manager(context).notify(100, notification)
        } catch (e: Exception) { }
    }

    internal fun openExpenseIntent(context: Context, requestCode: Int, source: String, preset: String? = null,
                          habit: ExpenseHabit? = null, shortcutAmount: Long = 0L, shortcutAccount: Long = 0L): PendingIntent =
        PendingIntent.getActivity(
            context, requestCode,
            Intent(context, QuickExpenseActivity::class.java).apply {
                action = "com.ahmed.zad.$source"
                if (preset != null) putExtra("expense_preset", preset)
                if (shortcutAmount > 0L && shortcutAccount > 0L) {
                    putExtra("shortcut_amount", shortcutAmount)
                    putExtra("shortcut_account", shortcutAccount)
                }
                if (habit != null) {
                    putExtra("habit_id", habit.sourceId)
                    putExtra("habit_date", habit.date.toString())
                }
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun scheduleWeeklyDigest(context: Context) = try {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = PendingIntent.getBroadcast(
            context, 2,
            Intent(context, ZadAlarmReceiver::class.java).setAction(ACTION_WEEKLY_DIGEST),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        var next = LocalDate.now().with(DayOfWeek.FRIDAY).atTime(18, 0)
        if (next.isBefore(LocalDateTime.now())) next = next.plusWeeks(1)
        alarm.setRepeating(
            AlarmManager.RTC,
            next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            AlarmManager.INTERVAL_DAY * 7,
            intent,
        )
    } catch (e: Exception) { }

    fun cancelWeeklyDigest(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.cancel(
            PendingIntent.getBroadcast(
                context, 2,
                Intent(context, ZadAlarmReceiver::class.java).setAction(ACTION_WEEKLY_DIGEST),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        )
    }

    fun weeklySummary(context: Context): String = runBlocking(Dispatchers.IO) {
        val dao = ZadDatabase.get(context).dao()
        weeklySummaryText(dao.transactionsFlow().first(), ZonedDateTime.now())
    }

    /** 75% and 90% of the month budget, once each per month. */
    fun budgetAlert(context: Context, threshold: Int, spent: Long, budget: Long) { try {
        if (!androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val text = "صرفت ${formatMoney(spent)} من ${formatMoney(budget)}."
        val notification = NotificationCompat.Builder(context, CHANNEL_BUDGET)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("وصلت ${arabicDigits(threshold.toString())}٪ من ميزانية الشهر")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .build()
        manager(context).notify(400, notification)
    } catch (e: Exception) { } }

    /** Background budget check: covers quick entry, the widget keypad, SMS and restores. */
    suspend fun checkBudgetAlert(context: Context, dao: ZadDao, now: ZonedDateTime = ZonedDateTime.now()) {
        val prefs = ZadPrefs(context)
        if (!prefs.budgetAlertsEnabled) return
        val budget = dao.budgetsFlow().first().sumOf { it.limitPiasters }
        if (budget <= 0L) return
        val start = cycleMonthStart(now, prefs.cycleStartMillis)
        val spent = dao.transactionsFlow().first()
            .filter { it.deletedAt == null && it.type == "EXPENSE" && it.createdAt >= start }
            .sumOf { it.amountPiasters }
        val key = java.time.YearMonth.now().toString()
        val already = if (prefs.budgetAlertMonth == key) prefs.budgetAlertThreshold else 0
        val reached = newBudgetThreshold(spent, budget, already)
        if (reached > 0) {
            prefs.budgetAlertMonth = key
            prefs.budgetAlertThreshold = reached
            budgetAlert(context, reached, spent, budget)
        }
    }

    /** Five seconds to take back an expense saved from the widget or the quick-add notification. */
    fun quickAddUndo(context: Context, transactionId: Long, text: String) { try {
        if (!androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val undo = PendingIntent.getBroadcast(
            context, 21,
            Intent(context, ZadAlarmReceiver::class.java)
                .setAction(ACTION_UNDO_QUICK)
                .putExtra(EXTRA_TRANSACTION_ID, transactionId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_QUICK_ADD)
            .setSmallIcon(android.R.drawable.ic_input_add)
            .setContentTitle("اتسجّل مصروف")
            .setContentText(text)
            .addAction(0, "رجّع", undo)
            .setTimeoutAfter(5000)
            .setAutoCancel(true)
            .build()
        manager(context).notify(200, notification)
    } catch (e: Exception) { } }
}

class ZadAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        ZadNotifications.createChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        fun openAppIntent(requestCode: Int, actionName: String) = PendingIntent.getActivity(
            context, requestCode,
            Intent(context, MainActivity::class.java).setAction(actionName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        when (intent.action) {
            ZadNotifications.ACTION_SECRET_TAP -> {
                val id = intent.getIntExtra(ZadNotifications.EXTRA_SECRET_ID, 0)
                val needed = intent.getIntExtra(ZadNotifications.EXTRA_SECRET_NEEDED, 3)
                if (id in 1..SECRET_TOTAL) {
                    val prefs = ZadPrefs(context.applicationContext)
                    if (bumpWidgetSecretTap(prefs, id, needed)) {
                        val pending = goAsync()
                        ZadBackground.launch("widget-secret", pending) {
                            try { BalanceWidgetProvider.refreshNow(context.applicationContext) } catch (e: Exception) { }
                        }
                    }
                }
            }
            BalanceWidgetProvider.DAY_CHANGED -> {
                val pending = goAsync()
                ZadBackground.launch("widget", pending) { BalanceWidgetProvider.refreshNow(context.applicationContext) }
            }
            ExpenseReminders.ACTION, ExpenseReminders.EVENING, ExpenseReminders.HABIT -> {
                val pending = goAsync()
                ZadBackground.launch("reminder", pending) { ExpenseReminders.onAlarm(context.applicationContext, intent.action) }
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                val pending = goAsync()
                ZadBackground.refreshAfterSystemChange(context.applicationContext, pending)
            }
            ZadNotifications.ACTION_UNDO_QUICK -> {
                val id = intent.getLongExtra(ZadNotifications.EXTRA_TRANSACTION_ID, 0L)
                if (id > 0L) {
                    val pending = goAsync()
                    ZadBackground.launch("undo", pending) {
                        try { ZadDatabase.get(context.applicationContext).dao().deleteTransaction(id) }
                        finally { BalanceWidgetProvider.refreshNow(context.applicationContext) }
                    }
                }
            }
            ZadNotifications.ACTION_WEEKLY_DIGEST -> {
                val summary = ZadNotifications.weeklySummary(context)
                val notification = NotificationCompat.Builder(context, ZadNotifications.CHANNEL_DIGEST)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("ملخص الأسبوع")
                    .setContentText(summary)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
                    .setContentIntent(openAppIntent(30, "com.ahmed.zad.OPEN_DIGEST"))
                    .setAutoCancel(true)
                    .build()
                try { manager.notify(300, notification) } catch (e: Exception) { }
            }
        }
    }
}
