package com.ahmed.zad

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Smoke suite for the R8-minified release build.
 *
 * Everything here goes through the outside of the app only: activity and receiver
 * names as strings (they come from the manifest, so R8 cannot rename them), visible
 * Arabic text, and the SQLite file. Nothing references a ZAD class or method, so
 * obfuscation cannot make these tests fail for the wrong reason. They answer one
 * question: does the shipped, minified APK still open, navigate, keep its widgets
 * registered and still write to its database?
 *
 * The full behaviour suite stays on the debug build; this one only has to prove the
 * minified build is alive.
 */
@RunWith(AndroidJUnit4::class)
class ReleaseSmokeTest {

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val device by lazy { UiDevice.getInstance(instrumentation) }

    private val packageName = "dev.ahmeddawood.zadfinance"
    private val mainActivity = "$packageName/com.ahmed.zad.MainActivity"
    private val quickActivity = "$packageName/com.ahmed.zad.QuickExpenseActivity"

    @Before
    fun freshStart() {
        // Start every check from a cold app: a leftover activity would keep the
        // view model (and the preferences) from the previous test.
        device.executeShellCommand("am force-stop $packageName")
        device.waitForIdle()
    }

    private fun launch(component: String) {
        context.startActivity(
            Intent().setClassName(packageName, component.substringAfter('/')).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        device.waitForIdle()
    }

    private fun findText(text: String, timeoutMs: Long = 8_000): UiObject2? =
        device.wait(Until.findObject(By.text(text)), timeoutMs)

    private fun scrollToText(text: String, timeoutMs: Long = 8_000): UiObject2? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            device.wait(Until.findObject(By.text(text)), 500)?.let { return it }
            device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4,
                device.displayWidth / 2, device.displayHeight / 4, 20)
            device.waitForIdle()
        }
        return null
    }

    /** The database is created on the app's first real use, so wait for the file. */
    private fun openDatabase(timeoutMs: Long = 15_000): SQLiteDatabase {
        val path = context.getDatabasePath("zad.db")
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (path.exists()) {
                runCatching {
                    return SQLiteDatabase.openDatabase(path.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
                }
            }
            Thread.sleep(300)
        }
        throw AssertionError("the app never created its database at $path")
    }

    /**
     * A fresh install opens on the onboarding screen. Rather than driving that
     * form, the preference it writes is set directly: it is the same key the app
     * reads, and it keeps the smoke suite from depending on a Compose text field
     * accepting injected text.
     */
    private fun skipOnboarding() {
        context.getSharedPreferences("zad_prefs", android.content.Context.MODE_PRIVATE)
            .edit()
            .putString("user_name", "أحمد")
            .putString("theme_id", "gold")
            .commit()
    }

    @Test
    fun appOpensAndShowsHome() {
        skipOnboarding()
        launch(mainActivity)
        assertNotNull("home tab label missing", findText("الرئيسية", 12_000))
        assertNotNull("accounts tab label missing", findText("الحسابات"))
        assertNotNull("settings tab label missing", findText("الإعدادات"))
    }

    @Test
    fun databaseIsCreatedWithItsTables() {
        skipOnboarding()
        launch(mainActivity)
        device.waitForIdle()
        openDatabase().use { db ->
            val tables = mutableSetOf<String>()
            db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
                while (c.moveToNext()) tables += c.getString(0)
            }
            for (expected in listOf(
                "accounts", "transactions", "debts", "debt_payments", "salary_confirmations",
                "recurring_obligations", "obligation_occurrences", "financial_plans",
                "custom_categories", "category_budgets", "plan_allocation_history", "month_closes",
            )) {
                assertTrue("missing table $expected", tables.contains(expected))
            }
        }
    }

    @Test
    fun widgetProvidersStayRegistered() {
        val manager = AppWidgetManager.getInstance(context)
        val installed = manager.installedProviders.map { it.provider.packageName + "/" + it.provider.className }.toSet()
        val expected = listOf(
            "TodayWidgetProvider", "BalanceWidgetProvider", "ShortcutsWidgetProvider",
            "BudgetWidgetProvider", "CategoriesWidgetProvider", "TotalBalanceWidgetProvider",
            "LoggedWidgetProvider", "DashboardWidgetProvider", "KeypadWidgetProvider",
            "CalendarWidgetProvider", "GoalsWidgetProvider", "CompareWidgetProvider",
        )
        val missing = expected.filter { simple -> installed.none { it.endsWith(".$simple") } }
        assertTrue("widget providers missing after R8: $missing", missing.isEmpty())
        // The receiver that the widgets use for their buttons must exist too.
        val receiver = ComponentName(packageName, "com.ahmed.zad.WidgetKeyReceiver")
        assertNotNull(context.packageManager.getReceiverInfo(receiver, 0))
    }

    @Test
    fun settingsAndCrashScreenOpen() {
        skipOnboarding()
        launch(mainActivity)
        val settingsTab = findText("الإعدادات", 12_000)
        assertNotNull("settings tab missing", settingsTab)
        settingsTab!!.click()
        device.waitForIdle()
        val crashGroup = scrollToText("آخر عطل محلي", 10_000)
        assertNotNull("crash group missing in settings", crashGroup)
        crashGroup!!.click()
        device.waitForIdle()
        val open = scrollToText("عرض آخر عطل", 8_000)
        assertNotNull("crash screen button missing", open)
        open!!.click()
        device.waitForIdle()
        assertNotNull("crash screen did not open", findText("رجوع", 8_000))
    }

    @Test
    fun quickExpenseRecordsAPiasterExactAmount() {
        skipOnboarding()
        launch(mainActivity)
        device.waitForIdle()
        // Seed one account straight in the database: no app class is involved, and
        // the quick-add screen needs somewhere to book the expense.
        openDatabase().use { db ->
            db.execSQL("DELETE FROM transactions")
            db.execSQL("DELETE FROM accounts")
            db.execSQL(
                "INSERT INTO accounts (id, name, type, openingPiasters, openingExpression, " +
                    "creditLimitPiasters, creditLimitExpression, createdAt) " +
                    "VALUES (1, 'نقدي', 'CASH', 100000, '1000', NULL, NULL, 0)",
            )
        }

        launch(quickActivity)
        val field: UiObject2? = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 10_000)
        assertNotNull("amount field missing in quick add", field)
        field!!.click()
        field.text = "12.34"
        device.waitForIdle()
        val save = findText("حفظ", 8_000)
        assertNotNull("save button missing", save)
        save!!.click()
        device.waitForIdle()

        var amount = -1L
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline && amount <= 0) {
            openDatabase().use { db ->
                db.rawQuery("SELECT amountPiasters FROM transactions ORDER BY id DESC LIMIT 1", null).use { c ->
                    if (c.moveToFirst()) amount = c.getLong(0)
                }
            }
            if (amount <= 0) Thread.sleep(500)
        }
        assertEquals("the expense was not stored to the piaster", 1234L, amount)
    }
}
