package com.ahmed.zad

import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.withTransaction
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-ldrtl-w393dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExpenseRangeTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val zone: ZoneId = ZoneId.of("Africa/Cairo")
    private val now: ZonedDateTime = ZonedDateTime.now(zone)

    @Before fun clearBefore() { ZadDatabase.closeInstance(); app.deleteDatabase("zad.db") }
    @After fun clearAfter() { TestVms.cancelAll(); ZadDatabase.closeInstance(); app.deleteDatabase("zad.db") }

    private fun expense(amount: Long, daysAgo: Long, type: String = "EXPENSE") =
        TransactionEntity(type = type, amountPiasters = amount, accountId = 1, category = "أكل",
            createdAt = now.minusDays(daysAgo).toInstant().toEpochMilli())

    @Test fun threeTapsReturnToTheFirstFaceAndTheFlipAlternates() {
        assertEquals(0, heroFace(0)); assertEquals(1, heroFace(1)); assertEquals(2, heroFace(2))
        assertEquals(0, heroFace(3)); assertEquals(1, heroFace(4)); assertEquals(2, heroFace(5))
        assertEquals(0f, heroRestRotation(0)); assertEquals(180f, heroRestRotation(1))
        assertEquals(0f, heroRestRotation(2)); assertEquals(180f, heroRestRotation(3))
    }

    @Test fun rangeNormalizesParsesAndSumsOnlyExpenses() {
        val inverted = normalizeRange(5_000, 1_000)
        assertEquals(1_000L, inverted.start); assertEquals(5_000L, inverted.end)
        val today = now.toLocalDate()
        assertEquals(
            today.atStartOfDay(zone).toInstant().toEpochMilli(),
            parseRangeDate(formatRangeDate(today.atStartOfDay(zone).toInstant().toEpochMilli(), zone), zone),
        )
        assertNull(parseRangeDate("٣١/٢/٢٠٢٦", zone))
        assertNull(parseRangeDate("مش تاريخ", zone))
        val rows = listOf(
            expense(120_000, 2), expense(80_000, 10), expense(500_000, 90), expense(999_999, 1, type = "TRANSFER"),
        )
        val last30 = lastDaysRange(30, now)
        assertEquals(200_000L, rangeExpenseTotal(rows, last30))
        assertEquals(2, rangeExpenseCount(rows, last30))
        assertEquals(700_000L, rangeExpenseTotal(rows, lastDaysRange(3650, now)))
        assertEquals(0L, rangeExpenseTotal(emptyList(), last30))
        assertEquals(0, rangeExpenseCount(rows, ExpenseRange(now.plusDays(5).toInstant().toEpochMilli(), now.plusDays(9).toInstant().toEpochMilli())))
    }

    @Test fun pickedRangeSurvivesANewViewModel() {
        val first = TestVms.create(app)
        val start = now.minusDays(5).toInstant().toEpochMilli()
        val end = now.toInstant().toEpochMilli()
        first.setExpenseRange(end, start) // deliberately inverted
        assertEquals(start, ZadPrefs(app).expenseRangeStart)
        assertEquals(end, ZadPrefs(app).expenseRangeEnd)
        val second = TestVms.create(app)
        assertEquals(start, second.expenseRange.value.start)
        assertEquals(end, second.expenseRange.value.end)
        second.setExpenseRange(0L, 0L)
    }

    @Test fun cardCyclesThreeFacesAndShowsThePickedPeriod() {
        ZadPrefs(app).apply { userName = "أحمد"; dailyReminderEnabled = false; privacyHidden = false; appLockEnabled = false }
        val db = ZadDatabase.get(app)
        runBlocking { db.withTransaction {
            val id = db.dao().insertAccount(AccountEntity(name = "البنك", type = "BANK", openingPiasters = 5_000_000))
            db.dao().insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 120_000, accountId = id, category = "أكل", note = "سوبر", createdAt = now.minusDays(2).toInstant().toEpochMilli()))
            db.dao().insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 80_000, accountId = id, category = "مواصلات", note = "بنزين", createdAt = now.minusDays(9).toInstant().toEpochMilli()))
            db.dao().insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 500_000, accountId = id, category = "أكل", note = "قديم", createdAt = now.minusDays(90).toInstant().toEpochMilli()))
        } }
        val vm = TestVms.create(app)
        lateinit var host: android.view.View
        compose.setContent { host = LocalView.current; ZadAppTheme("gold", 0) { Surface { HomeTab(vm) } } }
        await("زاد")
        val flip = { compose.onNodeWithContentDescription("اقلب البطاقة").performClick(); compose.waitForIdle() }
        flip(); await("حساباتك")
        flip(); await("توتال المصاريف")
        assertEquals(200_000L, vm.expenseRangeTotal.value)
        compose.onNodeWithText(formatMoney(200_000L)).assertExists()
        capture(host, "hero-expenses")
        compose.onNodeWithText("تعديل الفترة").performClick()
        compose.waitForIdle()
        await("فترة المصاريف")
        capture(host, "hero-range-panel")
        compose.onNodeWithText("إلغاء").performClick()
        compose.waitForIdle()
        flip(); await("زاد")
        assertEquals(0, heroFace(3))
    }

    private fun await(label: String) = compose.waitUntil(12000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
    }

    private fun captureRoot(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val file = File("build/test-evidence/phase209/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun capture(host: android.view.View, name: String) = compose.runOnIdle {
        val file = File("build/test-evidence/phase209/$name.png")
        file.parentFile?.mkdirs()
        screenshotOfView(host, file)
    }
}
