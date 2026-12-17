package com.basistheory.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardReadingTest {
    private fun read(vararg lines: String): Reading? {
        val gate = Agreement()
        gate.observe(lines.toList(), 0)
        return gate.observe(lines.toList(), 500)
    }

    private fun readFrames(vararg frames: List<String>): Reading? {
        val gate = Agreement()
        var result: Reading? = null
        frames.forEachIndexed { index, frame -> gate.observe(frame, index * 500L)?.let { result = it } }
        return result
    }

    private val amex = "3782 822463 10005"

    @Test fun labeledCodeReplacesALooseValueReadEarlier() {
        val loose = listOf(amex, "1232")
        val labeled = listOf(amex, "EXP 12/32", "CID 4321")
        val result = readFrames(loose, loose, labeled, labeled)
        assertEquals("1232", result?.expiry)
        assertEquals("4321", result?.code)
    }

    @Test fun looseValueThatIsTheExpiryIsNotKeptAsCode() {
        val loose = listOf(amex, "1232")
        val labeled = listOf(amex, "EXP 12/32")
        val result = readFrames(loose, loose, labeled, labeled)
        assertEquals("1232", result?.expiry)
        assertNull(result?.code)
    }

    @Test fun looseValueNeverReplacesALabeledCode() {
        val labeled = listOf(amex, "CID 4321", "EXP 12/32")
        val loose = listOf(amex, "5678", "EXP 12/32")
        val result = readFrames(labeled, labeled, loose, loose)
        assertEquals("4321", result?.code)
    }

    @Test fun twoLabeledCodesThatDisagreeLeaveTheCodeEmpty() {
        val first = listOf(amex, "CID 4321", "EXP 12/32")
        val second = listOf(amex, "CID 5678", "EXP 12/32")
        val result = readFrames(first, first, second, second, first, first)
        assertEquals("1232", result?.expiry)
        assertNull(result?.code)
    }

    @Test fun labeledExpiryReplacesALooseDateReadEarlier() {
        val loose = listOf("4242 4242 4242 4242", "01/35")
        val labeled = listOf("4242 4242 4242 4242", "VALID THRU 12/32")
        assertEquals("1232", readFrames(loose, loose, labeled, labeled)?.expiry)
    }

    @Test fun labeledCodeWinsOverALooseValueInTheSameFrame() {
        val result = read(amex, "9876", "CID 4321", "12/32")
        assertEquals("4321", result?.code)
    }

    @Test fun neverReadsAStartDateAsExpiry() {
        assertNull(read("4242 4242 4242 4242", "VALID FROM 01/35")?.expiry)
        assertNull(read("4242 4242 4242 4242", "VALID FROM", "01/35")?.expiry)
        assertNull(read("4242 4242 4242 4242", "MEMBER SINCE", "01/35")?.expiry)
    }

    @Test fun leavesAnUnlabeledDateUnreadWhenAStartLabelIsSeparate() {
        assertNull(read("4242 4242 4242 4242", "01/35", "VALID FROM")?.expiry)
    }

    @Test fun startDateRecognizedLaterRemovesItFromTheExpiry() {
        val loose = listOf("4242 4242 4242 4242", "01/35")
        val start = listOf("4242 4242 4242 4242", "VALID FROM 01/35", "CVV 123")
        val result = readFrames(loose, loose, start, start)
        assertNull(result?.expiry)
        assertEquals("123", result?.code)
    }

    @Test fun startDateOnItsOwnRowRecognizedLaterRemovesItFromTheExpiry() {
        val loose = listOf("4242 4242 4242 4242", "01/35")
        val start = listOf("4242 4242 4242 4242", "VALID FROM", "01/35")
        assertNull(readFrames(loose, loose, start, start)?.expiry)
    }

    @Test fun labeledExpiryReplacesAStartDateReadEarlier() {
        val loose = listOf("4242 4242 4242 4242", "01/35")
        val both = listOf("4242 4242 4242 4242", "VALID FROM 01/35", "VALID THRU 12/32")
        assertEquals("1232", readFrames(loose, loose, both, both)?.expiry)
    }

    @Test fun looseValueThatIsAPastStartDateIsNotKeptAsCode() {
        val loose = listOf(amex, "0124")
        val printed = listOf(amex, "VALID FROM 01/24", "EXP 12/32")
        val result = readFrames(loose, loose, printed, printed)
        assertEquals("1232", result?.expiry)
        assertNull(result?.code)
    }

    @Test fun looseValueThatIsAnyPrintedDateIsNotReadAsCode() {
        val result = read(amex, "0124", "MEMBER SINCE", "01/24", "EXP 12/32")
        assertEquals("1232", result?.expiry)
        assertNull(result?.code)
    }

    @Test fun labeledCodeIsKeptEvenWhenItMatchesAPrintedDate() {
        val result = read(amex, "CID 0124", "VALID FROM 01/24", "EXP 12/32")
        assertEquals("0124", result?.code)
    }

    @Test fun looseCodeThatMatchesNoPrintedDateIsStillRead() {
        val result = read(amex, "4321", "VALID FROM 01/24", "EXP 12/32")
        assertEquals("1232", result?.expiry)
        assertEquals("4321", result?.code)
    }

    @Test fun labeledCodeSeenOnceWithholdsALooseCodeReadEarlier() {
        val loose = listOf(amex, "9876")
        val result = readFrames(loose, loose, listOf(amex, "EXP 12/32"), listOf(amex, "EXP 12/32", "CID 4321"))
        assertEquals("1232", result?.expiry)
        assertNull(result?.code)
    }

    @Test fun labeledCodeFillsOnceItIsConfirmed() {
        val loose = listOf(amex, "9876")
        val labeled = listOf(amex, "EXP 12/32", "CID 4321")
        assertEquals("4321", readFrames(loose, loose, labeled, labeled)?.code)
    }

    @Test fun outrankedLooseCodeCannotSettleAgain() {
        val loose = listOf(amex, "9876")
        val labeled = listOf(amex, "EXP 12/32", "CID 4321")
        assertNull(readFrames(loose, loose, labeled, loose, loose)?.code)
    }

    @Test fun labeledCodeSeenOnceBlocksALooseCodeConfirmedLater() {
        val loose = listOf("4242424242424242", "12/32", "781")
        val labeled = listOf("4242424242424242", "12/32", "CVV", "424", "781")
        val result = readFrames(loose, labeled, loose, loose)
        assertEquals("1232", result?.expiry)
        assertNull(result?.code)
    }

    @Test fun codeBelowALoneLabelKeepsTheLabelPrefixRule() {
        val split = listOf("4242424242424242", "12/32", "CVV", "4242 424", "781")
        val result = readFrames(split, split)
        assertEquals("1232", result?.expiry)
        assertEquals("424", result?.code)
    }

    @Test fun unreadableLabeledCodeLeavesTheCodeEmpty() {
        val result = read("4242424242424242", "12/32", "CVV", "42", "781")
        assertEquals("1232", result?.expiry)
        assertNull(result?.code)
    }

    @Test fun codeLabelWithAnUnreadableValueLeavesTheCodeEmpty() {
        assertNull(read("4242424242424242", "12/32", "CVV 4X1", "781")?.code)
    }

    @Test fun looseCodeThatMatchesTheLabeledReadStillFills() {
        val labeled = listOf("4242424242424242", "12/32", "CVV 737")
        val loose = listOf("4242424242424242", "12/32", "737")
        assertEquals("737", readFrames(labeled, loose, loose)?.code)
    }

    @Test fun labeledExpirySeenOnceWithholdsALooseDateReadEarlier() {
        val loose = listOf("4242 4242 4242 4242", "11/31")
        assertNull(readFrames(loose, loose, listOf("4242 4242 4242 4242", "EXP 12/32"))?.expiry)
    }

    @Test fun valueOnTheRowAfterALoneCodeLabelIsLabeled() {
        assertEquals("4321", read(amex, "CID", "4321", "9876", "EXP 12/32")?.code)
    }

    @Test fun codeOnTheRowAfterALoneLabelReplacesALooseCodeReadEarlier() {
        val loose = listOf(amex, "9876")
        val split = listOf(amex, "CID", "4321")
        assertEquals("4321", readFrames(loose, loose, split, split)?.code)
    }

    @Test fun readsTheExpiryNextToAStartDate() {
        val result = read("4242 4242 4242 4242", "VALID FROM", "01/35", "VALID THRU", "12/32")
        assertEquals("1232", result?.expiry)
    }

    @Test fun readsAllFields() {
        val result = read("4242 4242 4242 4242", "VALID THRU", "12/32", "CVV", "123")
        assertEquals("4242424242424242", result?.number)
        assertEquals("1232", result?.expiry)
        assertEquals("123", result?.code)
        assertEquals(listOf("number", "expiry", "cvc"), result?.fields)
    }

    @Test fun ignoresDetailsWithoutNumber() {
        assertNull(read("VALID THRU", "12/32", "CVV", "123"))
    }

    @Test fun readsNineteenDigitVisa() {
        assertEquals("4242424242424242428", read("4242 4242 4242 4242 428")?.number)
    }

    @Test fun wrappedLongNumberIsNotReadAsShorterNumberAndCode() {
        assertNull(read("4242 4242 4242 4242", "428", "12/34"))
    }

    @Test fun readsExpiryWhoseLabelIsOnItsOwnRowAsExpiryNotCode() {
        val result = read("3782 822463 10005", "EXP", "1232")
        assertEquals("1232", result?.expiry)
        assertNull(result?.code)
    }

    @Test fun readsVisaExpiryWhoseLabelIsOnItsOwnRow() {
        val result = read("4242 4242 4242 4242", "VALID THRU", "1232", "CVV", "123")
        assertEquals("1232", result?.expiry)
        assertEquals("123", result?.code)
    }

    @Test fun readsLabeledCodeAfterExpiryWhoseLabelIsOnItsOwnRow() {
        val result = read("3782 822463 10005", "EXP", "1232", "CID", "4321")
        assertEquals("1232", result?.expiry)
        assertEquals("4321", result?.code)
    }

    @Test fun readsLabeledCodeBetweenALoneExpiryLabelAndItsValueWithoutTakingTheValueAsCode() {
        val result = read("3782 822463 10005", "EXP", "CID 4321", "1232")
        assertEquals("4321", result?.code)
        assertNull(result?.expiry)
    }

    @Test fun leavesLooseFourDigitsUnreadWhenAnExpiryLabelHasNoDate() {
        val result = read("3782 822463 10005", "1234", "VALID THRU")
        assertEquals("378282246310005", result?.number)
        assertNull(result?.expiry)
        assertNull(result?.code)
    }

    @Test fun readsLooseAmexCodeWhenTheLabeledExpiryIsFound() {
        val result = read("1234", "3782 822463 10005", "VALID THRU", "12/32")
        assertEquals("1232", result?.expiry)
        assertEquals("1234", result?.code)
    }

    @Test fun neverReadsAnInvalidDateAfterADateLabelAsCode() {
        val result = read("3782 822463 10005", "EXP", "1399")
        assertEquals("378282246310005", result?.number)
        assertNull(result?.expiry)
        assertNull(result?.code)
    }

    @Test fun rejectsLengthInvalidForBrand() {
        assertNull(read("4242 4242 4242 4242 6"))
    }

    @Test fun readsAmexFourDigitCode() {
        val result = read("3782 822463 10005", "CID", "1234", "09/31")
        assertEquals("378282246310005", result?.number)
        assertEquals("0931", result?.expiry)
        assertEquals("1234", result?.code)
    }

    @Test fun ignoresThreeDigitCodeOnAmex() {
        val result = read("3782 822463 10005", "123")
        assertEquals("378282246310005", result?.number)
        assertNull(result?.code)
    }

    @Test fun joinsWrappedNumber() {
        assertEquals("5555555555554444", read("5555 5555", "5555 4444")?.number)
    }

    @Test fun skipsPastDateAndReadsFourDigitYear() {
        val result = read("6011 1111 1111 1117", "VALID FROM", "01/24", "EXP", "11/2030")
        assertEquals("1130", result?.expiry)
    }

    @Test fun takesSingleUnlabeledStrayAsCode() {
        assertEquals("781", read("4242 4242 4242 4242", "12/32", "781")?.code)
    }

    @Test fun leavesCodeEmptyWhenTwoCandidates() {
        val result = read("4242 4242 4242 4242", "12/32", "781", "359")
        assertEquals("1232", result?.expiry)
        assertNull(result?.code)
    }

    @Test fun readsNothingWithTwoCards() {
        assertNull(read("4242 4242 4242 4242", "5555 5555 5555 4444", "12/32"))
    }

    @Test fun reportsNumberOnly() {
        assertEquals(listOf("number"), read("4242 4242 4242 4242")?.fields)
    }

    @Test fun reportsNumberAndCodeWithoutExpiry() {
        assertEquals(listOf("number", "cvc"), read("4242 4242 4242 4242", "CVV", "123")?.fields)
    }

    @Test fun reportsNumberAndExpiryWithoutCode() {
        assertEquals(listOf("number", "expiry"), read("4242 4242 4242 4242", "VALID THRU", "12/32")?.fields)
    }
}
