package com.ahmed.zad

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal fun storedAmount(piasters: Long) = java.math.BigDecimal.valueOf(piasters, 2).toPlainString()

@Composable
internal fun EditableLedgerDate(label: String, date: LocalDate, enabled: Boolean = true, onDate: (LocalDate) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(enabled = enabled, onClick = {
        val locale = java.util.Locale.forLanguageTag("ar-EG-u-ca-gregory-nu-arab")
        val localized = android.view.ContextThemeWrapper(context, 0).apply {
            applyOverrideConfiguration(android.content.res.Configuration().apply { setLocale(locale); setLayoutDirection(locale) })
        }
        android.app.DatePickerDialog(localized, { _, y, m, d -> onDate(LocalDate.of(y, m + 1, d)) },
            date.year, date.monthValue - 1, date.dayOfMonth).show()
    }) { Text("$label: ${formatLedgerDate(date)}") }
}

@Composable
internal fun LedgerDeleteDialog(title: String, info: String, close: () -> Unit, confirm: ((String?) -> Unit) -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text(title) },
        text = { Column { Text(info); error?.let { Text(it, color = MaterialTheme.colorScheme.error) } } },
        confirmButton = { TextButton(enabled = !busy, onClick = {
            busy = true
            confirm { result -> busy = false; error = result; if (result == null) close() }
        }) { Text("تأكيد الحذف", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(enabled = !busy, onClick = close) { Text("إلغاء") } })
}

@Composable
internal fun DebtDetailScreen(vm: MainViewModel, debtId: Long) {
    val debts by vm.debts.collectAsState()
    val allPayments by vm.debtPayments.collectAsState()
    val hidden by vm.privacyHidden.collectAsState()
    val debt = debts.firstOrNull { it.id == debtId }
    var deletingDebt by remember(debtId) { mutableStateOf(false) }
    var deletingPayment by remember(debtId) { mutableStateOf<DebtPaymentEntity?>(null) }
    if (debt == null) { FormScaffold("إدارة الدين", vm::closeOverlay) { Text("الدين مش موجود") }; return }
    val payments = allPayments.filter { it.debtId == debtId }
    FormScaffold("دين: ${debt.person}", vm::closeOverlay) {
        TotalRow("أصل الدين", debt.principalPiasters, hidden)
        TotalRow("المتبقي", debt.remainingPiasters, hidden)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.openOverlay(Overlay.EditDebt(debt.id)) }) { Text("تعديل الدين") }
            TextButton(onClick = { deletingDebt = true }) { Text("حذف الدين", color = MaterialTheme.colorScheme.error) }
        }
        if (!debt.settled) Button(onClick = { vm.openOverlay(Overlay.PayDebt(debt.id)) }) { Text("تسجيل دفعة") }
        Text("سجل الدفعات", fontWeight = FontWeight.SemiBold)
        if (payments.isEmpty()) Text("لسه مفيش دفعات")
        payments.forEach { payment ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    MoneyText(payment.amountPiasters, hidden, fontSize = 14)
                    Text(formatLedgerDate(payment.createdAt), fontSize = 12.sp)
                }
                TextButton(onClick = { vm.openOverlay(Overlay.PayDebt(debt.id, payment.id)) }) { Text("تعديل") }
                TextButton(onClick = { deletingPayment = payment }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    if (deletingDebt) LedgerDeleteDialog("تحذف الدين وكل دفعاته؟",
        "الدين ودفعاته هيتشالوا. أي حركات حساب مرتبطة هتتنقل للسلة وأثرها هيتشال من الرصيد. استرجاعها من السلة بيرجع حركة الحساب فقط. الحركات القديمة غير المرتبطة تفضل في السجل.",
        close = { deletingDebt = false }) { vm.deleteDebt(debt.id, it) }
    deletingPayment?.let { payment ->
        val info = when {
            payment.cashTransactionId != null -> "المبلغ هيرجع لباقي الدين، وحركة الحساب المرتبطة هتتنقل للسلة وأثرها هيتشال من الرصيد. استرجاعها من السلة بيرجع حركة الحساب فقط."
            !payment.cashLinkKnown -> "المبلغ هيرجع لباقي الدين. أي حركة حساب قديمة مرتبطة بالمعنى فقط هتفضل زي ما هي في السجل."
            else -> "المبلغ هيرجع لباقي الدين. الدفعة ما اتربطتش بحساب."
        }
        LedgerDeleteDialog("تحذف الدفعة؟", info, close = { deletingPayment = null }) { vm.deleteDebtPayment(payment.id, it) }
    }
}

