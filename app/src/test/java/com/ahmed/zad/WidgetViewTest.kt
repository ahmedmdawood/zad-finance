package com.ahmed.zad

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-ldrtl-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetViewTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun eachWidgetInflatesProductionRemoteViewsWithSampleValues() = runBlocking {
        val now = java.time.ZonedDateTime.of(2026, 12, 17, 19, 0, 0, 0, java.time.ZoneId.of("Africa/Cairo"))
        fun row(id: Long, amount: Long, category: String, date: java.time.ZonedDateTime) = TransactionEntity(
            id = id, type = "EXPENSE", amountPiasters = amount, category = category, accountId = 7,
            createdAt = date.toInstant().toEpochMilli(),
        )
        val rows = listOf(row(1, 1500, "أكل", now.minusHours(1)), row(2, 2200, "مواصلات", now.minusHours(4)),
            row(3, 550, "أكل", now.minusHours(5)), row(4, 7800, "تسوق", now.minusDays(1)),
            row(5, 23800, "فواتير", now.minusDays(3)), row(6, 30000, "أكل", now.minusMonths(1)))
        val account = AccountEntity(id = 7, name = "المحفظة", type = "CASH", openingPiasters = 150000)
        val plan = PlanEntity(id = 1, name = "سماعات", targetPiasters = 100000)
        val plans = listOf(plan)
        val allocations = listOf(AllocationEntity(planId = 1, amountPiasters = 35000, kind = "ALLOCATE"))
        val snap = widgetSnapshot(listOf(account), rows, listOf(BudgetEntity("أكل", 60000)), false, now, plans, allocations)
        val prefs = ZadPrefs(app)
        prefs.quickPresetAccountId = account.id
        prefs.setPresetAmount(WidgetPreset.COFFEE.name, 1500L)
        WidgetKeys.clear(app, 42)
        "42.50".forEach { WidgetKeys.accept(app, 42, it.toString()) }

        val sizes = listOf(100 to 38, 244 to 104, 244 to 46, 244 to 104, 244 to 104, 100 to 38,
            100 to 38, 244 to 340, 244 to 128, 244 to 228, 244 to 104, 244 to 46)
        assertEquals(sizes.size, ZadWidget.entries.size)
        for ((index, variant) in ZadWidget.entries.withIndex()) {
            val (width, height) = sizes[index]
            val views = BalanceWidgetProvider.renderWidget(app, variant, snap, now, themeScheme("gold", 0), 42)
            val view = views.apply(app, FrameLayout(app))
            assertNotNull(variant.name, view.findViewById<View>(R.id.widget_title))
            view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, width, height)
            fun expect(res: Int, value: String) {
                val label = view.findViewById<TextView>(res)
                assertTrue("${variant.name}: ${label.text} should contain $value", label.text.toString().contains(value))
                assertEquals(variant.name, View.VISIBLE, label.visibility)
            }
            when (variant) {
                ZadWidget.TODAY -> { expect(R.id.widget_amount, "٤٢٫٥٠"); assertNotNull(view.findViewById<ImageView>(R.id.widget_add).drawable) }
                ZadWidget.BALANCE -> expect(R.id.widget_amount, "٨٤١٫٥٠")
                ZadWidget.LOGGED -> expect(R.id.widget_amount, "٣ مصاريف")
                ZadWidget.RECENT -> expect(R.id.widget_fourth, "٧٨٫٠٠")
                ZadWidget.BUDGET -> expect(R.id.widget_budget_amount, "٢٤١٫٥٠")
                ZadWidget.CATEGORIES -> expect(R.id.widget_category1, "فواتير")
                ZadWidget.SHORTCUTS -> expect(R.id.widget_coffee, "١٥")
                ZadWidget.DASHBOARD -> {
                    expect(R.id.widget_amount, "٤٢٫٥٠")
                    expect(R.id.widget_month_amount, "٣٥٨٫٥٠")
                    expect(R.id.widget_fifth, "٢٣٨٫٠٠")
                    expect(R.id.widget_budget_amount, "٢٤١٫٥٠")
                }
                ZadWidget.KEYPAD -> {
                    expect(R.id.widget_key_amount, "٤٢٫٥٠")
                    assertNotNull(view.findViewById<ImageView>(R.id.widget_key_delete).drawable)
                }
                ZadWidget.CALENDAR -> expect(R.id.widget_calendar_month, "ديسمبر ٢٠٢٦")
                ZadWidget.GOALS -> expect(R.id.widget_goal1, "٣٥٪")
                ZadWidget.COMPARE -> { expect(R.id.widget_compare_amounts, "٣٠٠٫٠٠"); expect(R.id.widget_compare_ratio, "١٩٪") }
            }
            writeScreenshot(view, width, height, variant.name.lowercase())
        }
    }

    @Test fun keypadInstancesKeepTheirOwnDraftAndLockMasksIt() = runBlocking {
        val prefs = ZadPrefs(app)
        prefs.privacyHidden = false
        prefs.appLockEnabled = false
        val a = 101
        val b = 102
        WidgetKeys.accept(app, a, "9")
        WidgetKeys.accept(app, a, ".")
        WidgetKeys.accept(app, b, "1")
        WidgetKeys.accept(app, b, "category")
        assertEquals("9.", WidgetKeys.draft(app, a).amount)
        assertEquals("1", WidgetKeys.draft(app, b).amount)
        assertNotEquals(WidgetKeys.draft(app, a).category, WidgetKeys.draft(app, b).category)
        prefs.appLockEnabled = true
        WidgetKeys.accept(app, a, "7")
        assertEquals("9.", WidgetKeys.draft(app, a).amount)
        val view = WidgetKeys.views(app, a, themeScheme("amethyst", 1), true).apply(app, FrameLayout(app))
        assertEquals(MASKED_MONEY, view.findViewById<TextView>(R.id.widget_key_amount).text.toString())
        WidgetKeys.clear(app, a)
        assertEquals("", WidgetKeys.draft(app, a).amount)
        assertEquals("1", WidgetKeys.draft(app, b).amount)
    }

    private fun writeScreenshot(view: View, width: Int, height: Int, name: String) {
        val image = Bitmap.createBitmap(width * 2, height * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.scale(2f, 2f)
        view.draw(canvas)
        File("build/test-evidence/widget-layouts/$name.png").also { it.parentFile?.mkdirs() }.outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
