package com.ahmed.zad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Third hero face: expenses for the window the user picked, and nothing else. */
@Composable
internal fun HeroExpensesFace(
    vm: MainViewModel,
    hidden: Boolean,
    onFlip: () -> Unit,
    onEditingChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val range by vm.expenseRange.collectAsState()
    val total by vm.expenseRangeTotal.collectAsState()
    val transactions by vm.transactions.collectAsState()
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(editing) { onEditingChange(editing) }
    val count = rangeExpenseCount(transactions, range)
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    Box(modifier.fillMaxSize()) {
    HeroCardFrame(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("توتال المصاريف", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = onPrimary)
                Spacer(Modifier.height(3.dp))
                Text(
                    rangeLabel(range), fontSize = 11.sp, color = onPrimary.copy(alpha = 0.85f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (count == 0) {
                    Text("مفيش مصاريف مسجلة في الفترة دي", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = onPrimary)
                    Text(
                        "وسّع الفترة، أو سجّل أول مصروف من زر «مصروف».",
                        fontSize = 11.sp, color = onPrimary.copy(alpha = 0.85f),
                    )
                } else {
                    Text(
                        if (hidden) MASKED_MONEY else formatMoney(total),
                        fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = onPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        expenseCountLabel(count),
                        fontSize = 11.sp, color = onPrimary.copy(alpha = 0.85f),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { editing = true },
                    shape = RoundedCornerShape(10.dp),
                ) { Text("تعديل الفترة", fontSize = 12.sp, color = onPrimary) }
            }
        }
        HeroFlipButton(onClick = onFlip, modifier = Modifier.align(Alignment.TopEnd).padding(10.dp))
    }
    if (editing) {
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.35f)).clickable { editing = false })
        ExpenseRangePanel(
            range = range,
            onDismiss = { editing = false },
            onSave = { start, end ->
                vm.setExpenseRange(start, end)
                editing = false
            },
            modifier = Modifier.align(Alignment.Center),
        )
    }
    }
}

/** A small panel over the card itself: type both ends of the period, or take a preset. */
@Composable
internal fun ExpenseRangePanel(
    range: ExpenseRange,
    onDismiss: () -> Unit,
    onSave: (Long, Long) -> Unit,
    modifier: Modifier = Modifier,
    zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
) {
    var startText by remember(range) { mutableStateOf(formatRangeDate(range.start, zone)) }
    var endText by remember(range) { mutableStateOf(formatRangeDate(range.end, zone)) }
    var error by remember { mutableStateOf<String?>(null) }

    fun save() {
        val startMillis = parseRangeDate(startText, zone)
        val endMillis = parseRangeDate(endText, zone)
        if (startMillis == null || endMillis == null) {
            error = "اكتب التاريخ بالشكل ده: ١٨/١٢/٢٠٢٦"
        } else {
            onSave(minOf(startMillis, endMillis), maxOf(startMillis, endMillis) + 86_400_000L - 1)
        }
    }

    Card(
        modifier = modifier.fillMaxWidth().padding(6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("فترة المصاريف", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            OutlinedTextField(
                value = startText, onValueChange = { startText = it.take(10); error = null },
                label = { Text("من (يوم/شهر/سنة)", fontSize = 11.sp) }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = endText, onValueChange = { endText = it.take(10); error = null },
                label = { Text("إلى (يوم/شهر/سنة)", fontSize = 11.sp) }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let { Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.error) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    val preset = lastDaysRange(30)
                    startText = formatRangeDate(preset.start, zone)
                    endText = formatRangeDate(preset.end, zone)
                    error = null
                }) { Text("آخر ٣٠ يوم", fontSize = 11.sp) }
                TextButton(onClick = {
                    val preset = lastDaysRange(7)
                    startText = formatRangeDate(preset.start, zone)
                    endText = formatRangeDate(preset.end, zone)
                    error = null
                }) { Text("آخر ٧ أيام", fontSize = 11.sp) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("إلغاء", fontSize = 11.sp) }
                TextButton(onClick = { save() }) { Text("حفظ", fontSize = 11.sp) }
            }
        }
    }
}
