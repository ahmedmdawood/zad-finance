package com.ahmed.zad

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Convert display text only; database numbers and CSV use standard machine numerals. */
internal fun arabicDigits(text: String) = text.map { char ->
    when (char) {
        in '0'..'9' -> '٠' + (char - '0')
        in '۰'..'۹' -> '٠' + (char - '۰')
        '.' -> '٫'
        else -> char
    }
}.joinToString("")

internal fun latinDigits(text: String) = text.map { char ->
    when (char) {
        in '٠'..'٩' -> '0' + (char - '٠')
        in '۰'..'۹' -> '0' + (char - '۰')
        '٫' -> '.'
        '٬' -> ','
        else -> char
    }
}.joinToString("")

internal fun formatLedgerDate(date: LocalDate): String = arabicDigits(
    "${date.dayOfMonth.toString().padStart(2, '0')}/${date.monthValue.toString().padStart(2, '0')}/${date.year}",
)

internal fun formatLedgerDate(epoch: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    formatLedgerDate(Instant.ofEpochMilli(epoch).atZone(zone).toLocalDate())

/** Build once per search; a word missing from any currency amount cannot match an amount. */
internal fun moneySearchMatcher(query: String): (Long) -> Boolean {
    val normalized = latinDigits(query).trim()
    val possible = "0123456789-. ج.م"
    if (normalized.any { it !in possible }) return { false }
    return { amount -> latinDigits(formatMoney(amount)).contains(normalized) }
}

internal fun containsMoney(piasters: Long, query: String): Boolean = moneySearchMatcher(query)(piasters)

internal fun projectedSpend(amountPiasters: Long, daysInMonth: Int, activeDays: Int): Long? {
    require(activeDays > 0 && daysInMonth > 0)
    val projection = java.math.BigInteger.valueOf(amountPiasters).multiply(java.math.BigInteger.valueOf(daysInMonth.toLong()))
        .divide(java.math.BigInteger.valueOf(activeDays.toLong()))
    return runCatching { projection.longValueExact() }.getOrNull()
}
