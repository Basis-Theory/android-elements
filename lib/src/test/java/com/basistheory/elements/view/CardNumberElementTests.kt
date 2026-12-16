package com.basistheory.elements.view

import android.app.Activity
import com.basistheory.elements.constants.CardBrands
import com.basistheory.elements.event.ChangeEvent
import com.basistheory.elements.event.EventDetails
import com.basistheory.elements.model.BinDetails
import com.basistheory.elements.service.BasisTheoryElements
import com.basistheory.elements.service.CardBrandEnricher
import com.basistheory.elements.view.mask.ElementMask
import com.basistheory.types.CardDetailsResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import java.util.Optional
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import strikt.api.expectThat
import strikt.assertions.*

@Config(sdk = [33]) // TODO remove once Roboelectric releases a new version supporting SDK 34 https://github.com/robolectric/robolectric/issues/8404
@RunWith(RobolectricTestRunner::class)
class CardNumberElementTests {
    private lateinit var cardNumberElement: CardNumberElement

    @Test
    @Config(sdk = [29, 33])
    fun `scan fields suppress digit metadata, state saving and copy`() {
        val mirror = CardNumberElement(cardNumberElement.context)
        mirror.setValueRef(cardNumberElement)
        cardNumberElement.protectScanInput()
        cardNumberElement.enableCopy = true
        cardNumberElement.setText("4242424242424242")
        expectThat(cardNumberElement.isSaveEnabled).isFalse()
        expectThat(cardNumberElement.enableCopy).isFalse()
        expectThat(mirror.isEmpty).isTrue()
        expectThat(cardNumberElement.isComplete).isTrue()
        org.junit.Assert.assertFalse(cardNumberElement.cardMetadata.toString().contains("4242"))
    }

    @Test
    fun `debug observers attached before scanning cannot see a scan fill`() {
        val input = SensitiveEditText(cardNumberElement.context)
        val watcher = mockk<android.text.TextWatcher>(relaxed = true)
        input.addTextChangedListener(watcher)
        input.protectScanInput()
        input.setText("4242424242424242")
        verify(exactly = 0) { watcher.onTextChanged(any(), any(), any(), any()) }
    }

