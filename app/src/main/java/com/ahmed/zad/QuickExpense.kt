package com.ahmed.zad

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime

internal enum class WidgetPreset(val label: String, val category: String, val note: String) {
    COFFEE("قهوة", "أكل", "قهوة"), TRANSIT("مواصلات", "مواصلات", ""), FOOD("أكل", "أكل", "");
}

internal fun parseQuickAmount(input: String): Long? {
    val normal = input.trim().map { char ->
        when (char) {
            in '٠'..'٩' -> '0' + (char - '٠')
            in '۰'..'۹' -> '0' + (char - '۰')
            ',', '،', '٫' -> '.'
            else -> char
        }
    }.joinToString("")
    if (!normal.matches(Regex("(?:[0-9]{1,12}(?:\\.[0-9]{0,2})?|\\.[0-9]{1,2})"))) return null
    return runCatching { java.math.BigDecimal(normal).movePointRight(2).longValueExact() }.getOrNull()?.takeIf { it > 0 }
}

internal enum class ExpenseSave { SAVED, OVERSPEND, INVALID_ACCOUNT, ALREADY_RECORDED, STALE_SUGGESTION }

internal suspend fun saveQuickExpense(
    db: ZadDatabase,
    entry: TransactionEntity,
    allowOverspend: Boolean,
    suggestion: ExpenseHabit? = null,
    automaticShortcut: Boolean = false,
    onSaved: (Long) -> Unit = {},
): ExpenseSave = db.withTransaction {
    val dao = db.dao()
    val accounts = dao.accountsFlow().first().filterNot { it.type == "CREDIT" }
    if (accounts.none { it.id == entry.accountId }) return@withTransaction ExpenseSave.INVALID_ACCOUNT
    if (suggestion != null) {
        val now = ZonedDateTime.now()
        if (suggestion.date != now.toLocalDate()) return@withTransaction ExpenseSave.STALE_SUGGESTION
        val recent = dao.recentCaptureRows(now.minusDays(4).toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli(),
            now.plusDays(1).toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli())
        if (recent.any { it.type == "EXPENSE" && it.createdAt >= now.toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli() && suggestion.matches(it) }) {
            return@withTransaction ExpenseSave.ALREADY_RECORDED
        }
        if (findExpenseHabit(recent, accounts.map { it.id }.toSet(), now) != suggestion) {
            return@withTransaction ExpenseSave.STALE_SUGGESTION
        }
    }
    val active = dao.transactionsFlow().first()
    if (automaticShortcut) {
        val tick = System.currentTimeMillis()
        if (active.any { it.type == "EXPENSE" && it.accountId == entry.accountId && it.amountPiasters == entry.amountPiasters &&
                it.category == entry.category && it.note == entry.note && it.createdAt in (tick - 1500L)..tick }) {
            return@withTransaction ExpenseSave.ALREADY_RECORDED
        }
    }
    val available = accounts.fold(0L) { total, account -> Math.addExact(total, accountBalance(account, active)) }
    if (!allowOverspend && shouldWarnOverspend("EXPENSE", entry.amountPiasters, available)) {
        return@withTransaction ExpenseSave.OVERSPEND
    }
    val savedId = dao.insertTransaction(entry.copy(createdAt = System.currentTimeMillis()))
    onSaved(savedId)
    ExpenseSave.SAVED
}

