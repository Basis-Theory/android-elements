package com.basistheory.scan

import org.junit.Assert.*
import org.junit.Test

class AgreementTest {
    private val visa = "4242424242424242"
    private val mastercard = "5555555555554444"

    @Test fun requiresConsecutiveReads() {
        val gate = Agreement()
        assertNull(gate.accept(visa, "12/32"))
        assertNull(gate.accept("4242424242424243", "12/32"))
        assertNull(gate.accept(visa, "12/32"))
        val read = gate.accept(visa, "12/2032")
        assertEquals(visa, read?.number)
        assertEquals("1232", read?.expiry)
    }

    @Test fun changingCardsRestartsAgreement() {
        val gate = Agreement()
        assertNull(gate.accept(visa, "04/31"))
        assertNull(gate.accept(mastercard, "12/32"))
        val read = gate.accept(mastercard, "04/31")
        assertEquals(mastercard, read?.number)
        assertNull(read?.expiry)
    }

    @Test fun noGuessingDates() {
        for (date in listOf("13/32", "01/20", "123", "12/32 123", "12/32 01/33")) {
            val gate = Agreement()
            gate.accept(visa, date)
            val read = gate.accept(visa, date)
            assertNotNull(read)
            assertNull(read?.expiry)
        }
    }
}
