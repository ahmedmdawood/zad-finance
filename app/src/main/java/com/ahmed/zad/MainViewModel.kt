package com.ahmed.zad

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

enum class ZadTab { HOME, ACCOUNTS, DEBTS, OBLIGATIONS, PLANS, SETTINGS }

sealed class Overlay {
    object None : Overlay()
    data class AddTransaction(val type: String, val editId: Long? = null) : Overlay() // INCOME | EXPENSE | TRANSFER
    data class CardPurchase(val accountId: Long) : Overlay()
    data class CardPayment(val accountId: Long) : Overlay()
    data class AddAccount(val editId: Long? = null) : Overlay()
    object AddDebt : Overlay()
    data class EditDebt(val debtId: Long) : Overlay()
    data class DebtDetail(val debtId: Long) : Overlay()
    data class PayDebt(val debtId: Long, val paymentId: Long? = null) : Overlay()
    object AddObligation : Overlay()
    data class EditObligation(val obligationId: Long) : Overlay()
    data class ObligationDetail(val obligationId: Long) : Overlay()
    data class PayOccurrence(val occurrenceId: Long, val edit: Boolean = false) : Overlay()
    object AddPlan : Overlay()
    data class EditPlan(val planId: Long) : Overlay()
    data class PlanDetail(val planId: Long) : Overlay()
    object About : Overlay()
    object Charts : Overlay()
    object Calendar : Overlay()
    object Trash : Overlay()
    object FullLog : Overlay()
    object Notes : Overlay()
    data class MonthClose(val id: Long) : Overlay()
    object MonthCloses : Overlay()
    object Secrets : Overlay()
    object Gifts : Overlay()
    object RawData : Overlay()
    object WhatsNew : Overlay()
}