@Composable
internal fun ObligationHistoryScreen(vm: MainViewModel, id: Long) {
    val obligations by vm.obligations.collectAsState()
    val occurrences by vm.occurrences.collectAsState()
    val hidden by vm.privacyHidden.collectAsState()
    val obligation = obligations.firstOrNull { it.id == id }
    var deleting by remember(id) { mutableStateOf(false) }
    var removingPayment by remember(id) { mutableStateOf<Long?>(null) }
    if (obligation == null) { FormScaffold("إدارة الالتزام", vm::closeOverlay) { Text("الالتزام مش موجود") }; return }
    val rows = occurrences.filter { it.obligationId == id }.sortedBy { it.dueDate }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(obligation.title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = vm::closeOverlay) { Text("رجوع") }
            }
            Text("تاريخ البداية: ${formatLedgerDate(obligation.startDate)}")
            TotalRow("المبلغ المتوقع", obligation.amountPiasters, hidden)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.openOverlay(Overlay.EditObligation(id)) }) { Text("تعديل الالتزام") }
                TextButton(onClick = { deleting = true }) { Text("حذف الالتزام", color = MaterialTheme.colorScheme.error) }
            }
            Text("سجل الاستحقاقات", fontWeight = FontWeight.SemiBold)
        }
        if (rows.isEmpty()) item { Text("مفيش استحقاقات مسجلة") }
        items(rows, key = { it.id }) { row ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text(formatLedgerDate(row.dueDate), fontWeight = FontWeight.SemiBold)
                    when (row.status) {
                        "PAID" -> {
                            TotalRow("مدفوع", row.paidAmountPiasters ?: 0, hidden)
                            Row {
                                TextButton(onClick = { vm.openOverlay(Overlay.PayOccurrence(row.id, edit = true)) }) { Text("تعديل الدفع") }
                                TextButton(onClick = { removingPayment = row.id }) { Text("حذف الدفع", color = MaterialTheme.colorScheme.error) }
                            }
                        }
                        "SKIPPED" -> TextButton(onClick = { vm.skipOccurrence(row.id, undo = true) }) { Text("تراجع عن التخطي") }
                        else -> Row {
                            TextButton(onClick = { vm.openOverlay(Overlay.PayOccurrence(row.id)) }) { Text("تسجيل دفع") }
                            TextButton(onClick = { vm.skipOccurrence(row.id) }) { Text("تخطي") }
                        }
                    }
                }
            }
        }
    }
    if (deleting) LedgerDeleteDialog("تحذف الالتزام؟",
        "الاستحقاقات والتكرار هيتشالوا. المدفوعات المسجلة فعلاً هتفضل في السجل كمصاريف عادية، والأرصدة مش هتتغير.",
        close = { deleting = false }) { vm.deleteObligation(id, it) }
    removingPayment?.let { row -> LedgerDeleteDialog("تحذف الدفع؟",
        "حركة الدفع هتتنقل للسلة، وأثرها هيتشال من الحساب. الاستحقاق هيرجع لسه ما اتدفعش. استرجاع الحركة من السلة مش هيسجّل الدفع للالتزام تاني.",
        close = { removingPayment = null }) { vm.cancelOccurrence(row, it) } }
}

@Composable
internal fun AllocationManagementRow(vm: MainViewModel, allocation: AllocationEntity, hidden: Boolean) {
    var editing by remember(allocation.id) { mutableStateOf(false) }
    var deleting by remember(allocation.id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (allocation.kind == "ALLOCATE") "تخصيص" else "سحب", fontSize = 13.sp)
            Text(formatLedgerDate(allocation.createdAt), fontSize = 11.sp)
        }
        MoneyText(allocation.amountPiasters, hidden, fontSize = 13)
        TextButton(onClick = { editing = true }) { Text("تعديل") }
        TextButton(onClick = { deleting = true }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
    }
    if (deleting) LedgerDeleteDialog("تحذف من سجل التخصيصات؟",
        if (allocation.kind == "ALLOCATE") "المبلغ المحجوز هيرجع للمتاح. الأرصدة والحركات الفعلية مش هتتغير."
        else "حذف السحب هيرجع المبلغ لمخصصات الخطة. الأرصدة والحركات الفعلية مش هتتغير.",
        close = { deleting = false }) { vm.deleteAllocation(allocation.id, it) }
    if (editing) {
        val zone = remember { ZoneId.systemDefault() }
        val existing = Instant.ofEpochMilli(allocation.createdAt).atZone(zone).toLocalDate()
        var date by remember { mutableStateOf(existing) }
        var amount by remember { mutableStateOf(allocation.expression ?: storedAmount(allocation.amountPiasters)) }
        var kind by remember { mutableStateOf(allocation.kind) }
        var saving by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { if (!saving) editing = false }, title = { Text("تعديل قيد الخطة") }, text = {
            Column {
                CalculatorAmountInput(amount, { amount = it }, "المبلغ", showKeypad = false)
                EditableLedgerDate("التاريخ", date) { date = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = kind == "ALLOCATE", onClick = { kind = "ALLOCATE" }, label = { Text("تخصيص") })
                    FilterChip(selected = kind == "WITHDRAW", onClick = { kind = "WITHDRAW" }, label = { Text("سحب") })
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = { TextButton(enabled = !saving, onClick = {
            saving = true
            val stamp = if (date == existing) allocation.createdAt else date.atStartOfDay(zone).toInstant().toEpochMilli()
            vm.editAllocation(allocation.id, amount, stamp, kind) { result -> saving = false; error = result; if (result == null) editing = false }
        }) { Text("حفظ") } }, dismissButton = { TextButton(enabled = !saving, onClick = { editing = false }) { Text("إلغاء") } })
    }
}

