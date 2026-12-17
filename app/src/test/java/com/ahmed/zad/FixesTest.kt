package com.ahmed.zad

import org.junit.Assert.*
import org.junit.Test

class FixesTest {
    @Test fun hugeAmountIsValidationErrorNotCrash() {
        try {
            evaluateToPiasters("99999999999999999999")
            fail("expected EvalException")
        } catch (e: EvalException) {
            // expected
        }
    }

    @Test fun formatMoneyHandlesLongMinValue() {
        assertEquals("-٩٢٢٣٣٧٢٠٣٦٨٥٤٧٧٥٨٫٠٨ ج.م", formatMoney(Long.MIN_VALUE))
        assertEquals("١٫٠٥ ج.م", formatMoney(105))
        assertEquals("-٠٫٥٠ ج.م", formatMoney(-50))
    }

    @Test fun arabicMoneyAndGregorianDatesKeepNumbersAndInputStable() {
        assertEquals("٢٩/٠٢/٢٠٢٨", formatLedgerDate(java.time.LocalDate.of(2028, 2, 29)))
        assertTrue(containsMoney(12345, "123.45"))
        assertTrue(containsMoney(12345, "١٢٣٫٤٥"))
        assertEquals(123450L, evaluateToPiasters("١٬٢٣٤٫٥٠").first)
        assertEquals(123450L, evaluateToPiasters("۱۲۳۴٫۵۰").first)
        assertEquals(123450L, evaluateToPiasters("1,234.50").first)
    }

    @Test fun smsAmountIgnoresDatesAndBalance() {
        val r = SmsReceiver()
        assertEquals(15050L, r.extractAmountPiasters("تم خصم 150.50 جنيه من حسابك 1234 بتاريخ 12/05/2026 10:30"))
        assertEquals(5000L, r.extractAmountPiasters("Purchase on 2026-05-12 14:30 card 4321 EGP 50.00. Balance EGP 900.00"))
        assertNull(r.extractAmountPiasters("تم السحب من الحساب 123456 بتاريخ 12-05-2026"))
    }

    @Test fun smsAmountSeparatorsAndArabicDigits() {
        val r = SmsReceiver()
        assertEquals(125050L, r.extractAmountPiasters("تم خصم مبلغ 1,250.50 جنيه من بطاقتك"))
        assertEquals(125050L, r.extractAmountPiasters("تم خصم مبلغ ١٬٢٥٠٫٥٠ جنيه من بطاقتك"))
        assertEquals(12000L, r.extractAmountPiasters("تم شراء بمبلغ ١٢٠ ج.م"))
        assertEquals(123450L, r.extractAmountPiasters("Purchase EGP 1,234.5 at Store"))
        assertEquals(5000L, r.extractAmountPiasters("debit LE 50 card 1234"))
    }

    @Test fun smsAmountWrongAmountCases() {
        val r = SmsReceiver()
        // balance figure must not be taken as the charge
        assertEquals(12000L, r.extractAmountPiasters("رصيدك المتاح 5000 جنيه تم خصم 120 جنيه"))
        // no marked amount: ignored
        assertNull(r.extractAmountPiasters("Card 1234 charged on 12/05/2026 14:30"))
        assertNull(r.extractAmountPiasters("code 482913 withdrawn"))
        // too large for Long: ignored, not a crash
        assertNull(r.extractAmountPiasters("EGP 99999999999999999999"))
    }

    @Test fun smsBalanceClauseHandling() {
        val r = SmsReceiver()
        assertEquals(12000L, r.extractAmountPiasters("Your available account balance is 5000 EGP ... 120 EGP deducted"))
        assertEquals(12000L, r.extractAmountPiasters("Available balance is 5000 EGP. 120 EGP has been deducted from your card"))
        assertEquals(12000L, r.extractAmountPiasters("balance 5000 EGP debited 120 EGP"))
        assertEquals(12000L, r.extractAmountPiasters("تم خصم 120 جنيه، رصيدك الحالي 5000 جنيه"))
        assertNull(r.extractAmountPiasters("Your available balance is 5000 EGP"))
    }

    @Test fun smsBalanceAfterNumberAndPayChargeWords() {
        val r = SmsReceiver()
        assertEquals(12000L, r.extractAmountPiasters("EGP 5000 is your available balance. EGP 120 was charged"))
        assertEquals(12000L, r.extractAmountPiasters("5000 EGP is your balance, you paid 120 EGP"))
        assertEquals(12000L, r.extractAmountPiasters("balance EGP 5000, payment of EGP 120 done"))
        assertNull(r.extractAmountPiasters("5000 EGP is your balance"))
    }

    @Test fun smsPaidAfterBalanceWord() {
        val r = SmsReceiver()
        assertEquals(12000L, r.extractAmountPiasters("balance EGP 5000, you paid 120 EGP"))
        assertEquals(12000L, r.extractAmountPiasters("balance 5000 EGP you paid 120 EGP"))
        assertEquals(12000L, r.extractAmountPiasters("available balance 5000 EGP charged 120 EGP"))
    }
}
