package com.ahmed.zad

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.LocalTime
import java.time.ZonedDateTime

internal object ReminderTiming {
    val hours = setOf(1, 2, 3, 6, 24)
    private val morning = LocalTime.of(8, 0)
    private val night = LocalTime.of(23, 0)

    fun canNotify(now: ZonedDateTime): Boolean = now.toLocalTime() >= morning && now.toLocalTime() < night

    fun atDailyTime(day: ZonedDateTime, legacyMinute: Int): ZonedDateTime {
        val minute = if (legacyMinute in 480 until 1380) legacyMinute else 1200
        val time = LocalTime.of(minute / 60, minute % 60)
        return day.toLocalDate().atTime(time).atZone(day.zone)
    }

    fun next(now: ZonedDateTime, intervalHours: Int, dailyMinute: Int, alreadyDoneToday: Boolean): ZonedDateTime {
        if (intervalHours == 24) {
            val today = atDailyTime(now, dailyMinute)
            return if (!alreadyDoneToday && today > now) today else atDailyTime(now.plusDays(1), dailyMinute)
        }
        if (alreadyDoneToday) return now.toLocalDate().plusDays(1).atTime(morning).atZone(now.zone)
        val candidate = now.plusHours(intervalHours.toLong())
        return when {
            candidate.toLocalTime() < morning -> candidate.toLocalDate().atTime(morning).atZone(now.zone)
            candidate.toLocalTime() >= night -> candidate.toLocalDate().plusDays(1).atTime(morning).atZone(now.zone)
            else -> candidate
        }
    }
}

internal fun expenseCountText(rows: List<TransactionEntity>): String {
    val expenses = rows.filter { !it.hidden && it.deletedAt == null && it.type in setOf("EXPENSE", "CARD_PURCHASE") }
    val total = expenses.fold(java.math.BigInteger.ZERO) { acc, row -> acc + java.math.BigInteger.valueOf(row.amountPiasters) }
    val money = arabicDigits(java.math.BigDecimal(total, 2).toPlainString()) + " ج.م"
    return "النهارده: عدد المصاريف ${arabicDigits(expenses.size.toString())}، الإجمالي $money. ناقص حاجة؟"
}

internal fun arabicDigits(text: String) = text.map { char ->
    if (char in '0'..'9') '٠' + (char - '0') else if (char == '.') '٫' else char
}.joinToString("")

internal object ExpenseReminders {
    const val ACTION = "com.ahmed.zad.DAILY_REMINDER" // Also handles alarms carried over from 2.0.2.
    const val EVENING = "com.ahmed.zad.EVENING_COUNT"
    const val HABIT = "com.ahmed.zad.EXPENSE_HABIT"
    internal const val ID = 200
    private val actions = listOf(ACTION, EVENING, HABIT)

    fun sync(context: Context, replaceAlarm: Boolean = false) {
        val app = context.applicationContext
        ZadBackground.launch("reminder") { syncNow(app, replaceAlarm) }
    }

    suspend fun syncNow(context: Context, replaceAlarm: Boolean) {
        val prefs = ZadPrefs(context)
        cancelLegacy(context)
        if (!prefs.dailyReminderEnabled) {
            actions.forEach { cancel(context, it) }
            manager(context).cancel(ID)
            return
        }
        val now = ZonedDateTime.now()
        if (replaceAlarm) { actions.forEach { cancel(context, it) }; manager(context).cancel(ID) }
        if (pending(context, EVENING, PendingIntent.FLAG_NO_CREATE) == null) scheduleEvening(context, prefs, now)
        if (prefs.reminderIntervalHours == 24) cancel(context, ACTION)
        else if (pending(context, ACTION, PendingIntent.FLAG_NO_CREATE) == null) {
            val done = didRecordToday(ZadDatabase.get(context).dao(), now)
            schedule(context, ACTION, ReminderTiming.next(now, prefs.reminderIntervalHours, prefs.dailyReminderMinutes, done))
        }
        scheduleHabit(context, prefs, now)
    }

    suspend fun onTransactionsChanged(context: Context, dao: ZadDao) {
        val now = ZonedDateTime.now()
        val prefs = ZadPrefs(context)
        if (!prefs.dailyReminderEnabled) return
        val active = manager(context).activeNotifications.firstOrNull { it.id == ID }
        val source = active?.notification?.extras?.getString("zad_reminder_kind")
        if ((source == ACTION && didRecordToday(dao, now)) || (source == HABIT && loadExpenseHabit(context, now) == null)) {
            manager(context).cancel(ID)
        }
        scheduleHabit(context, prefs, now)
    }