/** A small, private surface opened directly by notification actions and the widget. */
class QuickExpenseActivity : FragmentActivity() {
    private var accounts by mutableStateOf<List<AccountEntity>?>(null)
    private var recentAccount by mutableStateOf<Long?>(null)
    private var prefill by mutableStateOf<ExpenseHabit?>(null)
    private var loadingError by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private var overspend by mutableStateOf(false)
    private var pendingShortcut = false
    private var pendingHabit: ExpenseHabit? = null
    private var pendingEntry: TransactionEntity? = null
    private val preset get() = WidgetPreset.entries.firstOrNull { it.name == intent.getStringExtra("expense_preset") }
    private var authenticated by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = ZadPrefs(this)
        if (intent.action in setOf("com.ahmed.zad.OPEN_REMINDER", "com.ahmed.zad.SAVE_HABIT")) {
            getSystemService(android.app.NotificationManager::class.java).cancel(ExpenseReminders.ID)
        }
        if (prefs.appLockEnabled || prefs.privacyHidden) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (prefs.userName.isBlank()) {
            startActivity(android.content.Intent(this, MainActivity::class.java))
            finish()
            return
        }
        setContent {
            ZadAppTheme(prefs.themeId, prefs.darkOverride) {
                when {
                    !authenticated || busy && accounts == null -> Unit
                    loadingError -> AlertDialog(onDismissRequest = ::finish,
                        title = { Text("تعذر فتح التسجيل") }, confirmButton = { TextButton(onClick = ::finish) { Text("إغلاق") } })
                    overspend -> AlertDialog(onDismissRequest = { overspend = false; openForm() },
                        title = { Text("المصروف أكبر من رصيدك") }, text = { Text("تحب تسجّله برضه؟") },
                        confirmButton = { TextButton(onClick = { pendingEntry?.let { save(it, true, pendingHabit, pendingShortcut) } }) { Text("سجّل برضه") } },
                        dismissButton = { TextButton(onClick = { overspend = false; openForm() }) { Text("رجوع") } })
                    accounts != null -> QuickAmountDialog(
                        accounts.orEmpty(), recentAccount, prefill, preset, busy, error, ::finish,
                        editAccounts = {
                            startActivity(android.content.Intent(this, MainActivity::class.java).apply {
                                putExtra(ZadNotifications.EXTRA_OPEN_ADD_EXPENSE, true)
                                addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            })
                            finish()
                        },
                        onSave = { expression, accountId ->
                            val amount = parseQuickAmount(expression)
                            if (amount == null || amount <= 0) error = "اكتب مبلغ أكبر من صفر"
                            else save(TransactionEntity(type = "EXPENSE", amountPiasters = amount,
                                amountExpression = java.math.BigDecimal.valueOf(amount, 2).toPlainString(), accountId = accountId, category = prefill?.category ?: preset?.category ?: "أخرى",
                                note = prefill?.note ?: preset?.note.orEmpty()), false)
                        },
                    )
                }
            }
        }
        fun proceed() {
            authenticated = true
            val rawId = intent.getLongExtra("habit_id", 0L)
            val date = intent.getStringExtra("habit_date")
            val requested = rawId > 0L && date != null && savedInstanceState == null
            if (!requested) {
                val shortcut = preset
                val amount = shortcut?.let { prefs.presetAmount(it.name) } ?: 0L
                val account = prefs.quickPresetAccountId
                val shownAmount = intent.getLongExtra("shortcut_amount", 0L)
                val shownAccount = intent.getLongExtra("shortcut_account", 0L)
                if (shortcut != null && amount > 0 && account > 0 && amount == shownAmount && account == shownAccount &&
                    savedInstanceState == null && !prefs.privacyHidden) {
                    save(TransactionEntity(type = "EXPENSE", amountPiasters = amount, accountId = account,
                        amountExpression = java.math.BigDecimal.valueOf(amount, 2).toPlainString(),
                        category = shortcut.category, note = shortcut.note), false, automaticShortcut = true)
                } else openForm()
                return
            }
            lifecycleScope.launch {
                busy = true
                val habit = runCatching { withContext(Dispatchers.IO) { loadExpenseHabit(this@QuickExpenseActivity) } }.getOrNull()
                if (habit != null && habit.sourceId == rawId && habit.date.toString() == date) {
                    prefill = habit
                    save(habit.entry(), false, habit)
                } else {
                    busy = false
                    error = "الاقتراح اتغيّر. تقدر تسجّل المبلغ بنفسك."
                    openForm()
                }
            }
        }
        if (prefs.appLockEnabled) AppLock.authenticate(this, onSuccess = ::proceed, onFailed = ::finish)
        else proceed()
    }

    private fun openForm() {
        if (accounts != null) return
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val dao = ZadDatabase.get(this@QuickExpenseActivity).dao()
                    val liquid = dao.accountsFlow().first().filterNot { it.type == "CREDIT" }
                    liquid to dao.recentExpenseAccount(liquid.map { it.id })
                }
            }.onSuccess { (liquid, recent) -> accounts = liquid; recentAccount = recent }
                .onFailure { loadingError = true }
        }
    }

    private fun save(entry: TransactionEntity, allowOverspend: Boolean, suggestion: ExpenseHabit? = null, automaticShortcut: Boolean = false) {
        // A smart suggestion already has an approved account + amount in the action label.
        if (busy && accounts != null) return
        busy = true
        error = null
        pendingEntry = entry
        pendingHabit = suggestion
        pendingShortcut = automaticShortcut
        var savedId = 0L
        lifecycleScope.launch {
            val outcome = runCatching { withContext(Dispatchers.IO) {
                saveQuickExpense(ZadDatabase.get(this@QuickExpenseActivity), entry, allowOverspend, suggestion, automaticShortcut, onSaved = { savedId = it })
            } }.getOrNull()
            busy = false
            when (outcome) {
                ExpenseSave.SAVED -> {
                    Toast.makeText(this@QuickExpenseActivity, "اتسجّل المصروف", Toast.LENGTH_SHORT).show()
                    if (savedId > 0L) ZadNotifications.quickAddUndo(
                        this@QuickExpenseActivity, savedId,
                        pendingEntry?.let { "${formatMoney(it.amountPiasters)} · ${it.category}" } ?: "اضغط رجّع لو مش صح",
                    )
                    finish()
                }
                ExpenseSave.ALREADY_RECORDED -> { Toast.makeText(this@QuickExpenseActivity, "المصروف متسجل النهارده", Toast.LENGTH_SHORT).show(); finish() }
                ExpenseSave.OVERSPEND -> overspend = true
                else -> {
                    overspend = false
                    error = if (outcome == ExpenseSave.STALE_SUGGESTION) "الاقتراح اتغيّر. راجع المبلغ قبل الحفظ."
                        else "المصروف ما اتسجّلش. راجع الحساب وحاول تاني."
                    openForm()
                }
            }
        }
    }
}

