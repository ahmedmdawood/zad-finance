package com.ahmed.zad

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val SecretBlack = Color(0xFF07070A)
private val SecretRed = Color(0xFFC62828)
private val SecretGold = GoldColor

/** The settings page: black, gold numbers, and a drawn lock on everything not found yet. */
@Composable
fun SecretsScreen(vm: MainViewModel) {
    val found by vm.foundSecrets.collectAsState()
    val hintsLeft by vm.hintsLeft.collectAsState()
    val unlocked by vm.secretsUnlocked.collectAsState()
    var hint by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().background(SecretBlack)) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(top = 14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "أسرار زاد", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            color = SecretGold, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { vm.closeOverlay() }) { Text("رجوع", color = SecretGold) }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (!unlocked) {
                        Text(
                            "الأسرار لسه مقفولة. فيه جملة واحدة لو اتكتبت في بحث السجل بتفتح الخمسين.",
                            fontSize = 13.sp, color = Color.White.copy(alpha = 0.75f),
                        )
                        Spacer(Modifier.height(12.dp))
                    } else {
                        Text(
                            "لقيت ${arabicDigits(found.size.toString())} من ${arabicDigits(SECRET_TOTAL.toString())}",
                            fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = SecretGold,
                        )
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { found.size / SECRET_TOTAL.toFloat() },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                            color = SecretGold,
                            trackColor = Color.White.copy(alpha = 0.12f),
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = { hint = vm.takeSecretHint() },
                                enabled = hintsLeft > 0 && found.size < SECRET_TOTAL,
                                colors = ButtonDefaults.buttonColors(containerColor = SecretGold, contentColor = SecretBlack),
                            ) { Text("تلميح", fontWeight = FontWeight.Bold) }
                            Spacer(Modifier.padding(horizontal = 6.dp))
                            Text(
                                when {
                                    found.size >= SECRET_TOTAL -> "لقيت كل الأسرار"
                                    hintsLeft <= 0 -> "خلصت التلميحات"
                                    else -> "فاضل ${arabicDigits(hintsLeft.toString())} تلميح من ${arabicDigits(SECRET_HINTS_TOTAL.toString())}"
                                },
                                fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f),
                            )
                        }
                        hint?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(it, fontSize = 13.sp, color = Color.White.copy(alpha = 0.9f))
                        }
                        if (found.size >= SECRET_TOTAL) {
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { vm.openOverlay(Overlay.Gifts) },
                                colors = ButtonDefaults.buttonColors(containerColor = SecretGold, contentColor = SecretBlack),
                            ) { Text("هدايا الخمسين", fontWeight = FontWeight.Bold) }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
            items(zadSecrets, key = { it.id }) { secret ->
                val isFound = secret.id in found
                Column(
                    Modifier
                        .aspectRatio(0.8f)
                        .background(
                            if (isFound) SecretGold.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
                            RoundedCornerShape(10.dp),
                        )
                        .border(
                            width = 1.dp,
                            color = if (isFound) SecretGold.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(10.dp),
                        )
                        .padding(5.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (isFound) {
                        Text(
                            arabicDigits(secret.id.toString()), fontSize = 9.sp,
                            color = SecretGold.copy(alpha = 0.75f),
                        )
                        Text(
                            secret.title, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = SecretGold,
                        )
                    } else {
                        Icon(
                            painterResource(R.drawable.ic_lock_closed), contentDescription = "مقفول",
                            tint = Color.White.copy(alpha = 0.35f), modifier = Modifier.size(14.dp),
                        )
                        Text(
                            arabicDigits(secret.id.toString()), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.5f),
                        )
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(16.dp)) }
        }
    }
}

/**
 * Three beats, no sound: a red warning, a lock cracking while the text types itself, then the
 * congratulation with one button. Vectors and Compose animation only.
 */
