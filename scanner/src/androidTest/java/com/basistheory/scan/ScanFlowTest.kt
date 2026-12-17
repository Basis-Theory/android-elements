package com.basistheory.scan

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.basistheory.elements.view.CardExpirationDateElement
import com.basistheory.elements.view.CardNumberElement
import com.basistheory.elements.view.CardVerificationCodeElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class ScanFlowTest {
    private data class Outcome(val status: ScanStatus, val fields: List<String>, val codeComplete: Boolean, val numberEmpty: Boolean)

    private val ended = setOf(
        ScanStatus.FILLED, ScanStatus.PARTIAL, ScanStatus.CANCELLED, ScanStatus.DENIED,
        ScanStatus.UNAVAILABLE, ScanStatus.FAILED, ScanStatus.TIMED_OUT,
    )

    @Before
    fun grantCamera() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation
            .executeShellCommand("pm grant ${instrumentation.targetContext.packageName} ${Manifest.permission.CAMERA}")
            .close()
    }

    private fun card(vararg printed: String) = FrameSource { index ->
        if (index >= 9) return@FrameSource null
        val frame = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(frame)
        canvas.drawColor(Color.rgb(42, 39, 82))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.DEFAULT_BOLD
        }
        fun draw(text: String, x: Float, y: Float, size: Float) {
            paint.textSize = size
            canvas.drawText(text, x + index, y, paint)
        }
        draw("TEST CARD", 96f, 94f, 30f)
        if ("number" in printed) {
            draw("4000 0000", 96f, 188f, 52f)
            draw("0000 0002", 96f, 256f, 52f)
        }
        if ("amex" in printed) draw("3782 822463 10005", 96f, 220f, 52f)
        if ("expiry" in printed) {
            draw("VALID", 96f, 302f, 18f)
            draw("THRU", 96f, 324f, 18f)
            draw("08/34", 156f, 320f, 36f)
        }
        if ("cvc" in printed) draw("123", 474f, 320f, 36f)
        if ("cid" in printed) draw("CID 1234", 474f, 320f, 36f)
        draw("REWARDS  XY987654", 96f, 374f, 24f)
        frame
    }

    private fun scan(
        source: FrameSource,
        inline: Boolean = false,
        linkedCode: Boolean = true,
        removePreview: Boolean = false,
    ): Outcome {
        val outcome = AtomicReference<Outcome>()
        val done = CountDownLatch(1)
        val numberField = AtomicReference<CardNumberElement>()
        ActivityScenario.launch(ScanTestActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val number = CardNumberElement(activity).apply { binLookup = false }
                val expiry = CardExpirationDateElement(activity)
                val cvc = CardVerificationCodeElement(activity).apply { if (linkedCode) cardNumberElement = number }
                val form = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                listOf(number, expiry, cvc).forEach { form.addView(it, -1, 160) }
                val slot = if (inline) FrameLayout(activity).also { form.addView(it, -1, 600) } else null
                activity.setContentView(form)
                numberField.set(number)
                val scanner = CardScanner(activity, number, expiry, cvc) { status, names ->
                    if (status == ScanStatus.SCANNING && removePreview) slot?.post { slot.removeAllViews() }
                    if (status in ended) {
                        outcome.set(Outcome(status, names, cvc.isComplete, number.isEmpty))
                        done.countDown()
                    }
                }
                scanner.frameSource = source
                form.postDelayed({ scanner.start(previewIn = slot) }, 500)
            }
            assertTrue("scan did not end", done.await(40, TimeUnit.SECONDS))
            if (removePreview) {
                Thread.sleep(6000)
                scenario.onActivity { outcome.set(outcome.get().copy(numberEmpty = numberField.get().isEmpty)) }
            }
        }
        return outcome.get()
    }

    private inner class Form(activity: ScanTestActivity, parent: LinearLayout, source: FrameSource) {
        val number = CardNumberElement(activity).apply { binLookup = false }
        val expiry = CardExpirationDateElement(activity)
        val cvc = CardVerificationCodeElement(activity).apply { cardNumberElement = number }
        val fields = listOf(number, expiry, cvc)
        val view = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            fields.forEach { addView(it, -1, 160) }
        }
        val done = CountDownLatch(1)
        val status = AtomicReference<ScanStatus>()
        val captured = AtomicReference(emptyList<String>())
        val scanner = CardScanner(activity, number, expiry, cvc) { result, names ->
            if (names.isNotEmpty()) captured.set(names)
            if (result in ended) {
                status.set(result)
                done.countDown()
            }
        }.apply { frameSource = source }

        init {
            parent.addView(view)
        }
    }

    private fun <T> ActivityScenario<ScanTestActivity>.on(action: (ScanTestActivity) -> T): T {
        val result = AtomicReference<T>()
        onActivity { result.set(action(it)) }
        return result.get()
    }

    private fun ActivityScenario<ScanTestActivity>.root(): LinearLayout = on { activity ->
        LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }.also { activity.setContentView(it) }
    }

    private fun ActivityScenario<ScanTestActivity>.scanInto(form: Form, expected: ScanStatus) {
        onActivity { form.view.postDelayed({ form.scanner.start() }, 500) }
        assertTrue("scan did not end", form.done.await(40, TimeUnit.SECONDS))
        assertEquals("captured ${form.captured.get()}", expected, form.status.get())
    }

    private fun ActivityScenario<ScanTestActivity>.screenshotsBlocked(): Boolean =
        on { it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 }

    private fun inActivity(test: (ActivityScenario<ScanTestActivity>) -> Unit) =
        ActivityScenario.launch(ScanTestActivity::class.java).use(test)

    @Test fun scannedCardBlocksScreenshotsUntilItIsCleared() = inActivity { scenario ->
        val root = scenario.root()
        val form = scenario.on { Form(it, root, card("number", "expiry", "cvc")) }
        assertFalse(scenario.screenshotsBlocked())
        scenario.scanInto(form, ScanStatus.FILLED)
        assertTrue("scanned card is shown", scenario.screenshotsBlocked())
        scenario.on { form.cvc.clear() }
        assertTrue("part of the scanned card is still shown", scenario.screenshotsBlocked())
        scenario.on { form.fields.forEach { it.clear() } }
        assertFalse("scanned card was cleared", scenario.screenshotsBlocked())
    }

    @Test fun leavingTheScannedFormRestoresScreenshots() = inActivity { scenario ->
        val root = scenario.root()
        val form = scenario.on { Form(it, root, card("number", "expiry", "cvc")) }
        scenario.scanInto(form, ScanStatus.FILLED)
        scenario.on { it.setContentView(FrameLayout(it)) }
        assertFalse("scanned form left the screen", scenario.screenshotsBlocked())
    }

    @Test fun scanThatReadsNoCardRestoresScreenshots() = inActivity { scenario ->
        val root = scenario.root()
        val form = scenario.on { Form(it, root, card("expiry", "cvc")) }
        scenario.scanInto(form, ScanStatus.TIMED_OUT)
        assertFalse(scenario.screenshotsBlocked())
    }

    @Test fun secureFlagSetByTheAppIsKept() = inActivity { scenario ->
        val root = scenario.root()
        scenario.on { it.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        val form = scenario.on { Form(it, root, card("number", "expiry", "cvc")) }
        scenario.scanInto(form, ScanStatus.FILLED)
        scenario.on { form.fields.forEach { it.clear() } }
        scenario.on { it.setContentView(FrameLayout(it)) }
        assertTrue("the app set the flag", scenario.screenshotsBlocked())
    }

    @Test fun twoScannedFormsBlockScreenshotsUntilBothAreCleared() = inActivity { scenario ->
        val root = scenario.root()
        val first = scenario.on { Form(it, root, card("number", "expiry", "cvc")) }
        val second = scenario.on { Form(it, root, card("amex", "expiry", "cid")) }
        scenario.scanInto(first, ScanStatus.FILLED)
        scenario.scanInto(second, ScanStatus.FILLED)
        scenario.on { first.fields.forEach { it.clear() } }
        assertTrue("the second scanned card is still shown", scenario.screenshotsBlocked())
        scenario.on { second.fields.forEach { it.clear() } }
        assertFalse("both scanned cards were cleared", scenario.screenshotsBlocked())
    }

    private fun android.view.View.button(label: String): android.widget.Button? = when {
        this is android.widget.Button && text == label -> this
        this is android.view.ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).button(label) }
        else -> null
    }

    @Test fun keepingTheEnteredCardCancelsInlineScanAndAllowsAnotherScan() = inActivity { scenario ->
        val root = scenario.root()
        val slot = scenario.on { FrameLayout(it).also { view -> root.addView(view, -1, 600) } }
        val form = scenario.on { Form(it, root, card("number", "expiry", "cvc")) }
        scenario.on { form.cvc.setText("987") }
        val statuses = java.util.Collections.synchronizedList(mutableListOf<ScanStatus>())
        val second = scenario.on {
            val again = CountDownLatch(1)
            val scanner = CardScanner(it, form.number, form.expiry, form.cvc) { status, _ ->
                statuses.add(status)
                if (status == ScanStatus.SCANNING) again.countDown()
            }.apply { frameSource = card("number", "expiry", "cvc") }
            scanner.start(previewIn = slot)
            scanner to again
        }
        val keep = scenario.on { slot.button("Keep card") }
        assertTrue("keep option shown", keep != null)
        scenario.on { keep!!.performClick() }
        assertEquals(listOf(ScanStatus.STARTING, ScanStatus.CANCELLED), statuses.toList())
        assertEquals(0, scenario.on { slot.childCount })
        assertFalse("entered code kept", scenario.on { form.cvc.isEmpty })
        assertTrue(scenario.on { form.number.isEmpty })
        scenario.on { second.first.start(previewIn = slot) }
        scenario.on { slot.button("Replace card and clear security code?")!!.performClick() }
        assertTrue("a new scan can start", second.second.await(10, TimeUnit.SECONDS))
    }

    private fun ActivityScenario<ScanTestActivity>.startIn(state: Lifecycle.State, form: Form) {
        moveToState(state)
        val stateAtStart = on { activity -> activity.lifecycle.currentState.also { form.scanner.start() } }
        assertEquals(state, stateAtStart)
    }

    @Test fun scanStartedWhileTheActivityIsPausedFills() = inActivity { scenario ->
        val root = scenario.root()
        val form = scenario.on { Form(it, root, card("number", "expiry", "cvc")) }
        scenario.startIn(Lifecycle.State.STARTED, form)
        assertTrue("scan did not end", form.done.await(40, TimeUnit.SECONDS))
        assertEquals(ScanStatus.FILLED, form.status.get())
    }

    @Test fun scanStartedWhileTheActivityIsPausedEndsWhenTheActivityStops() = inActivity { scenario ->
        val root = scenario.root()
        val form = scenario.on { Form(it, root, card()) }
        scenario.startIn(Lifecycle.State.STARTED, form)
        scenario.moveToState(Lifecycle.State.CREATED)
        assertTrue("scan did not end", form.done.await(5, TimeUnit.SECONDS))
        assertEquals(ScanStatus.CANCELLED, form.status.get())
    }

    @Test fun scanStartedWhileTheActivityIsStoppedIsUnavailable() = inActivity { scenario ->
        val root = scenario.root()
        val form = scenario.on { Form(it, root, card("number", "expiry", "cvc")) }
        scenario.startIn(Lifecycle.State.CREATED, form)
        assertTrue("scan did not end", form.done.await(5, TimeUnit.SECONDS))
        assertEquals(ScanStatus.UNAVAILABLE, form.status.get())
    }

    @Test fun fullCardFills() {
        val result = scan(card("number", "expiry", "cvc"))
        assertEquals(ScanStatus.FILLED, result.status)
        assertEquals(listOf("number", "expiry", "cvc"), result.fields)
    }

    @Test fun inlineFullCardFills() {
        assertEquals(ScanStatus.FILLED, scan(card("number", "expiry", "cvc"), inline = true).status)
    }

    @Test fun missingCodeEndsPartial() {
        val result = scan(card("number", "expiry"))
        assertEquals(ScanStatus.PARTIAL, result.status)
        assertEquals(listOf("number", "expiry"), result.fields)
    }

    @Test fun missingExpiryEndsPartial() {
        val result = scan(card("number", "cvc"))
        assertEquals(ScanStatus.PARTIAL, result.status)
        assertEquals(listOf("number", "cvc"), result.fields)
    }

    @Test fun numberOnlyEndsPartial() {
        val result = scan(card("number"))
        assertEquals(ScanStatus.PARTIAL, result.status)
        assertEquals(listOf("number"), result.fields)
    }

    @Test fun missingNumberTimesOut() {
        val result = scan(card("expiry", "cvc"), inline = true)
        assertEquals(ScanStatus.TIMED_OUT, result.status)
        assertEquals(emptyList<String>(), result.fields)
    }

    @Test fun removingInlinePreviewCancelsAndLeavesFieldsAlone() {
        val result = scan(card("number", "expiry", "cvc"), inline = true, removePreview = true)
        assertEquals(ScanStatus.CANCELLED, result.status)
        assertTrue("a reading reached the form after the preview was removed", result.numberEmpty)
    }

    @Test fun amexFillsWithFourDigitCode() {
        val result = scan(card("amex", "expiry", "cid"))
        assertEquals(ScanStatus.FILLED, result.status)
        assertTrue("four-digit code not complete", result.codeComplete)
    }

    @Test fun amexCodeThatDoesNotFitAnUnlinkedFieldEndsPartial() {
        val result = scan(card("amex", "expiry", "cid"), linkedCode = false)
        assertEquals(ScanStatus.PARTIAL, result.status)
        assertEquals(listOf("number", "expiry"), result.fields)
    }
}