@Composable
private fun QuickAmountDialog(
    accounts: List<AccountEntity>, recentAccount: Long?, prefill: ExpenseHabit?, preset: WidgetPreset?, busy: Boolean,
    error: String?, onClose: () -> Unit, editAccounts: () -> Unit, onSave: (String, Long) -> Unit,
) {
    var amount by rememberSaveable { mutableStateOf(prefill?.amountPiasters?.let { java.math.BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty()) }
    var accountId by rememberSaveable(accounts) { mutableStateOf(prefill?.accountId ?: accounts.singleOrNull()?.id ?: recentAccount) }
    val selected = accounts.firstOrNull { it.id == accountId }
    var menu by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(accounts.isNotEmpty()) {
        if (accounts.isNotEmpty()) { delay(120); focus.requestFocus(); keyboard?.show() }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() }, title = { Text(preset?.let { "تسجيل مصروف: ${it.label}" } ?: "تسجيل مصروف") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (accounts.isEmpty()) Text("ضيف حساب في زاد الأول علشان تسجّل مصروف.") else {
                    OutlinedTextField(amount, { amount = it.take(24) }, label = { Text("المبلغ بالجنيه") },
                        enabled = !busy, singleLine = true, visualTransformation = arabicNumberField,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus))
                    if (accounts.size > 1) {
                        TextButton(onClick = { menu = true }, enabled = !busy) { Text(selected?.let { "الحساب: ${it.name}" } ?: "اختار حساب") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            accounts.forEach { a -> DropdownMenuItem(text = { Text(a.name) }, onClick = { accountId = a.id; menu = false }) }
                        }
                    } else Text("الحساب: ${accounts.single().name}")
                }
                if (error != null) Text(error)
            }
        },
        confirmButton = {
            if (accounts.isEmpty()) TextButton(onClick = editAccounts) { Text("افتح زاد") }
            else TextButton(enabled = selected != null && amount.isNotBlank() && !busy,
                onClick = { selected?.let { onSave(amount, it.id) } }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text("إلغاء") } },
    )
}
