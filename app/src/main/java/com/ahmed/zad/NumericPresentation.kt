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

internal fun containsMoney(piasters: Long, query: String): Boolean =
    latinDigits(formatMoney(piasters)).contains(latinDigits(query).trim())
