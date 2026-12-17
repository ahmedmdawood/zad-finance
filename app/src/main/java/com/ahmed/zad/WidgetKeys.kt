package com.ahmed.zad

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.flow.first
import java.math.BigDecimal

internal data class WidgetDraft(val amount: String = "", val category: Int = 0, val status: String = "", val over: Boolean = false)

/** Only the launcher-facing PendingIntents from this app can send keys. Drafts are isolated by widget ID. */
class WidgetKeyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != WidgetKeys.ACTION) return
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val key = intent.getStringExtra("key") ?: return
        val pending = goAsync()
        ZadBackground.launch("widget", pending) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            if (manager.getAppWidgetInfo(widgetId)?.provider != ComponentName(app, KeypadWidgetProvider::class.java)) return@launch
            WidgetKeys.accept(app, widgetId, key)
            val prefs = ZadPrefs(app)
            manager.updateAppWidget(widgetId, WidgetKeys.views(app, widgetId, themeScheme(prefs.themeId, prefs.darkOverride),
                prefs.privacyHidden || prefs.appLockEnabled))
        }
    }
}

internal object WidgetKeys {
    const val ACTION = "com.ahmed.zad.WIDGET_KEY"
    private val categories = listOf("أخرى") + EXPENSE_CATEGORIES.filterNot { it == "أخرى" }
    private val digits = listOf(R.id.widget_key_0, R.id.widget_key_1, R.id.widget_key_2, R.id.widget_key_3, R.id.widget_key_4,
        R.id.widget_key_5, R.id.widget_key_6, R.id.widget_key_7, R.id.widget_key_8, R.id.widget_key_9)
    private fun prefs(context: Context) = context.getSharedPreferences("zad_widget_keypad", Context.MODE_PRIVATE)

    fun draft(context: Context, id: Int): WidgetDraft = prefs(context).let { store ->
        WidgetDraft(store.getString("a_$id", "").orEmpty(), store.getInt("c_$id", 0).coerceIn(categories.indices),
            store.getString("s_$id", "").orEmpty(), store.getBoolean("o_$id", false))
    }

    private fun persist(context: Context, id: Int, draft: WidgetDraft) {
        prefs(context).edit().putString("a_$id", draft.amount).putInt("c_$id", draft.category)
            .putString("s_$id", draft.status).putBoolean("o_$id", draft.over).apply()
    }

    fun clear(context: Context, id: Int) {
        prefs(context).edit().remove("a_$id").remove("c_$id").remove("s_$id").remove("o_$id").apply()
    }

    private fun keyIntent(context: Context, id: Int, key: String): PendingIntent = PendingIntent.getBroadcast(
        context, 66, Intent(context, WidgetKeyReceiver::class.java).apply {
            action = ACTION
            data = Uri.Builder().scheme("zad-internal").authority("keypad").appendPath(id.toString()).appendPath(key).build()
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            putExtra("key", key)
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun views(context: Context, id: Int, palette: ColorScheme, masked: Boolean): RemoteViews {
        val draft = draft(context, id)
        val quick = ZadNotifications.openExpenseIntent(context, 68, "OPEN_MASKED_KEYPAD")
        return RemoteViews(context.packageName, R.layout.widget_keypad).apply {
            setInt(R.id.widget_bg, "setColorFilter", palette.surface.toArgb())
            setTextColor(R.id.widget_title, palette.onSurfaceVariant.toArgb())
            setTextViewText(R.id.widget_title, if (masked) "افتح التسجيل الآمن" else draft.status.ifBlank { "لوحة تسجيل مصروف" })
            setTextViewText(R.id.widget_key_amount, if (masked) MASKED_MONEY else arabicDigits(draft.amount.ifBlank { "0.00" }))
            setTextColor(R.id.widget_key_amount, palette.onSurface.toArgb())
            setTextViewText(R.id.widget_key_category, if (masked) "الفئة مخفية" else "الفئة: ${categories[draft.category]}")
            setTextViewText(R.id.widget_key_save, if (masked) "تسجيل آمن" else if (draft.over) "أكد الحفظ" else "حفظ")
            setOnClickPendingIntent(R.id.widget_key_save, if (masked) quick else keyIntent(context, id, "save"))
            setTextColor(R.id.widget_key_save, palette.primary.toArgb())
            val keys = digits.mapIndexed { index, res -> res to index.toString() } + listOf(
                R.id.widget_key_category to "category", R.id.widget_key_delete to "delete", R.id.widget_key_dot to ".",
            )
            keys.forEach { (view, key) ->
                if (view == R.id.widget_key_delete) setInt(view, "setColorFilter", palette.primary.toArgb())
                else setTextColor(view, palette.primary.toArgb())
                setViewVisibility(view, if (masked) View.INVISIBLE else View.VISIBLE)
                setOnClickPendingIntent(view, if (masked) null else keyIntent(context, id, key))
            }
        }
    }

    suspend fun accept(context: Context, id: Int, key: String) {
        val settings = ZadPrefs(context)
        if (settings.privacyHidden || settings.appLockEnabled) return
        val draft = draft(context, id)
        val update = when (key) {
            "save" -> save(context, draft, settings)
            "category" -> draft.copy(category = (draft.category + 1) % categories.size, status = "", over = false)
            "delete", ".", in (0..9).map { it.toString() } -> draft.copy(amount = nextWidgetAmount(draft.amount, key), status = "", over = false)
            else -> draft
        }
        persist(context, id, update)
    }

    private suspend fun save(context: Context, draft: WidgetDraft, settings: ZadPrefs): WidgetDraft {
        val amount = runCatching { BigDecimal(draft.amount).movePointRight(2).longValueExact() }.getOrNull()
        if (amount == null || amount <= 0) return draft.copy(status = "اكتب مبلغ أكبر من صفر", over = false)
        val db = ZadDatabase.get(context)
        val liquid = db.dao().accountsFlow().first().filterNot { it.type == "CREDIT" }
        val selected = liquid.singleOrNull() ?: liquid.firstOrNull { it.id == settings.quickPresetAccountId }
        if (selected == null) return draft.copy(status = "اختار حساب من إعدادات أزرار الودجت", over = false)
        if (settings.privacyHidden || settings.appLockEnabled) return draft
        val entry = TransactionEntity(type = "EXPENSE", amountPiasters = amount, accountId = selected.id,
            category = categories[draft.category], amountExpression = draft.amount)
        return when (saveQuickExpense(db, entry, draft.over, onSaved = { id ->
            ZadNotifications.quickAddUndo(context, id, "اتسجّل ${formatMoney(entry.amountPiasters)}")
        })) {
            ExpenseSave.SAVED -> WidgetDraft(category = draft.category, status = "اتسجّل المصروف")
            ExpenseSave.OVERSPEND -> draft.copy(status = "فوق رصيدك، دوس أكد الحفظ لو متأكد", over = true)
            else -> draft.copy(status = "المصروف ما اتسجّلش", over = false)
        }
    }
}

internal fun nextWidgetAmount(amount: String, key: String): String = when {
    key == "delete" -> amount.dropLast(1)
    key == "." -> if ('.' in amount) amount else amount.ifBlank { "0" } + "."
    key.length != 1 || key[0] !in '0'..'9' -> amount
    '.' in amount && amount.substringAfter('.').length >= 2 -> amount
    '.' !in amount && amount.length >= 10 -> amount
    amount == "0" -> key
    else -> amount + key
}
