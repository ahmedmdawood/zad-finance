package com.ahmed.zad

import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.withTransaction
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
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
class GiftsUiTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val zone: ZoneId = ZoneId.of("Africa/Cairo")

    @Before fun clear() {
        ZadDatabase.closeInstance(); app.deleteDatabase("zad.db")
        app.getSharedPreferences("zad_prefs", android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After fun clean() { TestVms.cancelAll(); ZadDatabase.closeInstance(); app.deleteDatabase("zad.db") }

    private fun seed() {
        val db = ZadDatabase.get(app)
        val now = ZonedDateTime.now(zone)
        runBlocking { db.withTransaction {
            val dao = db.dao()
            val id = dao.insertAccount(AccountEntity(name = "البنك", type = "BANK", openingPiasters = 250_000_000_000L))
            dao.insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 99_999_999_999L, accountId = id, category = "أكل", note = "قديم", createdAt = now.minusDays(40).toInstant().toEpochMilli()))
            dao.insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 12_345_678_901L, accountId = id, category = "مواصلات", note = "بنزين", createdAt = now.minusDays(3).toInstant().toEpochMilli()))
            dao.insertBudget(BudgetEntity(category = "أكل", limitPiasters = 100_000_000_000L))
            dao.insertDebt(DebtEntity(person = "س", direction = "LENT", principalPiasters = 99_999_999_999L, remainingPiasters = 1_000L))
        } }
    }

    @Test fun giftsStayHiddenBeforeFiftyAndOpenAfter() {
        val vm = TestVms.create(app)
        vm.checkSecretGate(SECRET_GATE_PHRASE)
        (1..49).forEach { vm.markSecretFound(it) }
        var host: android.view.View? = null
        compose.setContent {
            host = LocalView.current
            ZadAppTheme("fifty", 1) { Surface { GiftsScreen(vm) } }
        }
        compose.waitForIdle()
        compose.onNodeWithText("الهدايا بتفتح لما تلاقي الخمسين كلهم.").assertExists()
        compose.onNodeWithText("هدايا الخمسين").assertDoesNotExist()
    }

    @Test fun giftsScreenShowsTheFourGifts() {
        seed()
        val vm = TestVms.create(app)
        vm.checkSecretGate(SECRET_GATE_PHRASE)
        (1..SECRET_TOTAL).forEach { vm.markSecretFound(it) }
        lateinit var host: android.view.View
        compose.setContent {
            host = LocalView.current
            ZadAppTheme("fifty", 1) { Surface { GiftsScreen(vm) } }
        }
        compose.waitForIdle()
        compose.onNodeWithText("هدايا الخمسين").assertExists()
        compose.onNodeWithText("ثيم الخمسين").assertExists()
        compose.onNodeWithText("الوضع الخام").assertExists()
        compose.onNodeWithText("مفتاح بياناتك").assertExists()
        compose.onNodeWithText("زاد في عينيك").assertExists()
        compose.onNodeWithText("اعرض إحصائياتك").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("إجمالي المصاريف").assertExists()
        capture(host, "gifts-screen")
    }

    @Test fun rawModeIsReadOnlyAndShowsStoredRows() {
        seed()
        val vm = TestVms.create(app)
        lateinit var host: android.view.View
        compose.setContent {
            host = LocalView.current
            ZadAppTheme("fifty", 1) { Surface { RawDataScreen(vm) } }
        }
        compose.waitForIdle()
        compose.onNodeWithText("الوضع الخام").assertExists()
        compose.onNodeWithText("accounts · ١").assertExists()
        compose.onNodeWithText("قراءة فقط. الجداول زي ما هي في قاعدة البيانات، والمبالغ بالقروش.").assertExists()
        // no editing affordances exist on this screen
        compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().let { assertEquals(0, it.size) }
        capture(host, "raw-mode")
    }

    private fun capture(host: android.view.View, name: String) = compose.runOnIdle {
        val file = File("build/test-evidence/gifts/$name.png")
        file.parentFile?.mkdirs()
        screenshotOfView(host, file)
    }
}
