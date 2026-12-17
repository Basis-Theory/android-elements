package com.basistheory.elements.view

import android.app.Activity
import android.os.Bundle
import android.os.Parcelable
import android.util.SparseArray
import android.view.View
import com.basistheory.elements.BuildConfig
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import strikt.api.expectThat
import strikt.assertions.*

@Config(sdk = [33])
@RunWith(RobolectricTestRunner::class)
class ScanProtectionTests {
    private lateinit var activity: Activity
    private lateinit var number: CardNumberElement

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).get()
        number = CardNumberElement(activity)
    }

    @Test
    @Config(sdk = [29, 33])
    fun `scan fields opt out of autofill`() {
        number.protectScanInput()
        expectThat(number.importantForAutofill).isEqualTo(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS)
    }

    @Test
    fun `scan fields opt out of content capture`() {
        number.protectScanInput()
        expectThat(number.importantForContentCapture).isEqualTo(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS)
    }

    @Test
    fun `scan fields do not save the value in instance state`() {
        number.id = View.generateViewId()
        number.setText("4242424242424242")
        fun saved(): Bundle? = SparseArray<Parcelable>().also { number.saveHierarchyState(it) }[number.id] as Bundle?
        expectThat(saved()?.containsKey("state_input")).isEqualTo(true)
        number.protectScanInput()
        expectThat(saved()?.containsKey("state_input") ?: false).isFalse()
    }

    @Test
    fun `a second expiry built from a scanned expiry stays empty`() {
        val expiry = CardExpirationDateElement(activity).apply { setText("12/34") }
        expiry.protectScanInput()
        val mirror = CardExpirationDateElement(activity)
        mirror.setValueRef(expiry.month(), expiry.year())
        expectThat(mirror.isEmpty).isTrue()
    }

    @Test
    fun `a second expiry built from a typed expiry is filled`() {
        val expiry = CardExpirationDateElement(activity).apply { setText("12/34") }
        val mirror = CardExpirationDateElement(activity)
        mirror.setValueRef(expiry.month(), expiry.year())
        expectThat(mirror.getText()).isEqualTo("12/34")
    }

    @Test
    fun `a field mirroring a scanned expiry reference stays empty`() {
        val expiry = CardExpirationDateElement(activity).apply { setText("12/34") }
        expiry.protectScanInput()
        val month = TextElement(activity)
        val formatted = TextElement(activity)
        month.setValueRef(expiry.month())
        formatted.setValueRef(expiry.format("MM/yyyy"))
        expectThat(month.isEmpty).isTrue()
        expectThat(formatted.isEmpty).isTrue()
    }

    @Test
    fun `a field mirroring a typed expiry reference is filled`() {
        val expiry = CardExpirationDateElement(activity).apply { setText("12/34") }
        val month = TextElement(activity)
        month.setValueRef(expiry.month())
        expectThat(month.getText()).isEqualTo("12")
    }

    @Test
    fun `a field mirroring a scanned element stays empty`() {
        number.protectScanInput()
        val mirror = TextElement(activity)
        mirror.setValueRef(number)
        number.setText("4242424242424242")
        expectThat(mirror.isEmpty).isTrue()
    }

    @Test
    fun `scanned expiry references still resolve for tokenization`() {
        val expiry = CardExpirationDateElement(activity).apply { setText("12/34") }
        expiry.protectScanInput()
        expectThat(expiry.month().getValue()).isEqualTo("12")
        expectThat(expiry.year().getValue()).isEqualTo("2034")
    }

    @Test
    fun `scan fields block copy, cut and select all`() {
        val input = SensitiveEditText(activity)
        input.setText("4242424242424242")
        input.protectScanInput()
        expectThat(input.isLongClickable).isFalse()
        for (id in listOf(android.R.id.copy, android.R.id.cut, android.R.id.selectAll)) {
            expectThat(input.onTextContextMenuItem(id)).describedAs("action $id").isFalse()
        }
    }

    @Test
    fun `scan fields mask the value for app code even in debug builds`() {
        val input = SensitiveEditText(activity)
        input.setText("4242424242424242")
        expectThat(input.text.toString()).isEqualTo(if (BuildConfig.DEBUG) "4242424242424242" else "*".repeat(16))
        input.protectScanInput()
        expectThat(input.text.toString()).isEqualTo("*".repeat(16))
    }

    @Test
    fun `scan protection stays after the field is cleared and edited`() {
        number.protectScanInput()
        number.setText("")
        number.enableCopy = true
        number.setText("5555555555554444")
        expectThat(number.enableCopy).isFalse()
        expectThat(number.isSaveEnabled).isFalse()
        expectThat(number.cardMetadata.toString()).not().contains("4444")
    }
}
