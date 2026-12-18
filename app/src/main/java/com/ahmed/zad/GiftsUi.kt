package com.ahmed.zad

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime

private val GiftBlack = Color(0xFF0A0906)
private val GiftGold = GoldColor

/**
 * The four gifts that only exist after all fifty secrets are found. Nothing here is reachable,
 * or even hinted at, before that: the caller only opens this screen at 50/50.
 */
@Composable
fun GiftsScreen(vm: MainViewModel) {
    val found by vm.foundSecrets.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val transactions by vm.transactions.collectAsState()
    val debts by vm.debts.collectAsState()
    val budgets by vm.budgets.collectAsState()
    val plans by vm.plans.collectAsState()
    val allocations by vm.allocations.collectAsState()
    val categories by vm.customCategories.collectAsState()
    val closes by vm.monthCloses.collectAsState()
    val themeId by vm.themeId.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exportMessage by remember { mutableStateOf<String?>(null) }
    var showStats by remember { mutableStateOf(false) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            exportMessage = runCatching {
                withContext(Dispatchers.IO) {
                    val json = dataKeyJson(accounts, transactions, debts, budgets, plans, allocations, categories, closes)
                    val withCsv = org.json.JSONObject(json)
                        .put("transactions_csv", ledgerCsv(transactions))
                        .toString(2)
                    context.contentResolver.openOutputStream(uri)?.use { it.write(withCsv.toByteArray()) }
                        ?: throw IllegalStateException("cannot write")
                }
                "اتصدّر الملف: كل الجداول JSON وجوّاه transactions_csv بنفس أرقام CSV."
            }.getOrElse { "التصدير ما نجحش. جرّب مكان تاني." }
        }
    }

    if (found.size < SECRET_TOTAL) {
        Box(Modifier.fillMaxSize().background(GiftBlack), contentAlignment = Alignment.Center) {
            Text("الهدايا بتفتح لما تلاقي الخمسين كلهم.", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
        }
        return
    }

    val stats = remember(transactions) { appLifeStats(transactions, ZonedDateTime.now()) }

    LazyColumn(
        Modifier.fillMaxSize().background(GiftBlack).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("هدايا الخمسين", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GiftGold, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.closeOverlay() }) { Text("رجوع", color = GiftGold) }
            }
            Text(
                "أربع هدايا مفتوحة للأبد. تقدر ترجع لها من صفحة الأسرار وقت ما تحب.",
                fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f),
            )
        }

        item {
            GiftCard("ثيم الخمسين", "أسود ودهبي، داكن من أول لحظة. تقدر ترجّع ثيمك القديم من الإعدادات في أي وقت.") {
                Button(
                    onClick = { vm.setTheme("fifty") },
                    enabled = themeId != "fifty",
                    colors = ButtonDefaults.buttonColors(containerColor = GiftGold, contentColor = GiftBlack),
                ) { Text(if (themeId == "fifty") "مفعّل" else "فعّل ثيم الخمسين") }
            }
        }

        item {
            GiftCard(
                "الوضع الخام",
                "بيوريك البيانات زي ما هي مخزنة في قاعدة البيانات: جداول وأرقام خام. قراءة فقط — مفيش تعديل ولا حذف ولا تصدير من جوه.",
            ) {
                Button(
                    onClick = { vm.openOverlay(Overlay.RawData) },
                    colors = ButtonDefaults.buttonColors(containerColor = GiftGold, contentColor = GiftBlack),
                ) { Text("افتح الوضع الخام") }
            }
        }

        item {
            GiftCard(
                "مفتاح بياناتك",
                "ملف واحد فيه كل جدول JSON، وجواه الحركات بصيغة CSV. المبالغ بتطلع بالقروش كرقم صحيح وبالجنيه كنص عشري كامل — من غير أي تقريب.",
            ) {
                Button(
                    onClick = { exporter.launch("zad-data-key.json") },
                    colors = ButtonDefaults.buttonColors(containerColor = GiftGold, contentColor = GiftBlack),
                ) { Text("صدّر بياناتك") }
                exportMessage?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f))
                }
            }
        }

        item {
            GiftCard("زاد في عينيك", "إحصائيات عمر التطبيق من أول حركة سجلتها.") {
                Button(
                    onClick = { showStats = !showStats },
                    colors = ButtonDefaults.buttonColors(containerColor = GiftGold, contentColor = GiftBlack),
                ) { Text(if (showStats) "اخفي الإحصائيات" else "اعرض إحصائياتك") }
                if (showStats) {
                    Spacer(Modifier.height(10.dp))
                    StatRow("مع بعض من", stats.firstDay ?: "—")
                    StatRow("عدد الأيام", arabicDigits(stats.daysTogether.toString()))
                    StatRow("عدد الحركات", arabicDigits(stats.movements.toString()))
                    StatRow("حركات مصروف", arabicDigits(stats.expenseMovements.toString()))
                    StatRow("إجمالي المصاريف", formatMoney(stats.totalExpensesPiasters))
                    StatRow("أكتر يوم حركة", "${stats.busiestDay ?: "—"} · ${arabicDigits(stats.busiestDayCount.toString())}")
                }
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun GiftCard(title: String, body: String, action: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.05f)),
        modifier = Modifier.fillMaxWidth().border(1.dp, GiftGold.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = GiftGold)
            Text(body, fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f))
            action()
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f))
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