@Composable
internal fun AccountTypeManagement(vm: MainViewModel) {
    val types by vm.customAccountTypes.collectAsState()
    val accounts by vm.accounts.collectAsState()
    var editing by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (types.isEmpty()) Text("بتضيف نوع جديد من شاشة إضافة حساب.")
        types.forEach { type ->
            val inUse = accounts.any { it.type == "CUSTOM:$type" }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(type); if (inUse) Text("مستخدم في حساباتك", fontSize = 11.sp) }
                TextButton(onClick = { editing = type }) { Text("تعديل") }
                TextButton(enabled = !inUse, onClick = { deleting = type }) { Text("حذف") }
            }
        }
        if (types.any { type -> accounts.any { it.type == "CUSTOM:$type" } }) {
            Text("علشان تحذف نوع مستخدَم، غيّر نوع كل حساب مرتبط بيه الأول.", fontSize = 12.sp)
        }
    }
    editing?.let { old ->
        var name by remember(old) { mutableStateOf(old) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { if (!busy) editing = null }, title = { Text("تعديل نوع الحساب") }, text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("اسم النوع") }, enabled = !busy, singleLine = true)
                Text("الاسم الجديد هيتطبق على كل الحسابات اللي بتستخدم النوع ده.", fontSize = 12.sp)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = { TextButton(enabled = !busy, onClick = {
            busy = true
            vm.renameCustomAccountType(old, name) { result -> busy = false; error = result; if (result == null) editing = null }
        }) { Text("حفظ") } }, dismissButton = { TextButton(enabled = !busy, onClick = { editing = null }) { Text("إلغاء") } })
    }
    deleting?.let { type -> LedgerDeleteDialog("تحذف نوع $type؟",
        "النوع هيتشال من اختيارات إضافة الحساب. مفيش حساب هيتحذف.", close = { deleting = null }) { vm.deleteCustomAccountType(type, it) } }
}

@Composable
internal fun CategoryManagementRow(vm: MainViewModel, category: CategoryEntity) {
    var editing by remember(category.name) { mutableStateOf(false) }
    var deleting by remember(category.name) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("${category.icon} ${category.name}", Modifier.weight(1f), fontSize = 14.sp)
        TextButton(onClick = { editing = true }) { Text("تعديل") }
        TextButton(onClick = { deleting = true }) { Text("إزالة", color = MaterialTheme.colorScheme.error) }
    }
    if (deleting) LedgerDeleteDialog("تشيل فئة ${category.name}؟",
        "الفئة هتتشال من اختيارات التسجيل. الحركات المسجلة والميزانية باسمها هيفضلوا زي ما هم.",
        close = { deleting = false }) { result -> vm.removeCategory(category.name) { result(it) } }
    if (editing) {
        var name by remember { mutableStateOf(category.name) }
        var icon by remember { mutableStateOf(category.icon) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { if (!busy) editing = false }, title = { Text("تعديل الفئة") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("اسم الفئة") }, singleLine = true, enabled = !busy)
                OutlinedTextField(icon, { icon = it.take(12) }, label = { Text("الرمز") }, singleLine = true, enabled = !busy)
                Text("تغيير الاسم يتطبق على الحركات القديمة وميزانية الفئة كمان.", fontSize = 12.sp)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = { TextButton(enabled = !busy, onClick = {
            busy = true
            vm.editCustomCategory(category.name, name, icon) { result -> busy = false; error = result; if (result == null) editing = false }
        }) { Text("حفظ") } }, dismissButton = { TextButton(enabled = !busy, onClick = { editing = false }) { Text("إلغاء") } })
    }
}
