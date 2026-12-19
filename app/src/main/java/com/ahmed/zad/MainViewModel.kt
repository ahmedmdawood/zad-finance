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
    object CrashReport : Overlay()
}

data class ZadNote(val id: Long, val text: String, val pinned: Boolean, val createdAt: Long)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    internal val prefs = ZadPrefs(app)
    internal val db = ZadDatabase.get(app)
    internal val dao = db.dao()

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

    internal val _searchQuery = MutableStateFlow("")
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

    internal val _secretsUnlocked = MutableStateFlow(prefs.secretsUnlocked)
    val secretsUnlocked: StateFlow<Boolean> = _secretsUnlocked

    internal val _foundSecrets = MutableStateFlow(decodeFoundSecrets(prefs.foundSecretsCsv))
    val foundSecrets: StateFlow<Set<Int>> = _foundSecrets

    internal val _hintsLeft = MutableStateFlow(SECRET_HINTS_TOTAL - prefs.secretHintsUsed)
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
    internal val _expenseRange = MutableStateFlow(storedExpenseRange())
    internal val expenseRange: StateFlow<ExpenseRange> = _expenseRange

    fun setExpenseRange(start: Long, end: Long) {
        val normalized = normalizeRange(start, end)
        prefs.expenseRangeStart = normalized.start
        prefs.expenseRangeEnd = normalized.end
        _expenseRange.value = normalized
    }

    internal fun storedExpenseRange(): ExpenseRange {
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

    internal fun manage(onResult: (String?) -> Unit, work: suspend () -> Unit) {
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
    internal fun sweepOrphanReceipts() {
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

    internal val _userName = MutableStateFlow(prefs.userName)
    val userName: StateFlow<String> = _userName

    internal val _isSpecial = MutableStateFlow(prefs.isSpecialIdentity)
    val isSpecial: StateFlow<Boolean> = _isSpecial

    internal val _userPhotoSet = MutableStateFlow(prefs.userPhotoSet)
    val userPhotoSet: StateFlow<Boolean> = _userPhotoSet
    internal val _userPhotoRevision = MutableStateFlow(0L)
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

    internal val _notes = MutableStateFlow(loadNotes())
    val notes: StateFlow<List<ZadNote>> = _notes

    internal fun notesFile() = getApplication<Application>().filesDir.resolve("notes.json")

    internal fun loadNotes(): List<ZadNote> {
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

    internal fun persistNotes(list: List<ZadNote>) {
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

    internal val _themeId = MutableStateFlow(prefs.themeId)
    val themeId: StateFlow<String> = _themeId

    internal val _darkOverride = MutableStateFlow(prefs.darkOverride)
    val darkOverride: StateFlow<Int> = _darkOverride

    fun setDarkOverride(value: Int) {
        prefs.darkOverride = value
        _darkOverride.value = value
        BalanceWidgetProvider.refresh(getApplication())
    }

    internal val _privacyHidden = MutableStateFlow(prefs.privacyHidden)
    val privacyHidden: StateFlow<Boolean> = _privacyHidden

    internal val _hasPassword = MutableStateFlow(prefs.hasPassword)
    val hasPassword: StateFlow<Boolean> = _hasPassword

    internal val _expectedSalary = MutableStateFlow(prefs.expectedSalaryExpression)
    val expectedSalary: StateFlow<String> = _expectedSalary

    internal val _customAccountTypes = MutableStateFlow(prefs.customAccountTypes)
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

    internal val _voiceEnabled = MutableStateFlow(prefs.voiceEntryEnabled)
    val voiceEnabled: StateFlow<Boolean> = _voiceEnabled

    fun setVoiceEnabled(enabled: Boolean) {
        prefs.voiceEntryEnabled = enabled
        _voiceEnabled.value = enabled
    }

    internal val _appLockEnabled = MutableStateFlow(prefs.appLockEnabled)
    val appLockEnabled: StateFlow<Boolean> = _appLockEnabled

    internal val _appUnlocked = MutableStateFlow(!prefs.appLockEnabled)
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

    internal val _quickAddEnabled = MutableStateFlow(prefs.quickAddEnabled)
    val quickAddEnabled: StateFlow<Boolean> = _quickAddEnabled

    fun setQuickAddEnabled(enabled: Boolean) {
        prefs.quickAddEnabled = enabled
        _quickAddEnabled.value = enabled
        ZadNotifications.showQuickAdd(getApplication(), enabled)
    }

    internal val _weeklyDigestEnabled = MutableStateFlow(prefs.weeklyDigestEnabled)
    val weeklyDigestEnabled: StateFlow<Boolean> = _weeklyDigestEnabled

    fun setWeeklyDigestEnabled(enabled: Boolean) {
        prefs.weeklyDigestEnabled = enabled
        _weeklyDigestEnabled.value = enabled
        if (enabled) ZadNotifications.scheduleWeeklyDigest(getApplication())
        else ZadNotifications.cancelWeeklyDigest(getApplication())
    }

    internal val _dailyReminderEnabled = MutableStateFlow(prefs.dailyReminderEnabled)
    val dailyReminderEnabled: StateFlow<Boolean> = _dailyReminderEnabled

    internal val _reminderIntervalHours = MutableStateFlow(prefs.reminderIntervalHours)
    val reminderIntervalHours: StateFlow<Int> = _reminderIntervalHours

    fun setExpenseReminder(enabled: Boolean, intervalHours: Int) {
        if (intervalHours !in ReminderTiming.hours) return
        prefs.reminderIntervalHours = intervalHours
        prefs.dailyReminderEnabled = enabled
        _dailyReminderEnabled.value = enabled
        _reminderIntervalHours.value = intervalHours
        ExpenseReminders.sync(getApplication(), replaceAlarm = true)
    }

    internal val _smsParsingEnabled = MutableStateFlow(prefs.smsParsingEnabled)
    val smsParsingEnabled: StateFlow<Boolean> = _smsParsingEnabled

    fun setSmsParsing(enabled: Boolean, accountId: Long) {
        prefs.smsParsingEnabled = enabled
        prefs.smsDefaultAccountId = accountId
        _smsParsingEnabled.value = enabled
    }

    fun smsDefaultAccountId(): Long = prefs.smsDefaultAccountId

    internal val _projectionDismissed = MutableStateFlow(prefs.projectionDismissed)
    val projectionDismissed: StateFlow<Boolean> = _projectionDismissed

    fun dismissProjection() {
        prefs.projectionDismissed = true
        _projectionDismissed.value = true
    }

    internal val _unlocked = MutableStateFlow(false)

    /** Session unlock for the password-protected hidden rows in the full log. */
    internal val _logUnlocked = MutableStateFlow(false)
    val logUnlocked: StateFlow<Boolean> = _logUnlocked

    internal val _tab = MutableStateFlow(ZadTab.HOME)
    val tab: StateFlow<ZadTab> = _tab

    internal val _overlay = MutableStateFlow<Overlay>(Overlay.None)
    val overlay: StateFlow<Overlay> = _overlay

    internal val _needsPasswordPrompt = MutableStateFlow(false)
    val needsPasswordPrompt: StateFlow<Boolean> = _needsPasswordPrompt

    internal val releaseVersionInfo by lazy {
        val app = getApplication<Application>()
        val pkg = app.packageManager.getPackageInfo(app.packageName, 0)
        androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(pkg) to (pkg.firstInstallTime < pkg.lastUpdateTime)
    }

    internal val _whatsNew = MutableStateFlow<List<ZadReleaseNotes>?>(null)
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

    internal fun setHidden(hidden: Boolean) {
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
    internal fun checkPassword(password: String): UnlockResult {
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

    fun currentMonthKey(): String = YearMonth.now().toString()

    fun salaryConfirmedThisMonth(): Boolean =
        salaryConfirmations.value.any { it.monthKey == currentMonthKey() }

    /** Idempotent per month: a confirmation record with the month key prevents duplicates. */
    data class UndoOffer(val label: String, val restore: suspend () -> Unit)

    internal val _budgetAlerts = MutableStateFlow(prefs.budgetAlertsEnabled)
    val budgetAlertsEnabled: StateFlow<Boolean> = _budgetAlerts

    internal val _undo = MutableStateFlow<UndoOffer?>(null)
    val undo: StateFlow<UndoOffer?> = _undo

    fun dbPath(): String = getApplication<Application>().getDatabasePath("zad.db").absolutePath
}
