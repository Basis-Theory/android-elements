package com.basistheory.scan

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.basistheory.elements.model.Environment
import com.basistheory.elements.service.BasisTheoryElements
import com.basistheory.elements.view.*
import com.basistheory.scan.demo.BuildConfig
import kotlinx.coroutines.launch

class ScanActivity : AppCompatActivity() {
    private lateinit var scanner: CardScanner
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        scanner.start()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (!BuildConfig.DEBUG) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val dp = resources.displayMetrics.density
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (24 * dp).toInt()
            setPadding(pad, 3 * pad, pad, pad)
            setBackgroundColor(Color.WHITE)
        }
        fun label(value: String, size: Float) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(Color.rgb(22, 49, 57))
            setPadding(0, 24, 0, 24)
            form.addView(this)
        }
        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value
            isAllCaps = false
            setOnClickListener { action() }
            form.addView(this)
        }
        label("BASIS THEORY    /    ANDROID ELEMENTS", 13f)
        label("Card details", 32f)
        val number = CardNumberElement(this).apply { binLookup = false }
        val expiry = CardExpirationDateElement(this)
        val cvc = CardVerificationCodeElement(this).apply { cardNumberElement = number }
        listOf(number, expiry, cvc).zip(listOf("Card number", "MM/YY", "CVC")).forEach { (field, title) ->
            field.hint = title
            field.textSize = 20 * dp
            field.isSaveFromParentEnabled = false
            form.addView(field, -1, (64 * dp).toInt())
        }
        val status = label("Synthetic cards only. Cover the security code before opening the camera.", 16f)
        status.accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
        scanner = CardScanner(this, number, expiry, cvc) { result, fields ->
            status.text = when (result) {
                ScanStatus.FILLED -> if ("expiry" in fields) "Number and expiry filled. Enter the test CVC."
                    else "Number filled. Enter the expiry and test CVC."
                ScanStatus.CANCELLED -> "Scan cancelled. You can type the details."
                ScanStatus.DENIED -> "Allow camera access in Settings or enter the test card manually."
                ScanStatus.UNAVAILABLE -> "Camera unavailable. Enter the test card manually."
                ScanStatus.TIMED_OUT -> "Scan timed out. Try again with better lighting or type the test card."
                ScanStatus.FAILED -> "Could not read this test card. Try again or type the details."
            }
        }
        button("Scan card") {
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) scanner.start()
            else permission.launch(Manifest.permission.CAMERA)
        }
        if (BuildConfig.DEBUG) button("Try synthetic frames") { scanner.start(synthetic = true) }
        button("Create sandbox token") {
            if (BuildConfig.PUBLIC_KEY.isBlank()) {
                status.text = "Configure scanPublicKey for tokenization."
                return@button
            }
            val bt = BasisTheoryElements.builder().environment(Environment.TEST).apiKey(BuildConfig.PUBLIC_KEY).build()
            lifecycleScope.launch {
                try {
                    bt.tokenize(object {
                        val type = "card"
                        val data = object {
                            val number = number
                            val expiration_month = expiry.month()
                            val expiration_year = expiry.year()
                            val cvc = cvc
                        }
                    })
                    status.text = "Sandbox token created"
                } catch (_: Exception) {
                    status.text = "Tokenization failed"
                }
            }
        }
        setContentView(ScrollView(this).apply { addView(form) })
    }
}
