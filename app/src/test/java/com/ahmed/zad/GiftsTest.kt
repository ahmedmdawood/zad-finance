package com.ahmed.zad

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GiftsTest {
    private val zone: ZoneId = ZoneId.of("Africa/Cairo")
    private val now: ZonedDateTime = ZonedDateTime.of(2026, 12, 18, 20, 0, 0, 0, zone)
    private fun at(daysAgo: Long, hour: Int = 12) =
        now.minusDays(daysAgo).withHour(hour).toInstant().toEpochMilli()

    @Test fun statsCountRealDaysAndTheBusiestOne() {
        val rows = listOf(
            TransactionEntity(id = 1, type = "EXPENSE", amountPiasters = 120_000, accountId = 1, category = "أكل", createdAt = at(30)),
            TransactionEntity(id = 2, type = "EXPENSE", amountPiasters = 80_000, accountId = 1, category = "أكل", createdAt = at(2, 9)),
            TransactionEntity(id = 3, type = "INCOME", amountPiasters = 500_000, accountId = 1, category = "أخرى", createdAt = at(2, 18)),
            TransactionEntity(id = 4, type = "EXPENSE", amountPiasters = 5_000, accountId = 1, category = "قهوة", createdAt = at(2, 20)),
            TransactionEntity(id = 5, type = "EXPENSE", amountPiasters = 900_000, accountId = 1, category = "أكل", createdAt = at(1), deletedAt = 1),
        )
        val stats = appLifeStats(rows, now)
        assertEquals(4, stats.movements)
        assertEquals(3, stats.expenseMovements)
        assertEquals(205_000L, stats.totalExpensesPiasters)
        assertEquals(31, stats.daysTogether)
        assertEquals(3, stats.busiestDayCount)
        assertEquals("١٨/١١/٢٠٢٦", stats.firstDay)
        assertEquals("١٦/١٢/٢٠٢٦", stats.busiestDay)
        assertEquals(0, appLifeStats(emptyList(), now).movements)
    }

    @Test fun csvAndJsonKeepHugeAmountsExact() {
        val rows = listOf(
            TransactionEntity(id = 1, type = "EXPENSE", amountPiasters = 99_999_999_999, accountId = 1, category = "أكل", note = "سوبر, ماركت", createdAt = 5),
            TransactionEntity(id = 2, type = "EXPENSE", amountPiasters = 12_345_678_901, accountId = 1, category = "مواصلات", note = "بنزين", createdAt = 6),
            TransactionEntity(id = 3, type = "EXPENSE", amountPiasters = Long.MAX_VALUE, accountId = 1, category = "أخرى", note = "", createdAt = 7),
        )
        val csv = ledgerCsv(rows)
        assertTrue(csv.contains("99999999999,999999999.99"))
        assertTrue(csv.contains("12345678901,123456789.01"))
        assertTrue(csv.contains("9223372036854775807,92233720368547758.07"))
        assertTrue("comma in a note stays quoted", csv.contains("\"سوبر, ماركت\""))
        assertFalse(csv.contains("E9"))

        val json = dataKeyJson(
            accounts = listOf(AccountEntity(id = 1, name = "بنك", type = "BANK", openingPiasters = 250_000_000_000L)),
            transactions = rows,
            debts = listOf(DebtEntity(id = 1, person = "س", direction = "LENT", principalPiasters = 99_999_999_999, remainingPiasters = 1_000)),
            budgets = listOf(BudgetEntity(category = "أكل", limitPiasters = 100_000_000_000)),
            plans = listOf(PlanEntity(id = 1, name = "خطة", targetPiasters = 200_000_000_000)),
            allocations = listOf(AllocationEntity(id = 1, planId = 1, amountPiasters = 50_000_000_000, kind = "ALLOCATE")),
            categories = listOf(CategoryEntity("أكل", "أكل", "#77590E")),
            monthCloses = listOf(
                MonthCloseEntity(id = 1, closedAt = 9, periodStart = 1, periodEnd = 9, label = "٠٩/١٢/٢٠٢٦",
                    totalPiasters = 99_999_999_999, budgetPiasters = 100_000_000_000,
                    linesJson = monthLinesJson(listOf(MonthLine("أكل", 99_999_999_999))),
                    compareJson = compareMonths("٠٩/١٢/٢٠٢٦", listOf(MonthLine("أكل", 99_999_999_999)), "١١/٢٠٢٦", emptyList()).toJson()),
            ),
        )
        val root = JSONObject(json)
        assertEquals(3, root.getJSONArray("transactions").length())
        val first = root.getJSONArray("transactions").getJSONObject(0)
        assertEquals(99_999_999_999L, first.getLong("amount_piasters"))
        assertEquals("999999999.99", first.getString("amount_pounds"))
        assertEquals("92233720368547758.07", root.getJSONArray("transactions").getJSONObject(2).getString("amount_pounds"))
        assertEquals("2500000000.00", root.getJSONArray("accounts").getJSONObject(0).getString("opening_pounds"))
        assertEquals("1000000000.00", root.getJSONArray("budgets").getJSONObject(0).getString("limit_pounds"))
        assertEquals(1, root.getJSONArray("month_closes").length())
    }
}
