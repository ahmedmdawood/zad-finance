package com.ahmed.zad

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MonthCycleTest {
    private val zone: ZoneId = ZoneId.of("Africa/Cairo")
    private fun at(year: Int, month: Int, day: Int, hour: Int = 12): ZonedDateTime =
        ZonedDateTime.of(year, month, day, hour, 0, 0, 0, zone)
    private fun expense(amount: Long, category: String, moment: ZonedDateTime, type: String = "EXPENSE") =
        TransactionEntity(type = type, amountPiasters = amount, accountId = 1, category = category,
            createdAt = moment.toInstant().toEpochMilli())

    @Test fun closingTwoMonthsComparesExactly() {
        val rows = listOf(
            expense(50_000, "أكل", at(2026, 11, 15)), expense(20_000, "مواصلات", at(2026, 11, 20)),
            expense(10_000, "نادرة", at(2026, 11, 25)), expense(999_999, "تحويل", at(2026, 11, 26), type = "TRANSFER"),
            expense(70_000, "أكل", at(2026, 12, 10)), expense(15_000, "مواصلات", at(2026, 12, 11)),
            expense(9_000, "قهوة", at(2026, 12, 12)),
        )
        val novemberStart = at(2026, 11, 1, 0).toInstant().toEpochMilli()
        val decemberStart = at(2026, 12, 1, 0).toInstant().toEpochMilli()
        val current = monthExpenseLines(rows, decemberStart, at(2026, 12, 31, 23).toInstant().toEpochMilli())
        val previous = monthExpenseLines(rows, novemberStart, decemberStart)
        assertEquals(listOf(70_000L, 15_000L, 9_000L), current.map { it.piasters })
        val comparison = compareMonths("١٠/١٢/٢٠٢٦", current, "١١/٢٠٢٦", previous)
        assertEquals(94_000L, comparison.totalPiasters)
        assertEquals(80_000L, comparison.previousTotalPiasters)
        assertEquals(listOf("أكل"), comparison.increased.map { it.category })
        assertEquals(20_000L, comparison.increased.single().now - comparison.increased.single().before)
        assertEquals(listOf("قهوة"), comparison.appeared.map { it.category })
        assertEquals(listOf("نادرة"), comparison.vanished.map { it.category })
        assertEquals(listOf("مواصلات"), comparison.dropped.map { it.category })
        assertEquals(comparison, monthComparisonFromJson(comparison.toJson()))
        assertEquals(emptyList<MonthLine>(), monthLinesFromJson("not json"))
    }

    @Test fun cycleStartFollowsTheLastCloseInsideThisMonth() {
        val now = at(2026, 12, 20)
        val monthStart = at(2026, 12, 1, 0).toInstant().toEpochMilli()
        val closedMidMonth = at(2026, 12, 10, 0).toInstant().toEpochMilli()
        val closedLastMonth = at(2026, 11, 10, 0).toInstant().toEpochMilli()
        assertEquals(closedMidMonth, cycleMonthStart(now, closedMidMonth))
        assertEquals(monthStart, cycleMonthStart(now, closedLastMonth))
        assertEquals(monthStart, cycleMonthStart(now, 0L))
    }

    @Test fun dailyBudgetAndThresholdsUseExactArithmetic() {
        assertEquals(30_000L, dailyBudgetPiasters(300_000L, 10))
        assertEquals(0L, dailyBudgetPiasters(-5_000L, 10))
        assertNull(dailyBudgetPiasters(null, 10))
        assertNull(dailyBudgetPiasters(300_000L, 0))
        assertEquals(12, daysLeftInMonth(at(2026, 12, 20)))
        assertEquals(0, budgetThreshold(74_999, 100_000))
        assertEquals(75, budgetThreshold(75_000, 100_000))
        assertEquals(75, budgetThreshold(89_999, 100_000))
        assertEquals(90, budgetThreshold(90_000, 100_000))
        assertEquals(90, budgetThreshold(150_000, 100_000))
        assertEquals(0, budgetThreshold(50_000, 0))
        assertEquals(75, newBudgetThreshold(80_000, 100_000, 0))
        assertEquals(0, newBudgetThreshold(80_000, 100_000, 75))
        assertEquals(90, newBudgetThreshold(95_000, 100_000, 75))
        assertEquals(0, newBudgetThreshold(95_000, 100_000, 90))
        assertEquals(90, budgetThreshold(99_999_999_999L, 100_000_000_000L))
    }

    @Test fun weeklySummaryComparesAndCountsQuietDays() {
        val now = at(2026, 12, 17)
        val rows = listOf(
            expense(30_000, "أكل", at(2026, 12, 15)), expense(10_000, "قهوة", at(2026, 12, 17)),
            expense(20_000, "أكل", at(2026, 12, 9)), expense(50_000, "مواصلات", at(2026, 12, 5)),
        )
        val week = weekSummary(rows, now)
        assertEquals(40_000L, week.totalPiasters)
        assertEquals(70_000L, week.previousTotalPiasters)
        assertEquals("أكل", week.topCategory)
        assertEquals(5, week.quietDays)
        val text = weeklySummaryText(rows, now)
        assertTrue(text, text.contains("أقل من الأسبوع اللي فات"))
        assertTrue(text, text.contains("أكل"))
        assertTrue(text, text.contains("٥"))
        assertTrue(weeklySummaryText(emptyList(), now).contains("مفيش مصروفات"))
        assertEquals(listOf(20L), newReleaseNotes(20, 19, true).map { it.code })
        assertEquals(listOf(20L, 19L), newReleaseNotes(20, 18, true).map { it.code })
    }

    @Test fun migrationToV4AddsMonthClosesAndKeepsEveryRow() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val name = "month-close-migration.db"
        val file = app.getDatabasePath(name)
        checkNotNull(file.parentFile).mkdirs()
        val schema = checkNotNull(javaClass.getResourceAsStream("/zad-v2-schema.sql")).bufferedReader().use { it.readText() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            for (statement in schema.split(';').map { it.trim() }.filter { it.isNotEmpty() }) old.execSQL(statement)
            old.execSQL("INSERT INTO accounts (id,name,type,openingPiasters,createdAt) VALUES(3,'cash','CASH',70000,1)")
            old.execSQL("INSERT INTO transactions (id,type,amountPiasters,accountId,category,note,createdAt) VALUES(4,'EXPENSE',20000,3,'أكل','legacy',1)")
            old.version = 2
        }
        val db = Room.databaseBuilder(app, ZadDatabase::class.java, name)
            .addMigrations(MIGRATION_2_3, MIGRATION_3_4).build()
        try {
            val dao = db.dao()
            assertEquals(20_000L, dao.transactionsFlow().first().single().amountPiasters)
            assertEquals(50_000L, accountBalance(dao.accountsFlow().first().single(), dao.transactionsFlow().first()))
            val id = dao.insertMonthClose(
                MonthCloseEntity(
                    closedAt = 5, periodStart = 1, periodEnd = 5, label = "٠٥/١٢/٢٠٢٦",
                    totalPiasters = 20_000, budgetPiasters = 100_000,
                    linesJson = monthLinesJson(listOf(MonthLine("أكل", 20_000))),
                    compareJson = compareMonths("٠٥/١٢/٢٠٢٦", listOf(MonthLine("أكل", 20_000)), "١١/٢٠٢٦", emptyList()).toJson(),
                )
            )
            val stored = checkNotNull(dao.monthCloseById(id))
            assertEquals(20_000L, stored.totalPiasters)
            assertEquals(listOf(MonthLine("أكل", 20_000)), monthLinesFromJson(stored.linesJson))
            assertEquals(listOf("أكل"), monthComparisonFromJson(stored.compareJson).appeared.map { it.category })
        } finally { db.close(); app.deleteDatabase(name) }
    }
}