@Composable
fun SecretActivationOverlay(onDone: () -> Unit) {
    var stage by remember { mutableStateOf(0) }
    val haptics = LocalHapticFeedback.current
    val flash by rememberInfiniteTransition(label = "warnFlash").animateFloat(
        initialValue = 0.05f, targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(320), RepeatMode.Reverse), label = "warnAlpha",
    )
    val shake by rememberInfiniteTransition(label = "warnShake").animateFloat(
        initialValue = -2.5f, targetValue = 2.5f,
        animationSpec = infiniteRepeatable(tween(70), RepeatMode.Reverse), label = "warnShift",
    )
    val decrypt by animateFloatAsState(
        targetValue = if (stage >= 1) 1f else 0f,
        animationSpec = tween(2500), label = "decrypt",
    )
    val scan by rememberInfiniteTransition(label = "scan").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Restart), label = "scanLine",
    )
    var whiteFlash by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
        delay(1500)
        stage = 1
        delay(2600)
        runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
        stage = 2
    }

    Box(Modifier.fillMaxSize().background(SecretBlack)) {
        when (stage) {
            0 -> {
                Canvas(Modifier.fillMaxSize()) {
                    val stripe = 26f
                    var x = -size.height
                    while (x < size.width + size.height) {
                        drawLine(
                            SecretRed.copy(alpha = 0.35f),
                            Offset(x, 0f), Offset(x + size.height, size.height),
                            strokeWidth = 10f,
                        )
                        x += stripe * 2
                    }
                    drawRect(SecretRed.copy(alpha = flash), size = size)
                    drawRect(SecretRed, topLeft = Offset(0f, 0f), size = Size(size.width, 46f))
                    drawRect(SecretRed, topLeft = Offset(0f, size.height - 46f), size = Size(size.width, 46f))
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.fillMaxWidth(0.92f).height(190.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(18.dp)),
                    )
                }
                Column(
                    Modifier.fillMaxSize().padding(24.dp).graphicsLayer { translationX = shake },
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "منطقة ممنوع الدخول", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold,
                        color = Color.White, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "اللي جاي مش جزء من التطبيق", fontSize = 14.sp,
                        color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center,
                    )
                }
            }
            1 -> {
                val percent = (decrypt * 100).toInt()
                val label = "جاري فك التشفير…"
                val typed = label.take((decrypt * label.length).toInt().coerceIn(0, label.length))
                val cracked = decrypt > 0.55f
                Box(Modifier.fillMaxSize()) {
                    Canvas(Modifier.fillMaxSize()) {
                        val y = scan * size.height
                        drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, y), Offset(size.width, y), strokeWidth = 2f)
                    }
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
                            Icon(
                                painterResource(if (cracked) R.drawable.ic_lock_open else R.drawable.ic_lock_closed),
                                contentDescription = null,
                                tint = if (cracked) SecretGold else Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(64.dp).graphicsLayer {
                                    val progress = if (cracked) (decrypt - 0.55f) / 0.45f else 0f
                                    translationY = -6f * progress
                                    alpha = if (cracked) 1f - progress * 0.25f else 1f
                                },
                            )
                            if (cracked) {
                                val crackProgress = ((decrypt - 0.55f) / 0.45f).coerceIn(0f, 1f)
                                Canvas(Modifier.size(120.dp)) {
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val points = listOf(
                                        Offset(cx - 14f, cy - 24f) to Offset(cx + 2f, cy - 4f),
                                        Offset(cx + 2f, cy - 4f) to Offset(cx - 5f, cy + 7f),
                                        Offset(cx - 5f, cy + 7f) to Offset(cx + 8f, cy + 24f),
                                    )
                                    points.forEachIndexed { index, (from, to) ->
                                        val visible = ((crackProgress * 3f) - index).coerceIn(0f, 1f)
                                        if (visible > 0f) {
                                            drawLine(
                                                SecretGold.copy(alpha = 0.9f),
                                                from,
                                                Offset(from.x + (to.x - from.x) * visible, from.y + (to.y - from.y) * visible),
                                                strokeWidth = 2f,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(typed, fontSize = 16.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${arabicDigits(percent.toString())}٪", fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold, color = SecretGold,
                            style = androidx.compose.ui.text.TextStyle(
                                textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                            ),
                        )
                    }
                }
            }
            else -> {
                if (whiteFlash) {
                    Box(Modifier.fillMaxSize().background(Color.White))
                    LaunchedEffect(Unit) { delay(220); onDone() }
                } else {
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "مبروك", fontSize = 44.sp, fontWeight = FontWeight.ExtraBold,
                            color = SecretGold,
                            modifier = Modifier.graphicsLayer {
                                shadowElevation = 18f
                                ambientShadowColor = SecretGold
                                spotShadowColor = SecretGold
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("اتفعّل سيستم الأسرار", fontSize = 18.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "${arabicDigits(SECRET_TOTAL.toString())} سر مستخبي في البرنامج. ابدأ تدوّر.",
                            fontSize = 13.sp, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(22.dp))
                        Button(
                            onClick = {
                                whiteFlash = true
                                runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SecretGold, contentColor = SecretBlack),
                        ) { Text("ادخل", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                    }
                }
            }
        }
    }
}

/** A quiet line for one secret found inside a screen. */
@Composable
fun SecretFoundBanner(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth()
            .background(SecretGold.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
            .border(1.dp, SecretGold.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_sparkle), contentDescription = null,
                tint = SecretGold, modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.padding(horizontal = 4.dp))
            Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * Counts taps on one element and marks the secret on the nth tap.
 * Each secret counts from a real action the user performs, never from opening a screen.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun secretTaps(vm: MainViewModel, secretId: Int, taps: Int = 3, holdId: Int? = null): Modifier {
    var count by remember { mutableStateOf(0) }
    return Modifier.combinedClickable(
        onClick = {
            count++
            if (count >= taps) { count = 0; vm.markSecretFound(secretId) }
        },
        onLongClick = { holdId?.let { vm.markSecretFound(it) } },
    )
}

/** One long press on an element opens its secret; the press itself is the action. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun secretLongPress(vm: MainViewModel, secretId: Int): Modifier =
    Modifier.combinedClickable(onClick = {}, onLongClick = { vm.markSecretFound(secretId) })

/** One element can carry more than one secret: taps are counted in stages (3 for one, 10 for another). */
@Composable
internal fun secretTapsStages(vm: MainViewModel, stages: List<Pair<Int, Int>>): Modifier {
    var count by remember { mutableStateOf(0) }
    val limit = stages.maxOf { it.first }
    return Modifier.clickable {
        count++
        stages.firstOrNull { it.first == count }?.let { vm.markSecretFound(it.second) }
        if (count >= limit) count = 0
    }
}
