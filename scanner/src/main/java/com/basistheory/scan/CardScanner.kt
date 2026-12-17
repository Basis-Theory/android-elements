package com.basistheory.scan

import android.Manifest
import android.app.Dialog
import android.content.pm.PackageManager
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.*
import android.widget.*
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Lifecycle
import com.basistheory.elements.view.*
import java.util.concurrent.Executors

enum class ScanStatus { STARTING, SCANNING, PROGRESS, FILLED, PARTIAL, CANCELLED, DENIED, UNAVAILABLE, FAILED, TIMED_OUT }

internal fun interface FrameSource {
    fun frame(index: Int): Bitmap?
}

/** One instance per form. Construct before the first edit. */
class CardScanner(
    private val host: FragmentActivity,
    private val number: CardNumberElement,
    private val expiry: CardExpirationDateElement,
    private val cvc: CardVerificationCodeElement,
    private val report: (ScanStatus, List<String>) -> Unit
) {
    // Forms in one activity share its window: the secure flag is cleared only when no scanner needs it,
    // and never when the activity had set it.
    private companion object {
        val activeHosts = java.util.WeakHashMap<FragmentActivity, Boolean>()
        val secureHolders = java.util.WeakHashMap<FragmentActivity, MutableSet<CardScanner>>()
    }

    private val fields = listOf(number, expiry, cvc)
    private var current: Session? = null
    private var holdsSecure = false
    private var showsScannedCard = false
    internal var frameSource: FrameSource? = null

    init {
        fields.forEach { field ->
            field.addChangeEventListener {
                current?.takeUnless { it.writing }?.finish(ScanStatus.CANCELLED)
                if (current == null && fields.all { it.isEmpty }) showsScannedCard = false
                updateSecure()
            }
            field.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = updateSecure()
                override fun onViewDetachedFromWindow(v: View) = updateSecure(leaving = v)
            })
        }
    }

    private fun updateSecure(leaving: View? = null) {
        val needed = current != null || (showsScannedCard && fields.any { it !== leaving && it.isAttachedToWindow })
        val holders = secureHolders.getOrPut(host) { mutableSetOf() }
        if (needed && !holdsSecure) {
            if (holders.isEmpty() && host.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) return
            if (holders.isEmpty()) host.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            holders.add(this)
            holdsSecure = true
        } else if (!needed && holdsSecure) {
            holders.remove(this)
            holdsSecure = false
            if (holders.isEmpty()) host.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    @androidx.annotation.MainThread
    fun start(previewIn: ViewGroup? = null) {
        if (current != null || fields.any { !it.isEditable }) return
        if (previewIn != null && (!previewIn.isAttachedToWindow || previewIn.width <= 64)) {
            report(ScanStatus.UNAVAILABLE, emptyList())
            return
        }
        if (host.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            report(ScanStatus.DENIED, emptyList())
            return
        }
        if (!host.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
            fields.any { !it.isAttachedToWindow }) {
            report(ScanStatus.UNAVAILABLE, emptyList())
            return
        }
        if (activeHosts.containsKey(host)) {
            report(ScanStatus.UNAVAILABLE, emptyList())
            return
        }
        val session = Session(previewIn)
        activeHosts[host] = true
        current = session
        updateSecure()
        session.open(frameSource?.takeIf { BuildConfig.DEBUG })
    }

    private inner class Session(val container: ViewGroup?) : DefaultLifecycleObserver {
        var writing = false
        var names = emptyList<String>()
        lateinit var root: LinearLayout
        lateinit var message: TextView
        val dialog = Dialog(host, android.R.style.Theme_Material_NoActionBar)
        val main = Handler(Looper.getMainLooper())
        val executor = Executors.newSingleThreadExecutor()
        val preview = Preview.Builder().build()
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        var provider: ProcessCameraProvider? = null
        var reader: Reader? = null
        val deadline = ScanDeadline()
        val check: Runnable = Runnable { deadline.due(SystemClock.uptimeMillis())?.let { finish(it) } ?: arm() }

        fun arm() {
            main.removeCallbacks(check)
            main.postAtTime(check, deadline.nextCheck())
        }

        val orientation = object : OrientationEventListener(host) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                analysis.targetRotation = analysisRotation(degrees)
            }
        }

        private val detach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) = finish(ScanStatus.CANCELLED)
        }

        override fun onPause(owner: LifecycleOwner) = finish(ScanStatus.CANCELLED)

        // A scan started while paused never sees onPause, so leaving the screen must also end it.
        override fun onStop(owner: LifecycleOwner) = finish(ScanStatus.CANCELLED)

        fun open(source: FrameSource?) {
            host.lifecycle.addObserver(this)
            if (container == null) dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            root = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(32, 0, 32, 0)
                setBackgroundColor(Color.rgb(12, 31, 42))
            }
            if (container != null) root.addOnAttachStateChangeListener(detach)
            fun label(value: String, size: Float) = TextView(host).apply {
                text = value
                textSize = size
                setTextColor(Color.WHITE)
                setPadding(0, 20, 0, 20)
                root.addView(this)
            }
            if (container == null) label("Scan card", 28f)
            message = label("Show the number, expiry and security code.", 17f)
            val box = FrameLayout(host)
            val metrics = host.resources.displayMetrics
            val width = minOf((container?.width ?: metrics.widthPixels) - 64, (metrics.heightPixels * 0.48f * 16 / 9).toInt())
            root.addView(box, LinearLayout.LayoutParams(width, width * 9 / 16).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
            val action = Button(host)
            root.addView(action)
            if (container == null) {
                dialog.setContentView(root)
                dialog.setOnCancelListener { finish(ScanStatus.CANCELLED) }
                dialog.show()
            } else container.addView(root)
            report(ScanStatus.STARTING, emptyList())
            if (current !== this) return
            fun capture() {
                action.text = "Cancel and type"
                action.setOnClickListener { finish(ScanStatus.CANCELLED) }
                if (source != null) feed(box, source) else bind(box)
                report(ScanStatus.SCANNING, emptyList())
                deadline.start(SystemClock.uptimeMillis())
                arm()
            }
            if (fields.any { !it.isEmpty }) {
                val keep = Button(host).apply {
                    text = "Keep card"
                    setOnClickListener { finish(ScanStatus.CANCELLED) }
                }
                root.addView(keep)
                action.text = "Replace card and clear security code?"
                action.setOnClickListener {
                    root.removeView(keep)
                    capture()
                }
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
                        } catch (_: OutOfMemoryError) {
                            main.post { finish(ScanStatus.FAILED) }
                        } finally {
                            image.close()
                        }
                    }
                    camera.bindToLifecycle(host, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                    orientation.enable()
                } catch (_: Exception) {
                    finish(ScanStatus.UNAVAILABLE)
                }
            }, ContextCompat.getMainExecutor(host))
        }

        fun feed(box: FrameLayout, source: FrameSource) {
            val image = ImageView(host)
            box.addView(image)
            fun next(index: Int) {
                if (current !== this) return
                val frame = source.frame(index) ?: return
                image.setImageBitmap(frame)
                val copy = frame.copy(Bitmap.Config.ARGB_8888, false)
                executor.execute { process(copy) }
                main.postDelayed({ next(index + 1) }, 600L)
            }
            main.postDelayed({ next(0) }, 200L)
        }

        fun process(frame: Bitmap) {
            try {
                val model = reader ?: Reader(host).also { reader = it }
                val result = model.read(frame)
                main.post { analyzed(result) }
            } catch (_: Exception) {
                main.post { finish(ScanStatus.FAILED) }
            } catch (_: OutOfMemoryError) {
                main.post { finish(ScanStatus.FAILED) }
            } finally {
                frame.recycle()
            }
        }

        fun analyzed(result: Reading?) {
            if (current !== this) return
            deadline.analyzed()
            if (result != null) return applyReading(result)
            deadline.due(SystemClock.uptimeMillis())?.let { return finish(it) }
            arm()
        }

        fun applyReading(result: Reading) {
            if (current !== this) return
            if (fields.any { !it.isEditable || !it.isAttachedToWindow }) return finish(ScanStatus.CANCELLED)
            var code: String? = null
            writing = true
            try {
                if (names.isEmpty()) {
                    showsScannedCard = true
                    fields.forEach { it.protectScanInput() }
                    cvc.clear()
                    expiry.clear()
                    if (current !== this) return
                    number.clear()
                    if (current !== this) return
                    number.setText(result.number)
                }
                if (current !== this) return
                expiry.setText(result.expiry.orEmpty())
                if (current !== this) return
                code = result.code?.takeIf { cvc.mask?.validLengths?.contains(it.length) != false }
                cvc.setText(code.orEmpty())
            } finally {
                writing = false
            }
            if (current !== this) return
            names = result.fields.filter { it != "cvc" || code != null }
            val complete = names.size == 3 && fields.all { it.isComplete }
            deadline.read(names, complete, SystemClock.uptimeMillis())?.let { return finish(it) }
            message.text = if (result.expiry == null) "Show the number and expiry together." else "Show the number and security code together."
            arm()
            report(ScanStatus.PROGRESS, names)
        }

        fun finish(status: ScanStatus) {
            if (current !== this) return
            current = null
            host.lifecycle.removeObserver(this)
            root.removeOnAttachStateChangeListener(detach)
            main.removeCallbacksAndMessages(null)
            orientation.disable()
            analysis.clearAnalyzer()
            provider?.unbind(analysis, preview)
            if (container == null) dialog.dismiss() else container.removeView(root)
            updateSecure()
            activeHosts.remove(host)
            executor.execute { reader?.close(); reader = null }
            executor.shutdown()
            report(status, names)
        }
    }
}
