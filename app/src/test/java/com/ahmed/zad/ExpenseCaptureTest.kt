package com.ahmed.zad

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ExpenseCaptureTest {
    private val now = ZonedDateTime.of(2026, 12, 17, 9, 0, 0, 0, ZoneId.of("Africa/Cairo"))
    private fun expense(id: Long, offset: Long, minute: Int = 0, amount: Long = 1500,
                        hidden: Boolean = false, deleted: Boolean = false) = TransactionEntity(
        id = id, type = "EXPENSE", amountPiasters = amount, accountId = 7, category = "أكل", note = "قهوة",
        createdAt = now.minusDays(offset).withMinute(minute).toInstant().toEpochMilli(),
        hidden = hidden, deletedAt = if (deleted) 1 else null,
    )

    @Test fun quietHoursAndDailyEvening() {
        assertFalse(ReminderTiming.canNotify(now.withHour(7).withMinute(59)))
        assertTrue(ReminderTiming.canNotify(now.withHour(8)))
        assertTrue(ReminderTiming.canNotify(now.withHour(22).withMinute(59)))
        assertFalse(ReminderTiming.canNotify(now.withHour(23)))
        assertEquals(20, ReminderTiming.next(now, 24, 1200, false).hour)
        val deferral = ReminderTiming.next(now.withHour(22).withMinute(30), 1, 1200, false)
        assertEquals(now.toLocalDate().plusDays(1), deferral.toLocalDate())
        assertEquals(8, deferral.hour)
    }

    @Test fun countIncludesCardsButNotTransfersHiddenOrDeleted() {
        val a = expense(10, 0)
        val rows = listOf(a, a.copy(type = "CARD_PURCHASE", amountPiasters = 4200),
            a.copy(type = "TRANSFER"), a.copy(hidden = true), a.copy(deletedAt = 1))
        val summary = expenseCountText(rows)
        assertTrue(summary, summary.contains("عدد المصاريف ٢"))
        assertTrue(summary, summary.contains("٥٧٫٠٠"))
    }

    @Test fun repeatingAmountRequiresThreeConsecutiveLocalDaysAndSameAccount() {
        val rows = listOf(expense(1, 1, 0), expense(2, 2, 15), expense(3, 3, 5))
        val habit = findExpenseHabit(rows, setOf(7), now)
        assertNotNull(habit)
        assertEquals("قهوة", habit?.label)
        assertEquals(560, habit?.minute)
        assertNull(findExpenseHabit(rows.dropLast(1), setOf(7), now))
        assertNull(findExpenseHabit(rows, setOf(8), now))
        assertNull(findExpenseHabit(rows + expense(4, 0, amount = 1600, hidden = true), setOf(7), now))
        assertNull(findExpenseHabit(rows.dropLast(1) + expense(3, 3, minute = 55), setOf(7), now))
    }

    @Test fun widgetSnapshotSharesTotalsAndNeverExposesHiddenRows() {
        val account = AccountEntity(id = 7, name = "نقدي", type = "CASH", openingPiasters = 20000)
        val credit = AccountEntity(id = 8, name = "Credit", type = "CREDIT", openingPiasters = 250000)
        val rows = listOf(expense(1, 0), expense(2, 0, hidden = true), expense(3, 0, deleted = true), expense(4, 1))
        val snap = widgetSnapshot(listOf(account, credit), rows, listOf(BudgetEntity("أكل", 6000)), false, now)
        assertEquals("١٥٥٫٠٠ ج.م", snap.balance)
        assertEquals("١٥٫٠٠ ج.م", snap.today)
        assertEquals(listOf(1L, 4L), snap.activities.map { it.id })
        assertEquals(50, snap.usedPercent)
        assertEquals(setOf(16, 17), snap.monthDays)
        val locked = widgetSnapshot(listOf(account), rows, emptyList(), true, now)
        assertEquals(MASKED_MONEY, locked.today)
        assertTrue(locked.activities.isEmpty())
        assertTrue(locked.monthDays.isEmpty())
    }

    @Test fun quickAmountsDoNotInterpretDecimalCommaAsThousands() {
        assertEquals(1500L, parseQuickAmount("١٥٫٠٠"))
        assertEquals(120L, parseQuickAmount("۱,۲"))
        assertEquals(50L, parseQuickAmount(".5"))
        assertNull(parseQuickAmount("15,000"))
        assertNull(parseQuickAmount("0"))
        assertNull(parseQuickAmount("١+٢"))
    }

    @Test fun keypadHandlesEmptyDecimalAndDeletesWithoutEditingOtherState() {
        assertEquals("0.", nextWidgetAmount("", "."))
        assertEquals("5.02", nextWidgetAmount("5.02", "8"))
        assertEquals("5.0", nextWidgetAmount("5.02", "delete"))
        assertEquals("4", nextWidgetAmount("0", "4"))
        assertEquals("12.", nextWidgetAmount("12.", "."))
    }
}
