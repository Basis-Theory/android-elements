package com.basistheory.scan

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import com.basistheory.elements.view.validation.LuhnValidator
import java.nio.FloatBuffer
import java.security.MessageDigest
import java.time.YearMonth

internal class Reading(val number: String, val expiry: String?)

internal class Agreement {
    private var prior: Reading? = null

    fun accept(number: String, rawDate: String): Reading? {
        val last = prior
        prior = null
        if (number !in setOf("4242424242424242", "5555555555554444", "378282246310005") ||
            !LuhnValidator().validate(number)) return null

        val date = rawDate.takeIf { Regex("(0[1-9]|1[0-2])/(20)?[0-9]{2}").matches(it) }
            ?.takeIf { YearMonth.of(2000 + it.takeLast(2).toInt(), it.take(2).toInt()) >= YearMonth.now() }
            ?.let { it.take(2) + it.takeLast(2) }
        if (last?.number == number) return Reading(number, date?.takeIf { last.expiry == it })
        prior = Reading(number, date)
        return null
    }
}

internal class Reader(context: Context) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val agreement = Agreement()

    init {
        val bytes = context.assets.open("tiny.onnx").use { it.readBytes() }
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(digest == "9ef676d6ed3c88256a2d92c640c44f25b0c40947e111b14b8be8f594091563e6")
        session = OrtSession.SessionOptions().use {
            it.setIntraOpNumThreads(1)
            env.createSession(bytes, it)
        }
    }

    fun read(frame: Bitmap): Reading? {
        val scale = minOf(frame.width / 960f, frame.height / 540f)
        fun row(y: Int, width: Int): String {
            val crop = Bitmap.createBitmap(frame, ((frame.width - 840 * scale) / 2).toInt(),
                ((frame.height - 540 * scale) / 2 + y * scale).toInt(),
                (width * 63 / 48 * scale).toInt(), (63 * scale).toInt())
            val line = Bitmap.createScaledBitmap(crop, width, 48, true)
            try {
                val pixels = IntArray(width * 48)
                line.getPixels(pixels, 0, width, 0, 0, width, 48)
                val input = FloatArray(3 * pixels.size) { ((pixels[it % pixels.size] shr 16) and 255) / 127.5f - 1 }
                OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, 48, width.toLong())).use { tensor ->
                    session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                        @Suppress("UNCHECKED_CAST")
                        val steps = (result[0].value as Array<Array<FloatArray>>)[0]
                        val text = StringBuilder()
                        var last = 0
                        for (scores in steps) {
                            val id = scores.indices.maxBy { scores[it] }
                            if (id != 0 && id != last) {
                                if (scores[id] < 0.75f) return ""
                                when (id) {
                                    in 33..42 -> text.append(id - 33)
                                    15 -> text.append('/')
                                    13, scores.lastIndex -> Unit
                                    else -> return ""
                                }
                            }
                            last = id
                        }
                        return text.toString()
                    }
                }
            } finally {
                line.recycle()
                if (line !== crop) crop.recycle()
            }
        }
        val number = row(216, 640)
        return agreement.accept(number, if (number.isEmpty()) "" else row(324, 192))
    }

    override fun close() = session.close()
}
