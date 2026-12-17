package com.ahmed.zad

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-ldrtl-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeLedgerValuesTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val now = ZonedDateTime.parse("2026-12-17T19:00:00+02:00[Africa/Cairo]")
    private val longLabel = "اسم عربي طويل جدًا لاختبار العرض في مساحة محدودة ".repeat(8)
    private val billionLessOne = 99_999_999_999L
    private fun seed(value: Long = billionLessOne): WidgetSnapshot {
        val account = AccountEntity(id = 1, name = longLabel, type = "CASH", openingPiasters = 250_000_000_000L)
        val plan = PlanEntity(id = 1, name = longLabel, targetPiasters = 200_000_000_000L)
        val row = TransactionEntity(id = 1, type = "EXPENSE", amountPiasters = value, accountId = 1,
            category = longLabel, createdAt = now.toInstant().toEpochMilli())
        val more = row.copy(id = 2, amountPiasters = 12_345_678_901L, category = "مواصلات", createdAt = now.minusDays(1).toInstant().toEpochMilli())
        return widgetSnapshot(listOf(account), if (value == billionLessOne) listOf(row, more) else listOf(row),
            emptyList(), false, now, listOf(plan), listOf(AllocationEntity(planId = 1, amountPiasters = 50_000_000_000L, kind = "ALLOCATE")))
    }

    @Test fun exactAmountsMonthlySumTransferAndCardRepayment() {
        val parsed = evaluateToPiasters("٩٩٩٬٩٩٩٬٩٩٩٫٩٩").first
        assertEquals(billionLessOne, parsed)
        assertEquals("١١٢٣٤٥٦٧٨٩٫٠٠ ج.م", seed().month)
        assertEquals("١٣٧٦٥٤٣٢١١٫٠٠ ج.م", seed().balance)
        val bank = AccountEntity(id = 1, name = longLabel, type = "BANK", openingPiasters = 200_000_000_000L)
        val cash = AccountEntity(id = 2, name = "نقدي", type = "CASH", openingPiasters = 10_000_000_000L)
        val credit = AccountEntity(id = 3, name = "بطاقة", type = "CREDIT", openingPiasters = 0L)
        val tx = listOf(TransactionEntity(type = "TRANSFER", amountPiasters = parsed, accountId = 1, toAccountId = 2),
            TransactionEntity(type = "CARD_PURCHASE", amountPiasters = 25_000_000_000L, accountId = 3),
            TransactionEntity(type = "CARD_PAYMENT", amountPiasters = 12_500_000_000L, accountId = 2, toAccountId = 3))
        assertEquals(100_000_000_001L, accountBalance(bank, tx))
        assertEquals(97_499_999_999L, accountBalance(cash, tx))
        assertEquals(12_500_000_000L, accountBalance(credit, tx))
        assertEquals(99_999_999_999L, projectedSpend(99_999_999_999L, 31, 31))
        assertEquals(Long.MAX_VALUE, projectedSpend(Long.MAX_VALUE, 31, 31))
        assertNull(projectedSpend(Long.MAX_VALUE, 31, 30))
        assertEquals(Long.MAX_VALUE, evaluateToPiasters("92233720368547758.07").first)
        assertThrows(EvalException::class.java) { evaluateToPiasters("92233720368547758.08") }
    }

    @Test fun amountAndNameLayouts() {
        val cases = listOf(Triple(ZadWidget.TODAY, 100 to 38, R.id.widget_amount),
            Triple(ZadWidget.BALANCE, 100 to 38, R.id.widget_amount),
            Triple(ZadWidget.DASHBOARD, 244 to 340, R.id.widget_month_amount),
            Triple(ZadWidget.CATEGORIES, 244 to 104, R.id.widget_category1),
            Triple(ZadWidget.GOALS, 244 to 104, R.id.widget_goal1))
        for ((variant, size, id) in cases) {
            val view = BalanceWidgetProvider.renderWidget(app, variant, seed(), now, themeScheme("gold", 0)).apply(app, FrameLayout(app))
            render(view, size, variant.name.lowercase())
            val label = view.findViewById<TextView>(id)
            val ellipsis = label.layout?.getEllipsisCount(0) ?: -1
            println("ZAD_LARGE ${variant.name}: font=${label.textSize}, width=${label.width}, measured=${label.paint.measureText(label.text.toString())}, ellipsized=$ellipsis")
            if (variant in setOf(ZadWidget.TODAY, ZadWidget.BALANCE, ZadWidget.DASHBOARD)) {
                assertEquals(variant.name, 0, ellipsis)
            }
        }
        val view = BalanceWidgetProvider.renderWidget(app, ZadWidget.TODAY, seed(Long.MAX_VALUE), now, themeScheme("gold", 0)).apply(app, FrameLayout(app))
        render(view, 100 to 38, "today-maximum")
        val largest = view.findViewById<TextView>(R.id.widget_amount)
        assertEquals(0, largest.layout.getEllipsisCount(0))
        assertEquals(formatMoney(Long.MAX_VALUE), largest.contentDescription.toString())
    }

    private fun render(view: View, size: Pair<Int, Int>, key: String) {
        val (w, h) = size
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w * 2, h * 2, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).let { canvas -> canvas.drawColor(android.graphics.Color.WHITE); canvas.scale(2f, 2f); view.draw(canvas) }
        File("build/test-evidence/large-values/$key.png").also { it.parentFile?.mkdirs() }.outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
