package com.ahmed.zad

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class WhatsNewTab(val label: String) {
    ADDED("اللي اتضاف"),
    FIXED("اللي اتصلح"),
    SOON("اللي جاي"),
}

/** The redesigned release screen: cards, three tabs, a timeline, real counts and one personal line. */
@Composable
fun WhatsNewScreen(vm: MainViewModel) {
    var tab by remember { mutableStateOf(WhatsNewTab.ADDED) }
    val (added, fixed, releases) = remember { releaseCounts() }
    val gold = GoldColor

    val items = when (tab) {
        WhatsNewTab.ADDED -> zadReleases.flatMap { release -> release.items.filter { it.kind == ReleaseKind.ADDED }.map { release to it } }
        WhatsNewTab.FIXED -> zadReleases.flatMap { release -> release.items.filter { it.kind == ReleaseKind.FIXED }.map { release to it } }
        WhatsNewTab.SOON -> zadComing.map { zadReleases.first() to it }
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("الجديد في زاد", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.closeOverlay() }) { Text("رجوع") }
            }
            Text(
                "${arabicDigits(added.toString())} ميزة و${arabicDigits(fixed.toString())} تصليح في " +
                    "${arabicDigits(releases.toString())} إصدارات.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item {
            // Timeline: oldest release on the right, newest on the left, so it reads like time passing.
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                zadReleases.reversed().forEach { release ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        Box(
                            Modifier.size(8.dp)
                                .background(
                                    if (release == zadReleases.first()) gold else MaterialTheme.colorScheme.surfaceVariant,
                                    RoundedCornerShape(4.dp),
                                ),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(release.version, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WhatsNewTab.entries.forEach { entry ->
                    val selected = entry == tab
                    Box(
                        Modifier.weight(1f)
                            .background(
                                if (selected) gold.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(10.dp),
                            )
                            .border(
                                1.dp,
                                if (selected) gold else MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(10.dp),
                            )
                            .clickable { tab = entry }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            entry.label, fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) gold else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        items(items.size) { index ->
            val (release, item) = items[index]
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(34.dp)
                                .background(gold.copy(alpha = 0.14f), RoundedCornerShape(9.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(item.icon), contentDescription = null,
                                tint = gold, modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.size(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                release.version, fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        item.target?.let { target ->
                            TextButton(onClick = {
                                when (target) {
                                    is ReleaseTarget.Screen -> { vm.openOverlay(target.overlay) }
                                    is ReleaseTarget.Tab -> { vm.closeOverlay(); vm.setTab(target.tab) }
                                }
                            }) { Text("جرّبه", fontSize = 12.sp, color = gold) }
                        }
                    }
                    Text(item.line, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            // The personal line, quiet, with a drawn heart beside it.
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp)
                    .background(gold.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    ZAD_PERSONAL_LINE, fontSize = 13.sp, lineHeight = 20.sp,
                    textAlign = TextAlign.Start, modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(8.dp))
                Icon(
                    painterResource(R.drawable.ic_heart), contentDescription = null,
                    tint = gold, modifier = Modifier.size(18.dp),
                )
            }
        }

        item { Spacer(Modifier.height(18.dp)) }
    }
}
