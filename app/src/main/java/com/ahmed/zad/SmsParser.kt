package com.ahmed.zad

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Optional offline bank-SMS parsing. When the user enables it and grants the
 * SMS permission, a debit message (خصم / سحب / شراء / دفع + amount) records an
 * expense automatically to the account the user picked in Settings.
 * Nothing leaves the device.
 */
class SmsReceiver : BroadcastReceiver() {

    private val debitKeywords = listOf("خصم", "سحب", "شراء", "دفع", "تم خصم", "debit", "purchase", "withdrawn")

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val prefs = ZadPrefs(context)
        if (!prefs.smsParsingEnabled) return
        val accountId = prefs.smsDefaultAccountId
        if (accountId <= 0) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val body = messages.joinToString("") { it.messageBody ?: "" }
        val lower = body.lowercase()
        if (debitKeywords.none { lower.contains(it) }) return

        val piasters = extractAmountPiasters(body) ?: return
        if (piasters <= 0) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = ZadDatabase.get(context).dao()
                val accounts = dao.accountsFlow().first()
                if (accounts.none { it.id == accountId }) return@launch
                dao.insertTransaction(
                    TransactionEntity(
                        type = "EXPENSE",
                        amountPiasters = piasters,
                        accountId = accountId,
                        category = "أخرى",
                        note = "من رسالة بنك SMS",
                    )
                )
            } finally {
                pending.finish()
            }
        }
    }

    private fun normalizeDigits(text: String): String = buildString {
        for (c in text) {
            when (c) {
                in '٠'..'٩' -> append('0' + (c - '٠'))
                in '۰'..'۹' -> append('0' + (c - '۰'))
                '٫' -> append('.')
                '٬' -> append(',')
                else -> append(c)
            }
        }
    }

    /**
     * The amount tied to a currency or amount marker (EGP, LE, ج.م, جنيه, مبلغ, amount).
     * Dates, times, card digits and balances are never picked up by position alone;
     * a message with no marked amount is ignored rather than guessed.
     */
    private val currencyPattern = "(?:egp|l\\.?e\\.?|ج\\.?\\s?م\\.?|جنيه|جنية)"
    // After the figure, a linking verb then a balance word: "5000 EGP is your available balance".
    private val balanceAfter = Regex(
        "^\\s*(?:$currencyPattern)?[\\s:)-]*(?:is|was|are|as|هو|هي)\\s+" +
            "(?:(?:your|the|current|available|remaining|account|avail|الحالي)\\s+)*" +
            "(?:balance|available|remaining|رصيد|متاح)"
    )
    private val clauseBreak = Regex("[\\n;؛!?؟]|\\.{2,}|\\.\\s|،|,\\s")
    private val balanceWords = listOf("رصيد", "متاح", "balance", "available", "avail", "limit")
    private val debitWords = listOf("خصم", "سحب", "شراء", "دفع", "debit", "purchase", "withdraw", "deduct", "charge", "charged", "pay", "paid")

    private fun isBalanceFigure(text: String, start: Int, end: Int): Boolean {
        val rest = text.substring(end)
        val clauseEnd = clauseBreak.find(rest)?.range?.first ?: rest.length
        if (balanceAfter.containsMatchIn(rest.substring(0, clauseEnd))) return true
        val before = text.substring(0, start)
        val clauseStart = clauseBreak.findAll(before).lastOrNull()?.range?.last?.plus(1) ?: 0
        val prefix = before.substring(clauseStart)
        val lastBalance = balanceWords.maxOf { prefix.lastIndexOf(it) }
        if (lastBalance < 0) return false
        val afterBalance = prefix.substring(lastBalance)
        return debitWords.none { afterBalance.contains(it) }
    }

    fun extractAmountPiasters(text: String): Long? {
        val normalized = normalizeDigits(text).lowercase()
        val num = "(\\d{1,3}(?:,\\d{3})+|\\d+)(\\.\\d{1,2})?"
        val currency = currencyPattern
        val patterns = listOf(
            Regex("(?:مبلغ|بمبلغ|amount|amt)\\s*:?\\s*(?:$currency)?\\s*$num"),
            Regex("(?<![\\p{L}\\d])$currency\\s*:?\\s*$num"),
            Regex("(?<![\\d.,:/-])$num\\s*(?:$currency)(?![\\p{L}])"),
        )
        for (re in patterns) {
            // Skip figures that describe a balance or limit rather than the charge itself:
            // a balance word earlier in the same clause, with no debit word after it.
            val m = re.findAll(normalized).firstOrNull { hit -> !isBalanceFigure(normalized, hit.range.first, hit.range.last + 1) }
                ?: continue
            val value = (m.groupValues[1] + m.groupValues[2]).replace(",", "")
            return try {
                java.math.BigDecimal(value).movePointRight(2)
                    .setScale(0, java.math.RoundingMode.HALF_UP).longValueExact()
            } catch (e: ArithmeticException) {
                null
            } catch (e: NumberFormatException) {
                null
            }
        }
        return null
    }

    fun extractAmount(text: String): Double? = extractAmountPiasters(text)?.let { it / 100.0 }
}
