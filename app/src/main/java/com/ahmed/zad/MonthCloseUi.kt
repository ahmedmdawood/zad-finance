package com.ahmed.zad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One stored month comparison: totals, what increased, what appeared and what disappeared. */
@Composable
fun MonthCloseScreen(vm: MainViewModel, id: Long) {
    val closes by vm.monthCloses.collectAsState()
    val hidden by vm.privacyHidden.collectAsState()
    val row = closes.firstOrNull { it.id == id }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("مقارنة الشهر", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.closeOverlay() }) { Text("رجوع") }
        }
        if (row == null) {
            Text("مفيش مقارنة محفوظة بالرقم ده.")
            return@Column
        }
        val comparison = remember(row.id, row.compareJson) { monthComparisonFromJson(row.compareJson) }
        fun money(piasters: Long) = if (hidden) MASKED_MONEY else formatMoney(piasters)

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("الشهر اتقفل في ${row.label}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth()) {
                    Text("إجمالي الشهر", Modifier.weight(1f), fontSize = 14.sp)
                    Text(money(comparison.totalPiasters), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                comparison.previousLabel?.let { label ->
                    Row(Modifier.fillMaxWidth()) {
                        Text("الشهر اللي قبله ($label)", Modifier.weight(1f), fontSize = 14.sp)
                        Text(money(comparison.previousTotalPiasters), fontSize = 14.sp)
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    Text("الفرق", Modifier.weight(1f), fontSize = 14.sp)
                    val delta = comparison.totalPiasters - comparison.previousTotalPiasters
                    Text(
                        (if (delta > 0) "+" else "") + money(delta),
                        fontSize = 14.sp,
                        color = if (delta > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        ComparisonSection("زاد", comparison.increased.map { it.category to "+${money(it.now - it.before)}" })
        ComparisonSection("فئات جديدة ظهرت", comparison.appeared.map { it.category to money(it.piasters) })
        ComparisonSection("قل", comparison.dropped.map { it.category to "-${money(it.before - it.now)}" })
        ComparisonSection("فئات اختفت", comparison.vanished.map { it.category to money(it.piasters) })
        ComparisonSection(
            "إجمالي كل شهر",
            buildList {
                add(comparison.label to money(comparison.totalPiasters))
                comparison.previousLabel?.let { label -> add(label to money(comparison.previousTotalPiasters)) }
            },
        )
        ComparisonSection("فئات الشهر اللي قبله", comparison.previousLines.map { it.category to money(it.piasters) })
    }
}

@Composable
private fun ComparisonSection(title: String, rows: List<Pair<String, String>>) {
    if (rows.isEmpty()) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            rows.forEach { (name, value) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(name, Modifier.weight(1f), fontSize = 13.sp)
                    Text(value, fontSize = 13.sp)
                }
            }
        }
    }
}

/** The archive of closed months, newest first. */
@Composable
fun MonthClosesScreen(vm: MainViewModel) {
    val closes by vm.monthCloses.collectAsState()
    val hidden by vm.privacyHidden.collectAsState()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("مقارنات الشهر", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.closeOverlay() }) { Text("رجوع") }
        }
        if (closes.isEmpty()) Text("لسه مفيش شهر مقفول. الإغلاق من الإعدادات.")
        closes.forEach { row ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("شهر اتقفل في ${row.label}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        if (hidden) MASKED_MONEY else formatMoney(row.totalPiasters),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { vm.openOverlay(Overlay.MonthClose(row.id)) }) { Text("المقارنة", fontSize = 12.sp) }
                        TextButton(onClick = { vm.deleteMonthClose(row.id) }) {
                            Text("حذف", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}
