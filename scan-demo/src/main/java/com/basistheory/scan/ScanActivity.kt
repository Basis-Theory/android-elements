package com.basistheory.scan

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.basistheory.elements.view.*
import com.basistheory.scan.demo.BuildConfig

class ScanActivity : AppCompatActivity() {
    private lateinit var scanner: CardScanner
    private var previewSlot: FrameLayout? = null
    private var clearFields: Runnable? = null

    override fun onStop() {
        clearFields?.run()
        super.onStop()
    }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        scanner.start(previewIn = previewSlot)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val replayOnly = BuildConfig.DEBUG && intent.getBooleanExtra("replayOnly", false)
        val syntheticFields = when (intent.getStringExtra("scanFixture")) {
            "no-cvv" -> setOf("number", "expiry")
            "no-expiry" -> setOf("number", "cvc")
            "number-only" -> setOf("number")
            "no-number" -> setOf("expiry", "cvc")
            "amex" -> setOf("number", "expiry", "cvc", "amex")
            else -> setOf("number", "expiry", "cvc")
        }
        if (!replayOnly) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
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
        val cvc = CardVerificationCodeElement(this).apply {
            if (!(BuildConfig.DEBUG && intent.getBooleanExtra("unlinkedCvc", false))) cardNumberElement = number
        }
        listOf(number, expiry, cvc).zip(listOf("Card number", "MM/YY", "CVC")).forEach { (field, title) ->
            field.hint = title
            field.textSize = 20 * dp
            field.isSaveFromParentEnabled = false
            form.addView(field, -1, (64 * dp).toInt())
        }
        val status = label("On-device scan. Review your fields and clear when finished.", 16f)
        status.accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
        status.tag = "scanStatus"
        val clear = Runnable {
            listOf(number, expiry, cvc).forEach { it.clear() }
            status.text = "Cleared."
        }
        clearFields = clear
        scanner = CardScanner(this, number, expiry, cvc) { result, fields ->
            if (fields.isNotEmpty()) {
                status.removeCallbacks(clear)
                status.postDelayed(clear, 30000)
            }
            status.text = when (result) {
                ScanStatus.STARTING -> "Starting camera…"
                ScanStatus.SCANNING -> "Looking for the number…"
                ScanStatus.PROGRESS -> "Captured " + fields.joinToString() + ". Show remaining details."
                ScanStatus.FILLED -> "Scan complete. Review the details."
                ScanStatus.PARTIAL -> {
                    val labels = mapOf("number" to "number", "expiry" to "expiry date", "cvc" to "security code")
                    val missing = labels.keys.filterNot { it in fields }.map { labels.getValue(it) }
                    "Captured " + fields.joinToString(" and ") { labels.getValue(it) } + ". " +
                        if (missing.isEmpty()) "Review the details." else "Enter the " + missing.joinToString(" and ") + "."
                }
                ScanStatus.CANCELLED -> "Scan cancelled. You can type the details."
                ScanStatus.DENIED -> "Allow camera access in Settings or enter the card manually."
                ScanStatus.UNAVAILABLE -> "Camera unavailable. Enter the card manually."
                ScanStatus.TIMED_OUT -> "Scan timed out. Try again with better lighting or type the card."
                ScanStatus.FAILED -> "Could not read this card. Try again or type the details."
            }
        }
        if (!replayOnly) button("Scan card") {
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) scanner.start(previewIn = previewSlot)
            else permission.launch(Manifest.permission.CAMERA)
        }
        if (BuildConfig.DEBUG) button("Try synthetic frames") { scanner.start(synthetic = true, previewIn = previewSlot, syntheticFields = syntheticFields) }
        button("Clear") { status.removeCallbacks(clear); clear.run() }
        if (intent.getBooleanExtra("inlineScan", false)) {
            previewSlot = FrameLayout(this).also { form.addView(it, -1, (300 * dp).toInt()) }
        }
        if (replayOnly) form.postDelayed({ scanner.start(synthetic = true, previewIn = previewSlot, syntheticFields = syntheticFields) }, 1800)
        setContentView(ScrollView(this).apply { addView(form) })
    }
}
