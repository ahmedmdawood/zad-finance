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
        assertEquals("-92233720368547758.08 ج.م", formatMoney(Long.MIN_VALUE))
        assertEquals("1.05 ج.م", formatMoney(105))
        assertEquals("-0.50 ج.م", formatMoney(-50))
    }

    @Test fun smsAmountIgnoresDatesAndBalance() {
        val r = SmsReceiver()
        assertEquals(15050L, r.extractAmountPiasters("تم خصم 150.50 جنيه من حسابك 1234 بتاريخ 12/05/2026 10:30"))
        assertEquals(5000L, r.extractAmountPiasters("Purchase on 2026-05-12 14:30 card 4321 EGP 50.00. Balance EGP 900.00"))
        assertNull(r.extractAmountPiasters("تم السحب من الحساب 123456 بتاريخ 12-05-2026"))
    }
}
