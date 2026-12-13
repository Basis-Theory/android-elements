package com.basistheory.scan

import org.junit.Assert.*
import org.junit.Test

class AgreementTest {
    private val visa = "4242424242424242"
    private val mastercard = "5555555555554444"

    @Test fun toleratesMissedFrame() {
        val gate = Agreement()
        assertNull(gate.accept(visa, "12/32"))
        assertNull(gate.accept("4242424242424243", "12/32"))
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
        for (date in listOf("13/32", "01/20", "123", "12/32 01/33")) {
            val gate = Agreement()
            gate.accept(visa, date)
            val read = gate.accept(visa, date)
            assertNotNull(read)
            assertNull(read?.expiry)
        }
    }

    @Test fun wrappedRequiresMatchingNumber() {
        val gate = Agreement()
        val front = listOf("4000 0000", "0000 0002")
        assertNull(gate.observe(front, 0))
        assertNull(gate.observe(front, 2000))
        assertEquals(listOf("number"), gate.observe(front, 2500)?.fields)
        val back = listOf("THRU08/34 123")
        assertNull(gate.observe(back, 3000))
        assertNull(gate.observe(back, 3500))
        assertNull(gate.observe(front + back, 4000))
        val result = gate.observe(front + back, 4500)
        assertEquals("0834", result?.expiry)
        assertEquals("123", result?.code)
    }

    @Test fun codeLengthsAndAmbiguity() {
        val labeled = listOf(visa, "CVV 424")
        val labeledGate = Agreement()
        labeledGate.observe(labeled)
        assertEquals("424", labeledGate.observe(labeled)?.code)
        val amex = listOf("378282246310005", "CID 1234")
        val gate = Agreement()
        gate.observe(amex)
        assertEquals("1234", gate.observe(amex)?.code)
        val ambiguous = listOf(visa, "123", "456")
        val other = Agreement()
        other.observe(ambiguous)
        assertNull(other.observe(ambiguous)?.code)
    }
}
