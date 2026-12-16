package com.basistheory.scan

import android.content.Intent
import android.view.WindowManager
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScanFlowTest {
    private fun terminal(text: String) =
        text.startsWith("Scan complete") || text.contains(". Enter the ") || text.contains(". Review the details") ||
            text.startsWith("Scan timed out") || text.startsWith("Scan cancelled") ||
            text.startsWith("Could not read") || text.startsWith("Camera unavailable")

    private fun scan(fixture: String, inline: Boolean = false, unlinkedCvc: Boolean = false, timeoutMs: Long = 40_000): String {
        val intent = Intent(ApplicationProvider.getApplicationContext(), ScanActivity::class.java)
            .putExtra("replayOnly", true)
            .putExtra("scanFixture", fixture)
            .putExtra("inlineScan", inline)
            .putExtra("unlinkedCvc", unlinkedCvc)
        ActivityScenario.launch<ScanActivity>(intent).use { scenario ->
            scenario.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            val end = System.currentTimeMillis() + timeoutMs
            var text = ""
            while (System.currentTimeMillis() < end) {
                scenario.onActivity { text = it.window.decorView.findViewWithTag<TextView>("scanStatus").text.toString() }
                if (terminal(text)) return text
                Thread.sleep(250)
            }
            return text
        }
    }

    @Test fun fullCardFills() {
        assertEquals("Scan complete. Review the details.", scan("full"))
    }

    @Test fun inlineFullCardFills() {
        assertEquals("Scan complete. Review the details.", scan("full", inline = true))
    }

    @Test fun missingCodeEndsPartial() {
        assertEquals("Captured number and expiry date. Enter the security code.", scan("no-cvv"))
    }

    @Test fun missingExpiryEndsPartial() {
        assertEquals("Captured number and security code. Enter the expiry date.", scan("no-expiry"))
    }

    @Test fun numberOnlyEndsPartial() {
        assertEquals("Captured number. Enter the expiry date and security code.", scan("number-only"))
    }

    @Test fun amexFillsWithFourDigitCode() {
        assertEquals("Scan complete. Review the details.", scan("amex"))
    }

    @Test fun amexCodeThatDoesNotFitAnUnlinkedFieldEndsPartial() {
        assertEquals("Captured number and expiry date. Enter the security code.", scan("amex", unlinkedCvc = true))
    }

    @Test fun missingNumberTimesOut() {
        assertEquals("Scan timed out. Try again with better lighting or type the card.", scan("no-number", inline = true))
    }
}
