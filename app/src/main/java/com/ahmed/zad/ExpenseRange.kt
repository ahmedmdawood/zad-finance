package com.ahmed.zad

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** One inclusive window of time, in epoch millis. */
internal data class ExpenseRange(val start: Long, val end: Long)

internal fun ExpenseRange.isEmptyRange(): Boolean = end < start

/** Default face window: the last 30 days, including today. */
internal fun lastDaysRange(days: Int, now: ZonedDateTime = ZonedDateTime.now()): ExpenseRange {
    val today = now.toLocalDate()
    val first = today.minusDays((days - 1).coerceAtLeast(0).toLong())
    return ExpenseRange(
        first.atStartOfDay(now.zone).toInstant().toEpochMilli(),
        today.plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli() - 1,
    )
}

/** A range typed with the end before the start is simply the same window, so nothing silently disappears. */
internal fun normalizeRange(start: Long, end: Long): ExpenseRange =
    if (start <= end) ExpenseRange(start, end) else ExpenseRange(end, start)

/** Expenses only: transfers, income, card purchases and debt moves never count here. */
internal fun rangeExpenseTotal(rows: List<TransactionEntity>, range: ExpenseRange): Long =
    rows.asSequence()
        .filter { it.deletedAt == null && it.type == "EXPENSE" && it.createdAt in range.start..range.end }
        .sumOf { it.amountPiasters }

/** Arabic counts read correctly: one movement, two movements (dual), then the plural forms. */
internal fun expenseCountLabel(count: Int): String = when {
    count == 1 -> "حركة مصروف واحدة"
    count == 2 -> "حركتين مصروف"
    count in 3..10 -> "${arabicDigits(count.toString())} حركات مصروف"
    else -> "${arabicDigits(count.toString())} حركة مصروف"
}

internal fun rangeExpenseCount(rows: List<TransactionEntity>, range: ExpenseRange): Int =
    rows.count { it.deletedAt == null && it.type == "EXPENSE" && it.createdAt in range.start..range.end }

private val rangeDate = DateTimeFormatter.ofPattern("dd/MM/yyyy")

internal fun formatRangeDate(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    arabicDigits(java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().format(rangeDate))

internal fun rangeLabel(range: ExpenseRange, zone: ZoneId = ZoneId.systemDefault()): String =
    "من ${formatRangeDate(range.start, zone)} إلى ${formatRangeDate(range.end, zone)}"

/** Reads dd/MM/yyyy (Arabic-Indic or Latin digits, any of - / . as separator). Null when it is not a real date. */
internal fun parseRangeDate(text: String, zone: ZoneId = ZoneId.systemDefault()): Long? {
    val cleaned = latinDigits(text).trim().replace('\\', '/').replace('-', '/').replace('.', '/')
    val parts = cleaned.split('/').filter { it.isNotBlank() }
    if (parts.size != 3) return null
    val day = parts[0].trim().toIntOrNull() ?: return null
    val month = parts[1].trim().toIntOrNull() ?: return null
    val year = parts[2].trim().toIntOrNull() ?: return null
    val fullYear = if (year in 0..99) 2000 + year else year
    return runCatching {
        LocalDate.of(fullYear, month, day).atStartOfDay(zone).toInstant().toEpochMilli()
    }.getOrNull()
}

internal const val HERO_FACE_COUNT = 3

/** Steps cycle 0 → 1 → 2 → 0 …, one flip per tap. */
internal fun heroFace(step: Int): Int = ((step % HERO_FACE_COUNT) + HERO_FACE_COUNT) % HERO_FACE_COUNT

/**
 * Rest rotation alternates 0°/180°, so the card flips right, then left, then right,
 * while the face underneath cycles through three.
 */
internal fun heroRestRotation(step: Int): Float = (((step % 2) + 2) % 2 * 180).toFloat()