data class ZadNote(val id: Long, val text: String, val pinned: Boolean, val createdAt: Long)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = ZadPrefs(app)
    private val db = ZadDatabase.get(app)
    private val dao = db.dao()

    /** False until the first database read finished, so the UI never shows zeros that are only the empty initial value. */
    val dataReady: StateFlow<Boolean> =
        combine(
            dao.accountsFlow(), dao.transactionsFlow(), dao.debtsFlow(),
            dao.obligationsFlow(), dao.budgetsFlow(),
        ) { _, _, _, _, _ -> kotlinx.coroutines.delay(80); true }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val accounts: StateFlow<List<AccountEntity>> =
        dao.accountsFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val transactions: StateFlow<List<TransactionEntity>> =
        dao.transactionsFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val debts: StateFlow<List<DebtEntity>> =
        dao.debtsFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val debtPayments: StateFlow<List<DebtPaymentEntity>> =
        dao.debtPaymentsFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val salaryConfirmations: StateFlow<List<SalaryConfirmationEntity>> =
        dao.salaryConfirmationsFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val obligations: StateFlow<List<ObligationEntity>> =
        dao.obligationsFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val occurrences: StateFlow<List<OccurrenceEntity>> =
        dao.occurrencesFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val plans: StateFlow<List<PlanEntity>> =
        dao.plansFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val allocations: StateFlow<List<AllocationEntity>> =
        dao.allocationsFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val budgets: StateFlow<List<BudgetEntity>> =
        dao.budgetsFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val customCategories: StateFlow<List<CategoryEntity>> =
        dao.categoriesFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    val filteredTransactions: StateFlow<List<TransactionEntity>> =
        combine(transactions, _searchQuery) { list, query ->
            if (query.isBlank()) list
            else {
                val amountMatches = moneySearchMatcher(query)
                list.filter { t -> t.note.contains(query, ignoreCase = true) ||
                    t.category.contains(query, ignoreCase = true) || amountMatches(t.amountPiasters) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Expenses recorded since the start of today. */
    val todaySpendPiasters: StateFlow<Long> =
        transactions.map { list ->
            val start = todayStartMillis()
            list.filter { it.type == "EXPENSE" && it.createdAt >= start }.sumOf { it.amountPiasters }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    /** Expenses recorded since the start of the current month. */
    val monthSpendPiasters: StateFlow<Long> =
        transactions.map { list ->
            val start = monthStartForCycle()
            list.filter { it.type == "EXPENSE" && it.createdAt >= start }.sumOf { it.amountPiasters }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    /** Sum of all set budgets minus this month's spend; null when no budgets are set. */
    val remainingMonthBudgetPiasters: StateFlow<Long?> =
        combine(budgets, monthSpendPiasters) { budgetsList, spent ->
            val total = budgetsList.sumOf { it.limitPiasters }
            if (total <= 0) null else total - spent
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Remaining month budget spread over the days left; null when no budget is set. */
    val dailyBudget: StateFlow<Long?> =
        combine(remainingMonthBudgetPiasters, transactions) { remaining, _ ->
            dailyBudgetPiasters(remaining, daysLeftInMonth(java.time.ZonedDateTime.now()))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // ---------- Secrets ----------

    private val _secretsUnlocked = MutableStateFlow(prefs.secretsUnlocked)
    val secretsUnlocked: StateFlow<Boolean> = _secretsUnlocked

    private val _foundSecrets = MutableStateFlow(decodeFoundSecrets(prefs.foundSecretsCsv))
    val foundSecrets: StateFlow<Set<Int>> = _foundSecrets

    private val _hintsLeft = MutableStateFlow(SECRET_HINTS_TOTAL - prefs.secretHintsUsed)
    val hintsLeft: StateFlow<Int> = _hintsLeft

    /** Typing the gate phrase unlocks the whole system; nothing secret answers before that. */
    fun checkSecretGate(query: String): Boolean {
        if (!isSecretGatePhrase(query)) return false
        if (!_secretsUnlocked.value) {
            prefs.secretsUnlocked = true
            _secretsUnlocked.value = true
        }
        return true
    }

    /** Records a found secret; returns true only the first time. */
    fun markSecretFound(id: Int): Boolean {
        if (!_secretsUnlocked.value) return false
        val current = _foundSecrets.value
        if (id in current || id !in 1..SECRET_TOTAL) return false
        val updated = current + id
        _foundSecrets.value = updated
        prefs.foundSecretsCsv = encodeFoundSecrets(updated)
        return true
    }

    /** One hint per tap from the lifetime ten, never repeating a secret already found. */
    fun takeSecretHint(): String? {
        if (!_secretsUnlocked.value) return null
        if (_hintsLeft.value <= 0) return null
        val secret = nextSecretHint(_foundSecrets.value) ?: return null
        prefs.secretHintsUsed = prefs.secretHintsUsed + 1
        _hintsLeft.value = (SECRET_HINTS_TOTAL - prefs.secretHintsUsed).coerceAtLeast(0)
        return secret.hint
    }

    /** The developer's special identity can be switched off again from settings. */
    fun clearSpecialIdentity() {
        prefs.isSpecialIdentity = false
        _isSpecial.value = false
    }

    /** The home card's expenses window; the user's own pick is remembered across launches. */
    private val _expenseRange = MutableStateFlow(storedExpenseRange())
    internal val expenseRange: StateFlow<ExpenseRange> = _expenseRange

    fun setExpenseRange(start: Long, end: Long) {
        val normalized = normalizeRange(start, end)
        prefs.expenseRangeStart = normalized.start
        prefs.expenseRangeEnd = normalized.end
        _expenseRange.value = normalized
    }

    private fun storedExpenseRange(): ExpenseRange {
        val start = prefs.expenseRangeStart
        val end = prefs.expenseRangeEnd
        return if (start <= 0L || end <= 0L) lastDaysRange(30) else normalizeRange(start, end)
    }

    val expenseRangeTotal: StateFlow<Long> =
        combine(transactions, expenseRange) { rows, range -> rangeExpenseTotal(rows, range) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    /** Months closed by hand, newest first. Each keeps its comparison forever. */
    val monthCloses: StateFlow<List<MonthCloseEntity>> =
        dao.monthClosesFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Subtle projection: month spend scaled to the whole month; shown after the 5th. */
    val projectedMonthSpendPiasters: StateFlow<Long?> =
        monthSpendPiasters.map { spent ->
            val day = dayOfMonth()
            if (spent <= 0 || day < 5) null
            else projectedSpend(spent, daysInCurrentMonth(), day)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Days this week with expenses at or under the implied daily budget; null when no budgets. */
    val underBudgetDaysThisWeek: StateFlow<Pair<Int, Int>?> =
        combine(budgets, transactions) { budgetsList, tx ->
            val total = budgetsList.sumOf { it.limitPiasters }
            if (total <= 0) return@combine null
            val dailyBudget = total / daysInCurrentMonth()
            if (dailyBudget <= 0) return@combine null
            val cal = java.util.Calendar.getInstance()
            cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
            cal.set(java.util.Calendar.MINUTE, 0)
            cal.set(java.util.Calendar.SECOND, 0)
            cal.set(java.util.Calendar.MILLISECOND, 0)
            val todayDow = cal.get(java.util.Calendar.DAY_OF_WEEK)
            val daysBack = (todayDow - cal.firstDayOfWeek + 7) % 7
            var under = 0
            var elapsed = 0
            for (i in 0..daysBack) {
                cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
                cal.add(java.util.Calendar.DAY_OF_MONTH, 0) // reset after reuse
                val c2 = java.util.Calendar.getInstance()
                c2.set(java.util.Calendar.HOUR_OF_DAY, 0)
                c2.set(java.util.Calendar.MINUTE, 0)
                c2.set(java.util.Calendar.SECOND, 0)
                c2.set(java.util.Calendar.MILLISECOND, 0)
                c2.add(java.util.Calendar.DAY_OF_MONTH, -i)
                val dayStart = c2.timeInMillis
                c2.add(java.util.Calendar.DAY_OF_MONTH, 1)
                val dayEnd = c2.timeInMillis
                val spend = tx.filter { it.type == "EXPENSE" && it.createdAt in dayStart until dayEnd }
                    .sumOf { it.amountPiasters }
                if (spend <= dailyBudget) under++
                elapsed++
            }
            under to elapsed
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Top expense categories this month, for charts. */
    val topCategoriesThisMonth: StateFlow<List<Pair<String, Long>>> =
        transactions.map { list ->
            val start = monthStartForCycle()
            list.filter { it.type == "EXPENSE" && it.createdAt >= start }
                .groupBy { it.category }
                .mapValues { (_, ts) -> ts.sumOf { it.amountPiasters } }
                .entries.sortedByDescending { it.value }
                .map { it.key to it.value }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Expense totals per month for the last 6 months, oldest first. */
    val monthlyExpenseSeries: StateFlow<List<Pair<String, Long>>> =
        transactions.map { list ->
            (5 downTo 0).map { offset ->
                val (start, end) = monthBounds(-offset)
                val label = java.time.YearMonth.now().minusMonths(offset.toLong()).month.let { m ->
                    when (m) {
                        java.time.Month.JANUARY -> "يناير"; java.time.Month.FEBRUARY -> "فبراير"
                        java.time.Month.MARCH -> "مارس"; java.time.Month.APRIL -> "أبريل"
                        java.time.Month.MAY -> "مايو"; java.time.Month.JUNE -> "يونيو"
                        java.time.Month.JULY -> "يوليو"; java.time.Month.AUGUST -> "أغسطس"
                        java.time.Month.SEPTEMBER -> "سبتمبر"; java.time.Month.OCTOBER -> "أكتوبر"
                        java.time.Month.NOVEMBER -> "نوفمبر"; else -> "ديسمبر"
                    }
                }
                val total = list.filter { it.type == "EXPENSE" && it.createdAt >= start && it.createdAt < end }
                    .sumOf { it.amountPiasters }
                label to total
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val trash: StateFlow<List<TransactionEntity>> =
        dao.trashFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private fun manage(onResult: (String?) -> Unit, work: suspend () -> Unit) {
        viewModelScope.launch {
            try { work(); onResult(null) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: IllegalArgumentException) { onResult(e.message ?: "راجع الحقول وحاول تاني") }
            catch (e: EvalException) { onResult(e.message ?: "راجع المبلغ وحاول تاني") }
            catch (_: Exception) { onResult("التغيير ما تمش. جرّب تاني.") }
        }
    }

    fun editCustomCategory(oldName: String, name: String, icon: String, result: (String?) -> Unit) =
        manage(result) { editCategoryAndUsage(db, oldName, name, icon) }

    /** Preset categories plus the user's own. */
    fun allCategories(): List<String> =
        (EXPENSE_CATEGORIES + customCategories.value.map { it.name }).distinct()

    fun addCategory(name: String, icon: String, colorHex: String) {
        viewModelScope.launch {
            if (name.isNotBlank() && name !in allCategories()) {
                dao.insertCategory(CategoryEntity(name = name.trim(), icon = icon, colorHex = colorHex))
            }
        }
    }

    fun removeCategory(name: String, result: (String?) -> Unit = {}) = manage(result) { dao.deleteCategory(name) }

    fun restoreTransaction(id: Long) {
        viewModelScope.launch { dao.restoreTransaction(id) }
    }

    fun purgeOldTrash() {
        viewModelScope.launch {
            val cutoff = System.currentTimeMillis() - 30L * 86_400_000L
            val receipts = dao.purgeableReceipts(cutoff)
            dao.purgeOldTrash(cutoff)
            withContext(Dispatchers.IO) {
                receipts.forEach { path -> try { java.io.File(path).delete() } catch (e: Exception) { } }
            }
        }
    }

    /** Removes receipt files no transaction (including trash) points to. Skips files newer than a day. */
    private fun sweepOrphanReceipts() {
        viewModelScope.launch {
            try {
                val referenced = dao.allReceiptPaths().toSet()
                withContext(Dispatchers.IO) {
                    val dir = java.io.File(getApplication<Application>().filesDir, "receipts")
                    val cutoff = System.currentTimeMillis() - 86_400_000L
                    dir.listFiles()?.forEach { f ->
                        if (f.isFile && f.absolutePath !in referenced && f.lastModified() < cutoff) {
                            try { f.delete() } catch (e: Exception) { }
                        }
                    }
                }
            } catch (e: Exception) {
            }
        }
    }

    init {
        sweepOrphanReceipts()
    }

    private val _userName = MutableStateFlow(prefs.userName)
    val userName: StateFlow<String> = _userName

    private val _isSpecial = MutableStateFlow(prefs.isSpecialIdentity)
    val isSpecial: StateFlow<Boolean> = _isSpecial

    private val _userPhotoSet = MutableStateFlow(prefs.userPhotoSet)
    val userPhotoSet: StateFlow<Boolean> = _userPhotoSet
    private val _userPhotoRevision = MutableStateFlow(0L)
    val userPhotoRevision: StateFlow<Long> = _userPhotoRevision

    fun saveUserPhoto(stream: java.io.InputStream?) {
        if (stream == null) return
        // Decode and shrink off the main thread: full-size camera photos are big
        // enough to freeze or crash the app when decoded at full resolution.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val bytes = stream.use { it.readBytes() }
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 512 && bounds.outHeight / (sample * 2) >= 512) sample *= 2
                val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return@launch
                getApplication<Application>().filesDir.resolve("user_photo.jpg").outputStream().use { out ->
                    bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
                }
                prefs.userPhotoSet = true
                _userPhotoSet.value = true
                _userPhotoRevision.value += 1L
            } catch (e: Exception) { }
        }
    }

    fun clearUserPhoto() {
        getApplication<Application>().filesDir.resolve("user_photo.jpg").delete()
        prefs.userPhotoSet = false
        _userPhotoSet.value = false
    }

    private val _notes = MutableStateFlow(loadNotes())
    val notes: StateFlow<List<ZadNote>> = _notes

    private fun notesFile() = getApplication<Application>().filesDir.resolve("notes.json")

    private fun loadNotes(): List<ZadNote> {
        return try {
            val file = notesFile()
            if (!file.exists()) return emptyList()
            val arr = org.json.JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ZadNote(o.getLong("id"), o.getString("text"), o.optBoolean("pinned"), o.optLong("createdAt"))
            }
        } catch (e: Exception) { emptyList() }
    }

    private fun persistNotes(list: List<ZadNote>) {
        try {
            val arr = org.json.JSONArray()
            list.forEach { n ->
                arr.put(
                    org.json.JSONObject()
                        .put("id", n.id)
                        .put("text", n.text)
                        .put("pinned", n.pinned)
                        .put("createdAt", n.createdAt)
                )
            }
            notesFile().writeText(arr.toString())
        } catch (e: Exception) { }
    }

    /** Secret 12 counts five «قهوة» searches inside one day. */
    fun noteCoffeeSearch() {
        val today = java.time.LocalDate.now().toString()
        if (prefs.coffeeSearchDay != today) {
            prefs.coffeeSearchDay = today
            prefs.coffeeSearchCount = 0
        }
        prefs.coffeeSearchCount = prefs.coffeeSearchCount + 1
        if (prefs.coffeeSearchCount >= 5) markSecretFound(12)
    }

    /** Secret 8 counts three pull-downs at the top of the home list on the same day. */
    fun noteHomePullDown(secretId: Int = 8) {
        val today = java.time.LocalDate.now().toString()
        if (prefs.pullDownDay != today) {
            prefs.pullDownDay = today
            prefs.pullDownCount = 0
        }
        prefs.pullDownCount = prefs.pullDownCount + 1
        if (prefs.pullDownCount >= 3) markSecretFound(secretId)
    }

    /** Secret 21 counts five fast swipes inside the reports screen. */
    fun noteReportsSwipe(secretId: Int = 21) {
        prefs.reportsSwipeCount = prefs.reportsSwipeCount + 1
        if (prefs.reportsSwipeCount >= 5) markSecretFound(secretId)
    }

    fun addNote(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        // secret 49: a note that is nothing but three dots
        if (t.replace(" ", "") == "...") markSecretFound(49)
        val now = System.currentTimeMillis()
        val list = _notes.value + ZadNote(now, t, false, now)
        _notes.value = list
        persistNotes(list)
    }

    fun updateNote(id: Long, text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val list = _notes.value.map { if (it.id == id) it.copy(text = t) else it }
        _notes.value = list
        persistNotes(list)
    }

    fun deleteNote(id: Long) {
        val list = _notes.value.filterNot { it.id == id }
        _notes.value = list
        persistNotes(list)
    }

    fun toggleNotePin(id: Long) {
        val list = _notes.value.map { if (it.id == id) it.copy(pinned = !it.pinned) else it }
        _notes.value = list
        persistNotes(list)
    }

    private val _themeId = MutableStateFlow(prefs.themeId)
    val themeId: StateFlow<String> = _themeId

    private val _darkOverride = MutableStateFlow(prefs.darkOverride)
    val darkOverride: StateFlow<Int> = _darkOverride

    fun setDarkOverride(value: Int) {
        prefs.darkOverride = value
        _darkOverride.value = value
        BalanceWidgetProvider.refresh(getApplication())
    }

    private val _privacyHidden = MutableStateFlow(prefs.privacyHidden)
    val privacyHidden: StateFlow<Boolean> = _privacyHidden

    private val _hasPassword = MutableStateFlow(prefs.hasPassword)
    val hasPassword: StateFlow<Boolean> = _hasPassword

    private val _expectedSalary = MutableStateFlow(prefs.expectedSalaryExpression)
    val expectedSalary: StateFlow<String> = _expectedSalary

    private val _customAccountTypes = MutableStateFlow(prefs.customAccountTypes)
    val customAccountTypes: StateFlow<List<String>> = _customAccountTypes

    fun addCustomAccountType(name: String) {
        val clean = name.trim()
        if (clean.isEmpty() || _customAccountTypes.value.contains(clean)) return
        val next = _customAccountTypes.value + clean
        prefs.customAccountTypes = next
        _customAccountTypes.value = next
    }

    fun renameCustomAccountType(old: String, input: String, result: (String?) -> Unit) = manage(result) {
        val name = input.trim()
        val types = _customAccountTypes.value
        require(name.isNotBlank() && (name == old || name !in types)) { "النوع موجود أو الاسم فاضي" }
        if (name != old) {
            dao.renameAccountType("CUSTOM:$old", "CUSTOM:$name")
            val next = types.map { if (it == old) name else it }
            prefs.customAccountTypes = next
            _customAccountTypes.value = next
        }
    }

    fun deleteCustomAccountType(name: String, result: (String?) -> Unit) = manage(result) {
        require(!dao.accountTypeInUse("CUSTOM:$name")) { "النوع مستخدَم. غيّر نوع الحسابات المرتبطة الأول." }
        val next = _customAccountTypes.value.filterNot { it == name }
        prefs.customAccountTypes = next
        _customAccountTypes.value = next
    }

    private val _voiceEnabled = MutableStateFlow(prefs.voiceEntryEnabled)
    val voiceEnabled: StateFlow<Boolean> = _voiceEnabled

    fun setVoiceEnabled(enabled: Boolean) {
        prefs.voiceEntryEnabled = enabled
        _voiceEnabled.value = enabled
    }

    private val _appLockEnabled = MutableStateFlow(prefs.appLockEnabled)
    val appLockEnabled: StateFlow<Boolean> = _appLockEnabled

    private val _appUnlocked = MutableStateFlow(!prefs.appLockEnabled)
    val appUnlocked: StateFlow<Boolean> = _appUnlocked

    fun setAppLockEnabled(enabled: Boolean) {
        prefs.appLockEnabled = enabled
        _appLockEnabled.value = enabled
        ExpenseReminders.sync(getApplication(), replaceAlarm = true)
        BalanceWidgetProvider.refresh(getApplication())
        if (enabled) _appUnlocked.value = true // enabling from inside counts as unlocked
    }

    /** Called when the app goes to the background so it asks again on return. */
    fun lockApp() {
        if (prefs.appLockEnabled) _appUnlocked.value = false
    }

    fun markAppUnlocked() {
        _appUnlocked.value = true
    }

    private val _quickAddEnabled = MutableStateFlow(prefs.quickAddEnabled)
    val quickAddEnabled: StateFlow<Boolean> = _quickAddEnabled

    fun setQuickAddEnabled(enabled: Boolean) {
        prefs.quickAddEnabled = enabled
        _quickAddEnabled.value = enabled
        ZadNotifications.showQuickAdd(getApplication(), enabled)
    }

    private val _weeklyDigestEnabled = MutableStateFlow(prefs.weeklyDigestEnabled)
    val weeklyDigestEnabled: StateFlow<Boolean> = _weeklyDigestEnabled

    fun setWeeklyDigestEnabled(enabled: Boolean) {
        prefs.weeklyDigestEnabled = enabled
        _weeklyDigestEnabled.value = enabled
        if (enabled) ZadNotifications.scheduleWeeklyDigest(getApplication())
        else ZadNotifications.cancelWeeklyDigest(getApplication())
    }

    private val _dailyReminderEnabled = MutableStateFlow(prefs.dailyReminderEnabled)
    val dailyReminderEnabled: StateFlow<Boolean> = _dailyReminderEnabled

    private val _reminderIntervalHours = MutableStateFlow(prefs.reminderIntervalHours)
    val reminderIntervalHours: StateFlow<Int> = _reminderIntervalHours

    fun setExpenseReminder(enabled: Boolean, intervalHours: Int) {
        if (intervalHours !in ReminderTiming.hours) return
        prefs.reminderIntervalHours = intervalHours
        prefs.dailyReminderEnabled = enabled
        _dailyReminderEnabled.value = enabled
        _reminderIntervalHours.value = intervalHours
        ExpenseReminders.sync(getApplication(), replaceAlarm = true)
    }

    private val _smsParsingEnabled = MutableStateFlow(prefs.smsParsingEnabled)
    val smsParsingEnabled: StateFlow<Boolean> = _smsParsingEnabled

    fun setSmsParsing(enabled: Boolean, accountId: Long) {
        prefs.smsParsingEnabled = enabled
        prefs.smsDefaultAccountId = accountId
        _smsParsingEnabled.value = enabled
    }

    fun smsDefaultAccountId(): Long = prefs.smsDefaultAccountId

    private val _projectionDismissed = MutableStateFlow(prefs.projectionDismissed)
    val projectionDismissed: StateFlow<Boolean> = _projectionDismissed

    fun dismissProjection() {
        prefs.projectionDismissed = true
        _projectionDismissed.value = true
    }

    private val _unlocked = MutableStateFlow(false)

    /** Session unlock for the password-protected hidden rows in the full log. */
    private val _logUnlocked = MutableStateFlow(false)
    val logUnlocked: StateFlow<Boolean> = _logUnlocked

    private val _tab = MutableStateFlow(ZadTab.HOME)
    val tab: StateFlow<ZadTab> = _tab

    private val _overlay = MutableStateFlow<Overlay>(Overlay.None)
    val overlay: StateFlow<Overlay> = _overlay

    private val _needsPasswordPrompt = MutableStateFlow(false)
    val needsPasswordPrompt: StateFlow<Boolean> = _needsPasswordPrompt

    private val releaseVersionInfo by lazy {
        val app = getApplication<Application>()
        val pkg = app.packageManager.getPackageInfo(app.packageName, 0)
        androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(pkg) to (pkg.firstInstallTime < pkg.lastUpdateTime)
    }

    private val _whatsNew = MutableStateFlow<List<ZadReleaseNotes>?>(null)
    val whatsNew: StateFlow<List<ZadReleaseNotes>?> = _whatsNew

    fun maybeShowWhatsNew() {
        if (_whatsNew.value != null) return
        val (code, packageWasUpdated) = releaseVersionInfo
        val seen = prefs.seenReleaseVersionCode
        val pending = newReleaseNotes(code, seen, packageWasUpdated)
        if (pending.isNotEmpty()) _whatsNew.value = pending
        else if (code > seen) prefs.seenReleaseVersionCode = code
    }

    fun showWhatsNew() { _whatsNew.value = zadReleaseNotes.filter { it.code <= releaseVersionInfo.first } }

    fun acknowledgeWhatsNew() {
        val code = releaseVersionInfo.first
        if (code > prefs.seenReleaseVersionCode) prefs.seenReleaseVersionCode = code
        _whatsNew.value = null
    }

    fun onboardingDone(): Boolean = prefs.userName.isNotEmpty()

    fun setTab(tab: ZadTab) {
        _tab.value = tab
    }

    fun openOverlay(overlay: Overlay) {
        if (_overlay.value == Overlay.FullLog && overlay != Overlay.FullLog) _logUnlocked.value = false
        _overlay.value = overlay
    }

    fun closeOverlay() {
        if (_overlay.value == Overlay.FullLog) _logUnlocked.value = false
        _overlay.value = Overlay.None
    }

    /** The special code ".....", only honored here on the welcome screen. */
    fun completeOnboarding(name: String, theme: String) {
        val special = name == "....."
        prefs.isSpecialIdentity = special
        _isSpecial.value = special
        prefs.userName = if (special) "أحمد داود" else name
        _userName.value = prefs.userName
        setTheme(theme)
    }

    /** Renaming from settings never grants the special identity. */
    fun changeName(name: String) {
        if (name.isBlank()) return
        if (name == ".....") return // the code only works on the welcome screen
        prefs.userName = name
        _userName.value = name
    }

    fun setTheme(theme: String) {
        prefs.themeId = theme
        _themeId.value = theme
        _darkOverride.value = -1
        prefs.darkOverride = -1
        BalanceWidgetProvider.refresh(getApplication())
    }

    fun setExpectedSalary(expression: String) {
        prefs.expectedSalaryExpression = expression
        _expectedSalary.value = expression
    }

    // ---------- privacy ----------

    fun onEyeTapped() {
        if (_privacyHidden.value) {
            if (prefs.hasPassword && !_unlocked.value) {
                _needsPasswordPrompt.value = true
            } else {
                setHidden(false)
            }
        } else {
            setHidden(true)
        }
    }

    private fun setHidden(hidden: Boolean) {
        prefs.privacyHidden = hidden
        _privacyHidden.value = hidden
        ExpenseReminders.sync(getApplication(), replaceAlarm = true)
        BalanceWidgetProvider.refresh(getApplication())
        if (hidden) _unlocked.value = false
    }

    sealed class UnlockResult {
        object Success : UnlockResult()
        data class Wrong(val attemptsLeft: Int) : UnlockResult()
        data class Locked(val secondsLeft: Long) : UnlockResult()
    }

    /** Shared password check with lockout; changes no UI state by itself. */
    private fun checkPassword(password: String): UnlockResult {
        val now = System.currentTimeMillis()
        val lockout = prefs.lockoutUntil
        if (now < lockout) return UnlockResult.Locked((lockout - now) / 1000 + 1)

        val salt = prefs.passwordSalt ?: return UnlockResult.Wrong(0)
        val verifier = prefs.passwordVerifier ?: return UnlockResult.Wrong(0)
        val ok = PrivacySecurity.verify(password, PrivacySecurity.decode(salt), PrivacySecurity.decode(verifier))
        return if (ok) {
            prefs.failedAttempts = 0
            prefs.lockoutUntil = 0
            UnlockResult.Success
        } else {
            val fails = prefs.failedAttempts + 1
            prefs.failedAttempts = fails
            if (fails >= 5) {
                val delaySeconds = when (fails - 4) {
                    1 -> 15L
                    2 -> 30L
                    else -> 60L
                }
                prefs.lockoutUntil = now + delaySeconds * 1000
                UnlockResult.Locked(delaySeconds)
            } else {
                UnlockResult.Wrong(5 - fails)
            }
        }
    }

    fun tryUnlock(password: String): UnlockResult {
        val result = checkPassword(password)
        if (result is UnlockResult.Success) {
            _unlocked.value = true
            _needsPasswordPrompt.value = false
            setHidden(false)
        }
        return result
    }

    /** Unlock only the hidden rows of the full log for this session. */
    fun tryUnlockLog(password: String): UnlockResult {
        val result = checkPassword(password)
        if (result is UnlockResult.Success) _logUnlocked.value = true
        return result
    }

    fun dismissPasswordPrompt() {
        _needsPasswordPrompt.value = false
    }

    fun setPassword(password: String) {
        if (password.length < 4) return
        val salt = PrivacySecurity.newSalt()
        prefs.passwordSalt = PrivacySecurity.encode(salt)
        prefs.passwordVerifier = PrivacySecurity.encode(PrivacySecurity.hash(password, salt))
        prefs.failedAttempts = 0
        prefs.lockoutUntil = 0
        _hasPassword.value = true
    }

    fun clearPassword() {
        if (transactions.value.any { it.hidden }) return
        prefs.clearPassword()
        _hasPassword.value = false
    }

    // ---------- finance actions ----------

    fun addAccount(name: String, type: String, openingExpression: String, creditLimitExpression: String?) {
        viewModelScope.launch {
            val (piasters, _) = evaluateToPiasters(openingExpression)
            var limit: Long? = null
            if (type == "CREDIT" && !creditLimitExpression.isNullOrBlank()) {
                val (limitPiasters, _) = evaluateToPiasters(creditLimitExpression)
                require(limitPiasters >= 0) { "limit" }
                limit = limitPiasters
            }
            dao.insertAccount(
                AccountEntity(
                    name = name,
                    type = type,
                    openingPiasters = if (type == "CREDIT") 0L else piasters,
                    openingExpression = if (type == "CREDIT") null else openingExpression,
                    creditLimitPiasters = limit,
                    creditLimitExpression = if (type == "CREDIT") creditLimitExpression else null,
                )
            )
            closeOverlay()
        }
    }

    fun addTransaction(
        type: String,
        expression: String,
        accountId: Long,
        toAccountId: Long?,
        note: String,
        planId: Long? = null,
        category: String = "أخرى",
        receiptPath: String? = null,
    ) {
        viewModelScope.launch {
            val (piasters, _) = evaluateToPiasters(expression)
            val newId = db.withTransaction {
                val linkedPlan = planId?.takeIf { type == "EXPENSE" && dao.planById(it) != null }
                dao.insertTransaction(
                    TransactionEntity(
                        type = type,
                        amountPiasters = piasters,
                        amountExpression = expression,
                        accountId = accountId,
                        toAccountId = toAccountId,
                        planId = linkedPlan,
                        category = if (type == "EXPENSE") category else "أخرى",
                        receiptPath = if (type == "EXPENSE") receiptPath else null,
                        note = note,
                    )
                )
            }
            offerUndo("اتسجّلت الحركة") { dao.deleteTransaction(newId) }
            // secrets 24 and 30 are save-time actions: they count here, after the row exists
            if (piasters == 1L) markSecretFound(24)
            runCatching {
                val dayStart = java.time.ZonedDateTime.now().toLocalDate()
                    .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                val today = dao.transactionsFlow().first().count { it.createdAt >= dayStart }
                if (today >= 10) markSecretFound(30)
            }
            checkBudgetAlert()
            closeOverlay()
        }
    }

    fun setBudget(category: String, expression: String) {
        viewModelScope.launch {
            val (piasters, _) = evaluateToPiasters(expression)
            dao.insertBudget(BudgetEntity(category = category, limitPiasters = piasters, expression = expression))
        }
    }

    fun clearBudget(category: String) {
        viewModelScope.launch { dao.deleteBudget(category) }
    }

    /** This calendar month's spend in one category. */
    fun categorySpentThisMonth(category: String): Long {
        val monthStart = monthStartForCycle()
        var total = 0L
        for (t in transactions.value) {
            if (t.type == "EXPENSE" && t.category == category && t.createdAt >= monthStart) {
                total = Math.addExact(total, t.amountPiasters)
            }
        }
        return total
    }

    /** Categories whose monthly spend reached or passed the budget. */
    fun overBudgetCategories(): List<Pair<String, Long>> =
        budgets.value.mapNotNull { budget ->
            val spent = categorySpentThisMonth(budget.category)
            if (spent >= budget.limitPiasters && budget.limitPiasters > 0) budget.category to spent else null
        }

    /**
     * Soft delete: the transaction moves to the 30-day trash and can be restored.
     * Linked state (salary confirmations, paid occurrences) reverts immediately.
     */
    fun deleteTransaction(id: Long) {
        viewModelScope.launch {
            val occurrenceBefore = dao.occurrenceByTransaction(id)
            db.withTransaction {
                removeCashMovementKeepingDebtWhenPrincipal(dao, id)
                dao.deleteSalaryConfirmationByTransaction(id)
                val occurrence = dao.occurrenceByTransaction(id)
                if (occurrence != null) {
                    dao.updateOccurrence(
                        occurrence.copy(status = "PENDING", paidTransactionId = null, paidAmountPiasters = null)
                    )
                }
                dao.softDeleteTransaction(id, System.currentTimeMillis())
            }
            offerUndo("اتحذفت الحركة") {
                dao.restoreTransaction(id)
                occurrenceBefore?.let { dao.updateOccurrence(it) }
            }
        }
    }

    /** Update every editable field of one transaction from the edit form. */
    fun updateTransaction(
        id: Long,
        type: String,
        expression: String,
        accountId: Long,
        toAccountId: Long?,
        note: String,
        planId: Long? = null,
        category: String = "أخرى",
        receiptPath: String? = null,
        keepReceipt: Boolean = false,
        createdAt: Long? = null,
        onResult: (String?) -> Unit = {},
    ) = manage(onResult) {
        val (piasters, _) = evaluateToPiasters(expression)
        val before = dao.transactionById(id) ?: throw IllegalArgumentException("الحركة مش موجودة")
        val receipts = db.withTransaction {
            val existing = dao.transactionById(id) ?: return@withTransaction null
            val linkedPlan = planId?.takeIf { type == "EXPENSE" && dao.planById(it) != null }
            // Keep the current receipt when the user did not touch it.
            val newReceipt = if (type == "EXPENSE") (if (keepReceipt) existing.receiptPath else receiptPath) else null
            val changed = existing.copy(
                    type = type,
                    amountPiasters = piasters,
                    amountExpression = expression,
                    accountId = accountId,
                    toAccountId = toAccountId,
                    planId = linkedPlan,
                    category = if (type == "EXPENSE") category else "أخرى",
                    receiptPath = newReceipt,
                    note = note,
                    createdAt = createdAt ?: existing.createdAt,
            )
            dao.salaryByTransaction(id)?.let { salary ->
                val month = YearMonth.from(Instant.ofEpochMilli(changed.createdAt).atZone(ZoneId.systemDefault())).toString()
                require(dao.salaryByMonth(month)?.transactionId.let { it == null || it == id }) { "فيه مرتب متسجّل للشهر ده بالفعل" }
                dao.deleteSalaryConfirmationByTransaction(id)
                dao.insertSalaryConfirmation(salary.copy(monthKey = month, amountPiasters = piasters, expression = expression))
            }
            syncEditedCashMovement(dao, changed)
            dao.updateTransaction(changed)
            existing.receiptPath to newReceipt
        } ?: throw IllegalArgumentException("الحركة مش موجودة")
        val (oldReceipt, newReceipt) = receipts
        if (oldReceipt != null && oldReceipt != newReceipt) {
            withContext(Dispatchers.IO) { try { java.io.File(oldReceipt).delete() } catch (e: Exception) { } }
        }
        offerUndo("اتعدّلت الحركة") { dao.updateTransaction(before) }
        checkBudgetAlert()
        closeOverlay()
    }

    fun setTransactionHidden(id: Long, hidden: Boolean) {
        if (hidden) _logUnlocked.value = false
        viewModelScope.launch {
            dao.setTransactionHidden(id, hidden)
            offerUndo(if (hidden) "اتخفت الحركة" else "الحركة رجعت ظاهرة") { dao.setTransactionHidden(id, !hidden) }
        }
    }

    fun updateAccount(id: Long, name: String, type: String, openingExpression: String, creditLimitExpression: String?) {
        viewModelScope.launch {
            val existing = accounts.value.firstOrNull { it.id == id } ?: return@launch
            val (piasters, _) = evaluateToPiasters(openingExpression)
            var limit: Long? = null
            if (type == "CREDIT" && !creditLimitExpression.isNullOrBlank()) {
                val (limitPiasters, _) = evaluateToPiasters(creditLimitExpression)
                limit = limitPiasters
            }
            dao.updateAccount(
                existing.copy(
                    name = name,
                    type = type,
                    openingPiasters = if (type == "CREDIT") 0L else piasters,
                    openingExpression = if (type == "CREDIT") null else openingExpression,
                    creditLimitPiasters = limit,
                    creditLimitExpression = if (type == "CREDIT") creditLimitExpression else null,
                )
            )
            closeOverlay()
        }
    }

    /** Removes the account from balances while preserving the audit trail and transfer counterparts. */
    fun deleteAccount(id: Long) {
        viewModelScope.launch {
            dao.deleteAccount(id)
        }
    }

    /** Hard delete from the trash, also removing any stored receipt photo. */
    fun deleteTransactionForever(id: Long) {
        viewModelScope.launch {
            val row = dao.transactionById(id)
            dao.deleteTransaction(id)
            val path = row?.receiptPath
            if (path != null) {
                withContext(Dispatchers.IO) { try { java.io.File(path).delete() } catch (e: Exception) { } }
            }
            row?.let { saved -> offerUndo("اتحذفت نهائيًا") { dao.insertTransaction(saved) } }
        }
    }


    fun addDebt(person: String, direction: String, expression: String, accountId: Long?, result: (String?) -> Unit = {}) =
        manage(result) { addDebtAndLink(db, person, direction, expression, accountId); closeOverlay() }

    fun editDebt(id: Long, person: String, direction: String, expression: String, result: (String?) -> Unit) =
        manage(result) { changeDebt(db, id, person, direction, expression); openOverlay(Overlay.DebtDetail(id)) }

    fun deleteDebt(id: Long, result: (String?) -> Unit) = manage(result) { removeDebt(db, id); closeOverlay() }

    fun payDebt(debtId: Long, expression: String, accountId: Long?, paymentId: Long? = null, result: (String?) -> Unit = {}) =
        manage(result) {
            saveDebtPayment(db, debtId, paymentId, expression, accountId)
            // secret 32 counts when a debt actually reaches zero, not when the form opens
            if (dao.debtById(debtId)?.settled == true) markSecretFound(32)
            openOverlay(Overlay.DebtDetail(debtId))
        }

    fun deleteDebtPayment(id: Long, result: (String?) -> Unit) = manage(result) { removeDebtPayment(db, id) }

    fun currentMonthKey(): String = YearMonth.now().toString()

    fun salaryConfirmedThisMonth(): Boolean =
        salaryConfirmations.value.any { it.monthKey == currentMonthKey() }

    /** Idempotent per month: a confirmation record with the month key prevents duplicates. */
    fun confirmSalary(accountId: Long, expression: String) {
        viewModelScope.launch {
            if (salaryConfirmedThisMonth()) return@launch
            val (piasters, _) = evaluateToPiasters(expression)
            db.withTransaction {
                val txId = dao.insertTransaction(
                    TransactionEntity(
                        type = "INCOME",
                        amountPiasters = piasters,
                        amountExpression = expression,
                        accountId = accountId,
                        note = "مرتب",
                    )
                )
                dao.insertSalaryConfirmation(
                    SalaryConfirmationEntity(
                        monthKey = currentMonthKey(),
                        transactionId = txId,
                        amountPiasters = piasters,
                        expression = expression,
                    )
                )
            }
        }
    }

    // ---------- recurring obligations ----------

    fun addObligation(title: String, expression: String, cycle: String, customDays: Int?, startDate: Long,
                      result: (String?) -> Unit = {}) = manage(result) {
        saveObligation(db, null, title, expression, cycle, customDays, startDate)
        closeOverlay()
    }

    fun editObligation(id: Long, title: String, expression: String, cycle: String, days: Int?, start: Long,
                       active: Boolean, result: (String?) -> Unit) = manage(result) {
        saveObligation(db, id, title, expression, cycle, days, start, active)
        openOverlay(Overlay.ObligationDetail(id))
    }

    fun deleteObligation(id: Long, result: (String?) -> Unit) = manage(result) {
        deleteRecurringObligation(db, id)
        closeOverlay()
    }

    fun ensureOccurrences() { viewModelScope.launch { refillObligations(db) } }

    fun payOccurrence(id: Long, expression: String, accountId: Long, edit: Boolean = false, result: (String?) -> Unit = {}) =
        manage(result) {
            val obligation = dao.occurrenceById(id)?.obligationId
            saveOccurrencePayment(db, id, expression, accountId, edit)
            // secret 35: every due obligation of this month is paid
            runCatching {
                val month = java.time.YearMonth.now()
                val zone = java.time.ZoneId.systemDefault()
                val pendingThisMonth = dao.occurrencesFlow().first().count { row ->
                    row.status == "PENDING" &&
                        java.time.YearMonth.from(java.time.Instant.ofEpochMilli(row.dueDate).atZone(zone)) == month
                }
                if (pendingThisMonth == 0) markSecretFound(35)
            }
            if (obligation != null) openOverlay(Overlay.ObligationDetail(obligation)) else closeOverlay()
        }

    fun cancelOccurrence(id: Long, result: (String?) -> Unit) = manage(result) { cancelOccurrencePayment(db, id) }

    fun skipOccurrence(id: Long, undo: Boolean = false) {
        viewModelScope.launch {
            db.withTransaction {
                val row = dao.occurrenceById(id) ?: return@withTransaction
                val expected = if (undo) "SKIPPED" else "PENDING"
                if (row.status == expected) dao.updateOccurrence(row.copy(status = if (undo) "PENDING" else "SKIPPED"))
            }
        }
    }

    // ---------- financial plans ----------

    fun addPlan(name: String, targetExpression: String, initialAllocationExpression: String?, planDate: Long) {
        viewModelScope.launch {
            val (target, _) = evaluateToPiasters(targetExpression)
            val initial = if (!initialAllocationExpression.isNullOrBlank()) evaluateToPiasters(initialAllocationExpression).first else 0L
            db.withTransaction {
                val planId = dao.insertPlan(
                    PlanEntity(name = name, targetPiasters = target, targetExpression = targetExpression, createdAt = planDate)
                )
                if (initial > 0) {
                    dao.insertAllocation(
                        AllocationEntity(
                            planId = planId,
                            amountPiasters = initial,
                            expression = initialAllocationExpression!!,
                            kind = "ALLOCATE",
                        )
                    )
                }
            }
            closeOverlay()
        }
    }

    fun editPlan(id: Long, name: String, targetExpression: String, date: Long, status: String,
                 onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                val updated = changePlan(db, id, name, targetExpression, date, status)
                if (updated) openOverlay(Overlay.PlanDetail(id))
                onResult(if (updated) null else "الخطة مش موجودة")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult("حفظ التعديل ما تمش. جرّب تاني.") }
        }
    }

    fun deletePlan(id: Long, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                deletePlanKeepingTransactions(db, id)
                closeOverlay()
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult("حذف الخطة ما تمش. جرّب تاني.") }
        }
    }

    fun setPlanStatus(plan: PlanEntity, status: String) {
        viewModelScope.launch { dao.updatePlanStatus(plan.id, status) }
    }

    /** Allocating money to a plan earmarks liquidity; it is not an expense. */
    fun allocateToPlan(planId: Long, expression: String, kind: String) {
        viewModelScope.launch {
            val (piasters, _) = evaluateToPiasters(expression)
            db.withTransaction {
                if (dao.planById(planId)?.status != "ACTIVE") return@withTransaction
                dao.insertAllocation(AllocationEntity(planId = planId, amountPiasters = piasters, expression = expression, kind = kind))
            }
            // secrets 36 and 38 are about plans the user actually built, so they count after the save
            runCatching {
                val plan = dao.planById(planId) ?: return@runCatching
                val allocated = planAllocated(planId, dao.allocationsFlow().first())
                if (plan.targetPiasters > 0 && allocated >= plan.targetPiasters) markSecretFound(36)
                if (dao.plansFlow().first().count { it.status == "ACTIVE" } >= 5) markSecretFound(38)
            }
        }
    }

    fun editAllocation(id: Long, expression: String, date: Long, kind: String, result: (String?) -> Unit) =
        manage(result) { editPlanAllocation(db, id, expression, date, kind) }

    fun deleteAllocation(id: Long, result: (String?) -> Unit) = manage(result) { removePlanAllocation(db, id) }

    // ---------- totals ----------

    private fun liquidAccounts(): List<AccountEntity> = accounts.value.filter { it.type != "CREDIT" }

    fun totalAssets(): Long {
        var total = 0L
        for (a in liquidAccounts()) total = Math.addExact(total, accountBalance(a, transactions.value))
        for (d in debts.value) {
            if (d.direction == "LENT" && !d.settled) total = Math.addExact(total, d.remainingPiasters)
        }
        return total
    }

    fun totalLiabilities(): Long {
        var total = 0L
        for (a in accounts.value) {
            if (a.type == "CREDIT") {
                val owed = accountBalance(a, transactions.value)
                if (owed > 0) total = Math.addExact(total, owed)
            }
        }
        for (d in debts.value) {
            if (d.direction == "BORROWED" && !d.settled) total = Math.addExact(total, d.remainingPiasters)
        }
        return total
    }

    fun totalAllocatedToActivePlans(): Long {
        var total = 0L
        for (p in plans.value) {
            if (p.status != "ACTIVE") continue
            val allocated = planAllocated(p.id, allocations.value)
            if (allocated > 0) total = Math.addExact(total, allocated)
        }
        return total
    }

    /** Allocation earmarks liquidity: it lowers free cash, never total assets. */
    fun freeLiquidity(): Long {
        var total = 0L
        for (a in liquidAccounts()) total = Math.addExact(total, accountBalance(a, transactions.value))
        return Math.subtractExact(total, totalAllocatedToActivePlans())
    }

    // ---------- Undo: five seconds after any save, edit or delete ----------

    data class UndoOffer(val label: String, val restore: suspend () -> Unit)

    private val _budgetAlerts = MutableStateFlow(prefs.budgetAlertsEnabled)
    val budgetAlertsEnabled: StateFlow<Boolean> = _budgetAlerts

    fun setBudgetAlertsEnabled(enabled: Boolean) {
        prefs.budgetAlertsEnabled = enabled
        _budgetAlerts.value = enabled
        if (enabled) checkBudgetAlert()
    }

    private val _undo = MutableStateFlow<UndoOffer?>(null)
    val undo: StateFlow<UndoOffer?> = _undo

    private fun offerUndo(label: String, restore: suspend () -> Unit) { _undo.value = UndoOffer(label, restore) }

    fun performUndo() {
        val offer = _undo.value ?: return
        _undo.value = null
        viewModelScope.launch { runCatching { offer.restore() }; checkBudgetAlert() }
    }

    fun dismissUndo() { _undo.value = null }

    private fun monthStartForCycle(): Long = cycleMonthStart(java.time.ZonedDateTime.now(), prefs.cycleStartMillis)

    /** One alert per threshold per month: 75% then 90% of the whole month budget. */
    private fun checkBudgetAlert() {
        if (!prefs.budgetAlertsEnabled) return
        viewModelScope.launch {
            runCatching {
                val budget = dao.budgetsFlow().first().sumOf { it.limitPiasters }
                if (budget <= 0L) return@launch
                val start = monthStartForCycle()
                val spent = dao.transactionsFlow().first()
                    .filter { it.deletedAt == null && it.type == "EXPENSE" && it.createdAt >= start }
                    .sumOf { it.amountPiasters }
                val key = java.time.YearMonth.now().toString()
                val already = if (prefs.budgetAlertMonth == key) prefs.budgetAlertThreshold else 0
                val reached = newBudgetThreshold(spent, budget, already)
                if (reached > 0) {
                    prefs.budgetAlertMonth = key
                    prefs.budgetAlertThreshold = reached
                    ZadNotifications.budgetAlert(getApplication(), reached, spent, budget)
                }
            }
        }
    }

    /** Closes the current month: stores its totals and comparison, then starts a fresh cycle from now. */
    fun closeCurrentMonth(result: (String?) -> Unit = {}) = manage(result) {
        val now = java.time.ZonedDateTime.now()
        val start = monthStartForCycle()
        val end = now.toInstant().toEpochMilli()
        val rows = dao.transactionsFlow().first()
        val current = monthExpenseLines(rows, start, end)
        val last = dao.lastMonthClose()
        val previous = last?.let { monthLinesFromJson(it.linesJson) } ?: run {
            val previousMonth = now.toLocalDate().minusMonths(1).withDayOfMonth(1)
            monthExpenseLines(rows, previousMonth.atStartOfDay(now.zone).toInstant().toEpochMilli(), start)
        }
        val previousLabel = last?.label ?: arabicDigits(
            java.time.Instant.ofEpochMilli(start).atZone(now.zone).toLocalDate().minusMonths(1)
                .format(java.time.format.DateTimeFormatter.ofPattern("MM/yyyy"))
        )
        val label = arabicDigits(
            java.time.Instant.ofEpochMilli(end).atZone(now.zone).toLocalDate()
                .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
        )
        val comparison = compareMonths(label, current, previousLabel, previous)
        val budget = dao.budgetsFlow().first().sumOf { it.limitPiasters }
        val id = dao.insertMonthClose(
            MonthCloseEntity(
                closedAt = end, periodStart = start, periodEnd = end, label = label,
                totalPiasters = comparison.totalPiasters, budgetPiasters = budget,
                linesJson = monthLinesJson(current), compareJson = comparison.toJson(),
            )
        )
        prefs.cycleStartMillis = end
        prefs.budgetAlertMonth = ""
        prefs.budgetAlertThreshold = 0
        openOverlay(Overlay.MonthClose(id))
    }

    fun deleteMonthClose(id: Long) { viewModelScope.launch { dao.deleteMonthClose(id) } }

    fun dbPath(): String = getApplication<Application>().getDatabasePath("zad.db").absolutePath
}