/** Read-only view of what is actually stored. No edits, no deletes, no exports. */
@Composable
fun RawDataScreen(vm: MainViewModel) {
    val accounts by vm.accounts.collectAsState()
    val transactions by vm.transactions.collectAsState()
    val debts by vm.debts.collectAsState()
    val budgets by vm.budgets.collectAsState()
    val plans by vm.plans.collectAsState()
    val categories by vm.customCategories.collectAsState()
    val closes by vm.monthCloses.collectAsState()

    Column(
        Modifier.fillMaxSize().background(GiftBlack).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("الوضع الخام", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GiftGold, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.closeOverlay() }) { Text("رجوع", color = GiftGold) }
        }
        Text(
            "قراءة فقط. الجداول زي ما هي في قاعدة البيانات، والمبالغ بالقروش.",
            fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f),
        )
        RawBlock("accounts", accounts.size) {
            accounts.map { row -> "id=${row.id} · ${row.name} · ${row.type} · opening=${row.openingPiasters}" }
        }
        RawBlock("transactions", transactions.size) {
            transactions.take(60).map { row ->
                "id=${row.id} · ${row.type} · ${row.amountPiasters} · acc=${row.accountId} · ${row.category} · hidden=${if (row.hidden) 1 else 0}"
            } + listOf("… (${transactions.size - 60} صف كمان)")
        }
        RawBlock("debts", debts.size) {
            debts.map { row -> "id=${row.id} · ${row.person} · ${row.direction} · principal=${row.principalPiasters} · remaining=${row.remainingPiasters}" }
        }
        RawBlock("category_budgets", budgets.size) {
            budgets.map { row -> "${row.category} · limit=${row.limitPiasters}" }
        }
        RawBlock("financial_plans", plans.size) {
            plans.map { row -> "id=${row.id} · ${row.name} · target=${row.targetPiasters} · ${row.status}" }
        }
        RawBlock("custom_categories", categories.size) {
            categories.map { row -> "${row.name} · icon=${row.icon} · ${row.colorHex}" }
        }
        RawBlock("month_closes", closes.size) {
            closes.map { row -> "id=${row.id} · ${row.label} · total=${row.totalPiasters} · budget=${row.budgetPiasters}" }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun RawBlock(table: String, count: Int, rows: () -> List<String>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.05f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_chart), contentDescription = null,
                    tint = GiftGold, modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text("$table · ${arabicDigits(count.toString())}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GiftGold)
            }
            if (count == 0) {
                Text("فاضي", fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f), fontFamily = FontFamily.Monospace)
            } else {
                rows().forEach { line ->
                    Text(
                        line, fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f),
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}