    suspend fun onAlarm(context: Context, action: String?) {
        val prefs = ZadPrefs(context)
        cancelLegacy(context)
        if (!prefs.dailyReminderEnabled) return
        val now = ZonedDateTime.now()
        val dao = ZadDatabase.get(context).dao()
        val today = now.toLocalDate().toString()
        when (action) {
            EVENING -> {
                val scheduled = ReminderTiming.atDailyTime(now, prefs.dailyReminderMinutes)
                if (now >= scheduled && ReminderTiming.canNotify(now) && prefs.reminderLastNotificationDate != today) {
                    val rows = dao.recentCaptureRows(dayStart(now), dayStart(now.plusDays(1)))
                    if (prefs.dailyReminderEnabled && post(context, EVENING, expenseCountText(rows))) prefs.reminderLastNotificationDate = today
                }
                scheduleEvening(context, prefs, now)
                scheduleHabit(context, prefs, now)
            }
            HABIT -> {
                val habit = loadExpenseHabit(context, now)
                val canShow = prefs.dailyReminderEnabled && !prefs.privacyHidden && !prefs.appLockEnabled && prefs.reminderLastHabitDate != today
                if (habit != null && canShow && ReminderTiming.canNotify(now) && now >= habitTime(now, habit) && now < habitTime(now, habit).plusMinutes(90)) {
                    if (post(context, HABIT, "${habit.label} زي كل يوم؟ ${arabicDigits(formatMoney(habit.amountPiasters))}", habit)) {
                        prefs.reminderLastHabitDate = today
                    }
                }
                // Recalculate after midnight; this quiet-hours alarm never posts a notification.
                scheduleHabit(context, prefs, now)
            }
            ACTION -> {
                val interval = prefs.reminderIntervalHours
                if (interval == 24) return
                val recorded = didRecordToday(dao, now)
                val evening = ReminderTiming.atDailyTime(now, prefs.dailyReminderMinutes)
                val overlapsEvening = kotlin.math.abs(java.time.Duration.between(now, evening).toMinutes()) < 15
                if (!recorded && !overlapsEvening && ReminderTiming.canNotify(now) && prefs.dailyReminderEnabled && interval == prefs.reminderIntervalHours) {
                    post(context, ACTION, "لسه ما سجّلتش أي حركة النهارده. سجّل مصروفك بضغطة.")
                }
                if (prefs.dailyReminderEnabled && prefs.reminderIntervalHours == interval) {
                    schedule(context, ACTION, ReminderTiming.next(now, interval, prefs.dailyReminderMinutes, recorded))
                }
            }
        }
    }

    private fun scheduleEvening(context: Context, prefs: ZadPrefs, now: ZonedDateTime) {
        if (!prefs.dailyReminderEnabled) return
        val next = ReminderTiming.next(now, 24, prefs.dailyReminderMinutes, prefs.reminderLastNotificationDate == now.toLocalDate().toString())
        schedule(context, EVENING, next)
    }

    private fun habitTime(now: ZonedDateTime, habit: ExpenseHabit) = now.toLocalDate()
        .atTime(LocalTime.of(habit.minute / 60, habit.minute % 60)).atZone(now.zone)

    private suspend fun scheduleHabit(context: Context, prefs: ZadPrefs, now: ZonedDateTime) {
        if (!prefs.dailyReminderEnabled || prefs.privacyHidden || prefs.appLockEnabled) { cancel(context, HABIT); return }
        // Start of next day is only a recalculation, never a notification in quiet hours.
        val nextDay = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        val habit = loadExpenseHabit(context, now)
        val due = habit?.let { habitTime(now, it) }
        val next = if (due != null && due > now && prefs.reminderLastHabitDate != now.toLocalDate().toString()) due
            else nextDay.plusMinutes(5)
        schedule(context, HABIT, next)
    }

    private fun dayStart(time: ZonedDateTime) = time.toLocalDate().atStartOfDay(time.zone).toInstant().toEpochMilli()
    private suspend fun didRecordToday(dao: ZadDao, now: ZonedDateTime): Boolean = dao.hasTransactionsBetween(dayStart(now), dayStart(now.plusDays(1)))

    private fun post(context: Context, kind: String, text: String, habit: ExpenseHabit? = null): Boolean {
        ZadNotifications.createChannels(context)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled() ||
            manager(context).getNotificationChannel(ZadNotifications.CHANNEL_REMINDER)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val prefs = ZadPrefs(context)
        val private = prefs.privacyHidden || prefs.appLockEnabled
        if (!prefs.dailyReminderEnabled || (private && habit != null)) return false
        val body = if (private) "راجع مصاريف النهارده في زاد" else text
        val open = ZadNotifications.openExpenseIntent(context, 42, "OPEN_REMINDER")
        val notification = NotificationCompat.Builder(context, ZadNotifications.CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_expense_reminder)
            .setContentTitle(if (kind == EVENING) "مراجعة مصاريف النهارده" else "سجّل مصاريف النهارده")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setContentIntent(open)
            .apply {
                if (habit != null) addAction(R.drawable.ic_expense_reminder, "سجّل ${arabicDigits(formatMoney(habit.amountPiasters))}",
                    ZadNotifications.openExpenseIntent(context, 43, "SAVE_HABIT", habit = habit))
                else addAction(R.drawable.ic_expense_reminder, "سجّل", open)
                addExtras(android.os.Bundle().apply { putString("zad_reminder_kind", kind) })
            }
            .setAutoCancel(true)
            .build()
        return try { manager(context).notify(ID, notification); true } catch (_: SecurityException) { false }
    }

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
    private fun alarm(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun pending(context: Context, action: String, flags: Int) = PendingIntent.getBroadcast(
        context, 41, Intent(context, ZadAlarmReceiver::class.java).setAction(action),
        flags or PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
    )

    private fun schedule(context: Context, action: String, time: ZonedDateTime) {
        pending(context, action, PendingIntent.FLAG_UPDATE_CURRENT)?.let {
            alarm(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toInstant().toEpochMilli(), it)
        }
    }
    private fun cancel(context: Context, action: String) {
        pending(context, action, PendingIntent.FLAG_NO_CREATE)?.let { alarm(context).cancel(it); it.cancel() }
    }
    private fun cancelLegacy(context: Context) {
        PendingIntent.getBroadcast(context, 1, Intent(context, ZadAlarmReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let { alarm(context).cancel(it); it.cancel() }
    }
}
