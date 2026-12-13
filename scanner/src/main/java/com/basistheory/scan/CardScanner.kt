package com.basistheory.scan

import android.Manifest
import android.app.Dialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.*
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.basistheory.elements.view.*
import java.util.concurrent.Executors

enum class ScanStatus { FILLED, CANCELLED, DENIED, UNAVAILABLE, FAILED, TIMED_OUT }

/** One instance per form. Construct before the first edit. */
class CardScanner(
    private val host: FragmentActivity,
    private val number: CardNumberElement,
    private val expiry: CardExpirationDateElement,
    private val cvc: CardVerificationCodeElement,
    private val report: (ScanStatus, List<String>) -> Unit
) {
    private val fields = listOf(number, expiry, cvc)
    private var current: Session? = null

    init {
        fields.forEach { field ->
            field.addChangeEventListener { current?.finish(ScanStatus.CANCELLED) }
        }
    }

    fun start(synthetic: Boolean = false) {
        if (current != null || fields.any { !it.isEditable }) return
        val fixture = BuildConfig.DEBUG && synthetic
        if (!fixture && host.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            report(ScanStatus.DENIED, emptyList())
            return
        }
        val session = Session()
        current = session
        session.open(fixture)
    }

    private inner class Session : DefaultLifecycleObserver {
        val dialog = Dialog(host, android.R.style.Theme_Material_NoActionBar)
        val main = Handler(Looper.getMainLooper())
        val executor = Executors.newSingleThreadExecutor()
        val preview = Preview.Builder().build()
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        var provider: ProcessCameraProvider? = null
        var reader: Reader? = null

        override fun onPause(owner: LifecycleOwner) = finish(ScanStatus.CANCELLED)

        fun open(fixture: Boolean) {
            host.lifecycle.addObserver(this)
            if (!fixture) dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            val root = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(32, 0, 32, 0)
                setBackgroundColor(Color.rgb(12, 31, 42))
            }
            fun label(value: String, size: Float) = TextView(host).apply {
                text = value
                textSize = size
                setTextColor(Color.WHITE)
                setPadding(0, 20, 0, 20)
                root.addView(this)
            }
            label("Scan test card", 28f)
            label(if (fixture) "Synthetic frames • On-device OCR" else "Line up the digits. Cover the security code.", 17f)
            val box = FrameLayout(host)
            val metrics = host.resources.displayMetrics
            val width = minOf(metrics.widthPixels - 64, (metrics.heightPixels * 0.48f * 16 / 9).toInt())
            root.addView(box, LinearLayout.LayoutParams(width, width * 9 / 16).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
            val action = Button(host)
            root.addView(action)
            dialog.setContentView(root)
            dialog.setOnCancelListener { finish(ScanStatus.CANCELLED) }
            dialog.show()
            fun capture() {
                action.text = "Cancel and type"
                action.setOnClickListener { finish(ScanStatus.CANCELLED) }
                if (fixture) replay(box) else bind(box)
                box.addView(Guide(host))
                main.postDelayed({ finish(ScanStatus.TIMED_OUT) }, 20000)
            }
            if (fields.any { !it.isEmpty }) {
                action.text = "Replace card and clear security code?"
                action.setOnClickListener { capture() }
            } else capture()
        }

        fun bind(box: FrameLayout) {
            val surface = PreviewView(host)
            box.addView(surface)
            val future = ProcessCameraProvider.getInstance(host)
            future.addListener({
                if (current !== this) return@addListener
                try {
                    val camera = future.get()
                    surface.display?.rotation?.let {
                        preview.targetRotation = it
                        analysis.targetRotation = it
                    }
                    provider = camera
                    preview.setSurfaceProvider(surface.surfaceProvider)
                    analysis.setAnalyzer(executor) { image ->
                        try {
                            val raw = image.toBitmap()
                            val matrix = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
                            val frame = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
                            if (raw !== frame) raw.recycle()
                            process(frame)
                        } catch (_: Exception) {
                            main.post { finish(ScanStatus.FAILED) }
                        } finally {
                            image.close()
                        }
                    }
                    camera.bindToLifecycle(host, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                } catch (_: Exception) {
                    finish(ScanStatus.UNAVAILABLE)
                }
            }, ContextCompat.getMainExecutor(host))
        }

        fun replay(box: FrameLayout) {
            val image = ImageView(host)
            box.addView(image)
            repeat(4) { index ->
                main.postDelayed({
                    if (current !== this) return@postDelayed
                    val frame = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(frame)
                    canvas.drawColor(Color.WHITE)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 56f
                        typeface = Typeface.MONOSPACE
                    }
                    canvas.drawText("TEST CARD", 65f, 110f, paint)
                    canvas.drawText("4242 4242 4242 4242", 76f + index, 268f, paint)
                    canvas.drawText("12/32", 76f, 376f, paint)
                    image.setImageBitmap(frame)
                    val copy = frame.copy(Bitmap.Config.ARGB_8888, false)
                    executor.execute { process(copy) }
                }, 200L + index * 1400L)
            }
        }

        fun process(frame: Bitmap) {
            try {
                val model = reader ?: Reader(host).also { reader = it }
                val result = model.read(frame) ?: return
                main.post { finish(ScanStatus.FILLED, result) }
            } catch (_: Exception) {
                main.post { finish(ScanStatus.FAILED) }
            } finally {
                frame.recycle()
            }
        }

        fun finish(status: ScanStatus, result: Reading? = null) {
            if (current !== this) return
            current = null
            host.lifecycle.removeObserver(this)
            main.removeCallbacksAndMessages(null)
            analysis.clearAnalyzer()
            provider?.unbind(analysis, preview)
            dialog.dismiss()
            executor.execute { reader?.close(); reader = null }
            executor.shutdown()
            if (result == null) return report(status, emptyList())
            if (fields.any { !it.isEditable || !it.isAttachedToWindow }) return report(ScanStatus.CANCELLED, emptyList())
            cvc.clear()
            expiry.setText(result.expiry.orEmpty())
            number.setText(result.number)
            val dated = result.expiry != null && expiry.isComplete
            val next = if (dated) cvc else expiry
            next.post { next.getChildAt(0).requestFocus() }
            report(status, if (dated) listOf("number", "expiry") else listOf("number"))
        }
    }

    private class Guide(context: Context) : View(context) {
        private val line = Paint().apply {
            color = Color.rgb(0, 189, 144)
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        override fun onDraw(canvas: Canvas) {
            canvas.scale(width / 960f, height / 540f)
            canvas.drawRect(60f, 216f, 900f, 279f, line)
            canvas.drawRect(60f, 324f, 312f, 387f, line)
        }
    }
}
