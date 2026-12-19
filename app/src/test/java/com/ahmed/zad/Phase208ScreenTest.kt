package com.ahmed.zad

import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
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
class Phase208ScreenTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val zone: ZoneId = ZoneId.of("Africa/Cairo")
    private fun at(year: Int, month: Int, day: Int): Long =
        ZonedDateTime.of(year, month, day, 12, 0, 0, 0, zone).toInstant().toEpochMilli()

    @Before fun clearBefore() { ZadDatabase.closeInstance(); app.deleteDatabase("zad.db") }
    @After fun clearAfter() { TestVms.cancelAll(); ZadDatabase.closeInstance(); app.deleteDatabase("zad.db") }

    @Test fun homeDailyBudgetSettingsAndMonthComparisonScreens() {
        ZadPrefs(app).apply { userName = "أحمد"; dailyReminderEnabled = false; privacyHidden = false; appLockEnabled = false }
        val now = ZonedDateTime.now(zone)
        val db = ZadDatabase.get(app)
        runBlocking { db.withTransaction {
            val dao = db.dao()
            val id = dao.insertAccount(AccountEntity(name = "البنك", type = "BANK", openingPiasters = 5_000_000))
            dao.insertBudget(BudgetEntity(category = "أكل", limitPiasters = 1_000_000))
            val thisMonth = now.withDayOfMonth(2).toInstant().toEpochMilli()
            val lastMonth = now.minusMonths(1).withDayOfMonth(5).toInstant().toEpochMilli()
            dao.insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 420_000, accountId = id, category = "أكل", note = "سوبر ماركت", createdAt = thisMonth))
            dao.insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 260_000, accountId = id, category = "مواصلات", note = "بنزين", createdAt = thisMonth + 1000))
            dao.insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 300_000, accountId = id, category = "أكل", note = "الشهر اللي فات", createdAt = lastMonth))
            dao.insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 90_000, accountId = id, category = "قهوة", note = "قهوة", createdAt = lastMonth + 1000))
        } }
        val vm = TestVms.create(app)
        val route = mutableStateOf("home")
        val closeId = mutableStateOf(0L)
        lateinit var host: android.view.View
        compose.setContent {
            host = LocalView.current
            ZadAppTheme("gold", 0) { Surface {
                when (route.value) {
                    "home" -> HomeTab(vm)
                    "settings" -> SettingsTab(vm)
                    else -> MonthCloseScreen(vm, closeId.value)
                }
            } }
        }
        await("ميزانيتك اليومية لحد آخر الشهر")
        capture(host, "home-daily-budget")
        compose.runOnIdle { vm.closeCurrentMonth() }
        var stored: MonthCloseEntity? = null
        val deadline = System.currentTimeMillis() + 15000
        while (stored == null && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(50)
            stored = runBlocking { db.dao().lastMonthClose() }
        }
        val close = checkNotNull(stored) { "month close was not stored" }
        assertEquals(680_000L, close.totalPiasters)
        compose.runOnIdle { closeId.value = close.id; route.value = "close" }
        await("زاد")
        compose.onNodeWithText("فئات جديدة ظهرت").assertIsDisplayed()
        compose.onNodeWithText("فئات اختفت").assertIsDisplayed()
        compose.onNodeWithText("إجمالي كل شهر").assertIsDisplayed()
        capture(host, "month-close")
        compose.runOnIdle { route.value = "settings" }
        await("الإعدادات")
        compose.onNodeWithText("اقفل الفترة الحالية وابدأ فترة جديدة مع مقارنة محفوظة", useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
        capture(host, "settings-month")
    }

    private fun await(label: String) = compose.waitUntil(12000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
    }

    private fun capture(host: android.view.View, name: String) = compose.runOnIdle {
        val file = File("build/test-evidence/phase208/$name.png")
        file.parentFile?.mkdirs()
        screenshotOfView(host, file)
    }
}