    @Before
    fun setUp() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        cardNumberElement = CardNumberElement(activity)
    }

    @Test
    fun `can clear the value`() {
        cardNumberElement.setText(null)
        expectThat(cardNumberElement.getTransformedText()).isEqualTo("") // note: EditText transforms nulls to ""

        cardNumberElement.setText("")
        expectThat(cardNumberElement.getTransformedText()).isEqualTo("")
    }

    @Test
    fun `applies mask when setting the value`() {
        cardNumberElement.setText("4242abc4242def4242geh4242")
        expectThat(cardNumberElement.getTransformedText()).isEqualTo("4242424242424242")
    }

    @Test
    fun `applies mask based on card brand`() {
        cardNumberElement.setText("4242424242424242")
        expectThat(cardNumberElement) {
            get { mask }.isEqualTo(ElementMask(CardBrandEnricher.CardMasks.MASK_4_8_12GAPS_19DIGITS))
            get { isMaskSatisfied }.isTrue()
        }

        cardNumberElement.setText("55555555")
        expectThat(cardNumberElement) {
            get { mask }.isEqualTo(ElementMask(CardBrandEnricher.CardMasks.MASK_4_8_12GAPS_16DIGITS))
            get { isMaskSatisfied }.isFalse()
        }

        cardNumberElement.setText("371449635398431")
        expectThat(cardNumberElement) {
            get { mask }.isEqualTo(ElementMask(CardBrandEnricher.CardMasks.MASK_4_10GAPS_15DIGITS))
            get { isMaskSatisfied }.isTrue()
        }
    }

    @Test
    fun `mask can be satisfied for multiple lengths per brand`() {
        // discover valid lengths are 16 or 19
        val sixteenDigitsDiscoverCardNumber = "6582937163058334"

        cardNumberElement.setText(sixteenDigitsDiscoverCardNumber)
        expectThat(cardNumberElement.isMaskSatisfied).isTrue()

        cardNumberElement.setText("${sixteenDigitsDiscoverCardNumber}1")
        expectThat(cardNumberElement.isMaskSatisfied).isFalse()

        cardNumberElement.setText("${sixteenDigitsDiscoverCardNumber}12")
        expectThat(cardNumberElement.isMaskSatisfied).isFalse()

        cardNumberElement.setText("${sixteenDigitsDiscoverCardNumber}123")
        expectThat(cardNumberElement.isMaskSatisfied).isTrue()
    }

    @Test
    fun `applies the transform when retrieving the value`() {
        cardNumberElement.setText("4242 4242 4242 4242")
        expectThat(cardNumberElement.getTransformedText()).isEqualTo("4242424242424242")

        cardNumberElement.setText("4242-4242-4242-4242")
        expectThat(cardNumberElement.getTransformedText()).isEqualTo("4242424242424242")
    }

    @Test
    fun `ChangeEvent is computed properly for incomplete card numbers with invalid brand`() {
        val changeEvents = mutableListOf<ChangeEvent>()
        cardNumberElement.addChangeEventListener { changeEvents.add(it) }

        cardNumberElement.setText("1234 56")
        expectThat(changeEvents).single().and {
            get { isValid }.isFalse()
            get { isEmpty }.isFalse()
            get { isComplete }.isFalse()
            get { details }.isEmpty()
        }
    }

    @Test
    fun `ChangeEvent is computed properly for incomplete card numbers with valid brand`() {
        val changeEvents = mutableListOf<ChangeEvent>()
        cardNumberElement.addChangeEventListener { changeEvents.add(it) }

        cardNumberElement.setText("4123 45")
        expectThat(changeEvents).single().and {
            get { isValid }.isFalse()
            get { isEmpty }.isFalse()
            get { isComplete }.isFalse()
            get { details }.single().and {
                get { type }.isEqualTo(EventDetails.CardBrand)
                get { message }.isEqualTo(CardBrands.VISA.label)
            }
        }
    }

    @Test
    fun `ChangeEvent is computed properly for valid complete card numbers`() {
        val changeEvents = mutableListOf<ChangeEvent>()
        cardNumberElement.addChangeEventListener { changeEvents.add(it) }

        cardNumberElement.setText("4111 1111 1111 1111")
        expectThat(changeEvents).single().and {
            get { isValid }.isTrue()
            get { isEmpty }.isFalse()
            get { isMaskSatisfied }.isTrue()
            get { isComplete }.isTrue()
            get { details }.any {
                get { type }.isEqualTo(EventDetails.CardBrand)
                get { message }.isEqualTo(CardBrands.VISA.label)
            }
            get { details }.any {
                get { type }.isEqualTo(EventDetails.CardBin)
                get { message }.isEqualTo("41111111")
            }
            get { details }.any {
                get { type }.isEqualTo(EventDetails.CardLast4)
                get { message }.isEqualTo("1111")
            }
        }
    }

    @Test
    fun `ChangeEvent is computed properly for invalid complete card numbers`() {
        val changeEvents = mutableListOf<ChangeEvent>()
        cardNumberElement.addChangeEventListener { changeEvents.add(it) }

        cardNumberElement.setText("4242 4242 4242 4243")
        expectThat(changeEvents).single().and {
            get { isValid }.isFalse()
            get { isEmpty }.isFalse()
            get { isMaskSatisfied }.isTrue()
            get { isComplete }.isFalse()
            get { details }.any {
                get { type }.isEqualTo(EventDetails.CardBrand)
                get { message }.isEqualTo(CardBrands.VISA.label)
            }
            get { details }.any {
                get { type }.isEqualTo(EventDetails.CardBin)
                get { message }.isEqualTo("42424242")
            }
            get { details }.any {
                get { type }.isEqualTo(EventDetails.CardLast4)
                get { message }.isEqualTo("4243")
            }
        }
    }

    @Test
    fun `ChangeEvent bin is computed properly for 16 digit or longer card numbers`() {
        val changeEvents = mutableListOf<ChangeEvent>()
        cardNumberElement.addChangeEventListener { changeEvents.add(it) }

        cardNumberElement.setText("4111 1111 1111 1111")
        expectThat(changeEvents.single().details).any {
            get { type }.isEqualTo(EventDetails.CardBin)
            get { message }.isEqualTo("41111111")
        }
    }

    @Test
    fun `ChangeEvent bin is computed properly for 15 digit or shorter card numbers`() {
        val changeEvents = mutableListOf<ChangeEvent>()
        cardNumberElement.addChangeEventListener { changeEvents.add(it) }

        cardNumberElement.setText("3782 822463 10005")
        expectThat(changeEvents.single().details).any {
            get { type }.isEqualTo(EventDetails.CardBin)
            get { message }.isEqualTo("378282")
        }
    }

    @Test
    fun `exposes card metadata for cards with satisfied masks`() {
        cardNumberElement.setText("5432 1098 7654 3210")

        expectThat(cardNumberElement) {
            get { cardMetadata }.isNotNull().and {
                get { brand }.isEqualTo(CardBrands.MASTERCARD.label)
                get { bin }.isEqualTo("54321098")
                get { last4 }.isEqualTo("3210")
            }
            get { mask }.isEqualTo(ElementMask(CardBrandEnricher.CardMasks.MASK_4_8_12GAPS_16DIGITS))
            get { cvcMask }.isEqualTo(CardBrandEnricher.CvcMasks.THREE_DIGIT)
            get { isMaskSatisfied }.isTrue()
        }
    }

    @Test
    fun `exposes card metadata for cards with unsatisfied masks`() {
        cardNumberElement.setText("5432 1098 7654 321")

        expectThat(cardNumberElement) {
            get { cardMetadata }.isNotNull().and {
                get { brand }.isEqualTo(CardBrands.MASTERCARD.label)
                get { bin }.isNull()
                get { last4 }.isNull()
            }
            get { mask }.isEqualTo(ElementMask(CardBrandEnricher.CardMasks.MASK_4_8_12GAPS_16DIGITS))
            get { cvcMask }.isEqualTo(CardBrandEnricher.CvcMasks.THREE_DIGIT)
            get { isMaskSatisfied }.isFalse()
        }
    }

    @Test
    fun `exposes card metadata for partial cards`() {
        cardNumberElement.setText("4123")

        expectThat(cardNumberElement) {
            get { cardMetadata }.isNotNull().and {
                get { brand }.isEqualTo(CardBrands.VISA.label)
                get { bin }.isNull()
                get { last4 }.isNull()
            }
            get { mask }.isEqualTo(ElementMask(CardBrandEnricher.CardMasks.MASK_4_8_12GAPS_19DIGITS))
            get { cvcMask }.isEqualTo(CardBrandEnricher.CvcMasks.THREE_DIGIT)
            get { isMaskSatisfied }.isFalse()
        }
    }

    @Test
    fun `card metadata bin is computed properly for 16 digit or longer card numbers`() {
        cardNumberElement.setText("5432 1098 7654 3210")

        expectThat(cardNumberElement.cardMetadata?.bin).isEqualTo("54321098")
    }

    @Test
    fun `card metadata bin is computed properly for 15 digit or shorter card numbers`() {
        cardNumberElement.setText("3782 822463 10005")

        expectThat(cardNumberElement.cardMetadata?.bin).isEqualTo("378282")
    }

    @Test
    fun `bin lookup is disabled by default`() {
        expectThat(cardNumberElement.binLookup).isFalse()
        expectThat(cardNumberElement.binDetails).isNull()
    }

    @Test
    fun `bin lookup can be enabled and disabled`() {
        cardNumberElement.binLookup = true
        expectThat(cardNumberElement.binLookup).isTrue()

        cardNumberElement.binLookup = false
        expectThat(cardNumberElement.binLookup).isFalse()
    }

    @Test
    fun `bin lookup does not trigger when BasisTheoryElements is not set`() = runTest {
        cardNumberElement.binLookup = true
        cardNumberElement.setText("4242424242424242")
        expectThat(cardNumberElement.binDetails).isNull()
    }

    @Test
    fun `bin lookup triggers when BasisTheoryElements is set`() {
        val mockBasisTheoryElements = mockk<BasisTheoryElements>()

        cardNumberElement.setBasisTheoryElements(mockBasisTheoryElements)
        cardNumberElement.binLookup = true

        cardNumberElement.setText("4242424242424242")

        expectThat(cardNumberElement.binLookup).isTrue()
    }

    @Test
    fun `bin lookup only triggers for 6+ digits`() {
        val mockBasisTheoryElements = mockk<BasisTheoryElements>()

        cardNumberElement.setBasisTheoryElements(mockBasisTheoryElements)
        cardNumberElement.binLookup = true

        cardNumberElement.setText("42424")
        cardNumberElement.setText("424242")
        cardNumberElement.setText("4242421")
        cardNumberElement.setText("555555")

        expectThat(cardNumberElement.binLookup).isTrue()
    }

    @Test
    fun `bin lookup clears when card is too short`() {
        cardNumberElement.binLookup = true

        cardNumberElement.setText("4242424242424242")
        cardNumberElement.setText("424")

        expectThat(cardNumberElement.binDetails).isNull()
    }

    @Test
    fun `bin lookup handles API errors gracefully`() = runTest {
        val mockBasisTheoryElements = mockk<BasisTheoryElements>()

        coEvery { mockBasisTheoryElements.getCardDetails("424242") } throws RuntimeException("API Error")

        cardNumberElement.setBasisTheoryElements(mockBasisTheoryElements)
        cardNumberElement.binLookup = true

        cardNumberElement.setText("4242424242424242")

        expectThat(cardNumberElement.binDetails).isNull()
    }

    @Test
    fun `CopyEvent listener receives events when copy is triggered`() {
        cardNumberElement.enableCopy = true
        cardNumberElement.setText("4242 4242 4242 4242")

        val copyEvents = mutableListOf<com.basistheory.elements.event.CopyEvent>()

        cardNumberElement.addCopyEventListener { copyEvents.add(it) }
        cardNumberElement.performCopy()

        expectThat(copyEvents).hasSize(1)
    }

    @Test
    fun `CopyEvent is not raised when enableCopy is false`() {
        cardNumberElement.enableCopy = false
        cardNumberElement.setText("4242 4242 4242 4242")

        val copyEvents = mutableListOf<com.basistheory.elements.event.CopyEvent>()

        cardNumberElement.addCopyEventListener { copyEvents.add(it) }
        cardNumberElement.performCopy()

        expectThat(copyEvents).isEmpty()
    }
}