package com.basistheory.scan

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.*
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.security.MessageDigest
import kotlin.math.*

internal class Reader(context: Context) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val agreement = Agreement()
    private var attempt = 0
    private val detector = load(context, "detector.onnx", "a431985659dc921974177a95adcfbb90fd9e51989a5e04d70d0b75f597b6e61d")
    private val reader = load(context, "tiny.onnx", "9ef676d6ed3c88256a2d92c640c44f25b0c40947e111b14b8be8f594091563e6")

    // Models stay out of the Java heap, which can be as small as 16 MB on some devices.
    private fun load(context: Context, name: String, hash: String): OrtSession {
        val digest = MessageDigest.getInstance("SHA-256")
        var model = ByteBuffer.allocateDirect(0)
        context.assets.open(name).use { input ->
            model = ByteBuffer.allocateDirect(maxOf(input.available(), 1 shl 16))
            val chunk = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(chunk)
                if (read < 0) break
                if (model.remaining() < read) {
                    (model as Buffer).flip()
                    model = ByteBuffer.allocateDirect(model.capacity() * 2).put(model)
                }
                digest.update(chunk, 0, read)
                model.put(chunk, 0, read)
            }
        }
        (model as Buffer).flip()
        check(digest.digest().joinToString("") { "%02x".format(it) } == hash)
        return OrtSession.SessionOptions().use {
            it.setIntraOpNumThreads(2)
            env.createSession(model, it)
        }
    }

    private fun <T> run(model: OrtSession, data: FloatArray, width: Int, block: (OnnxTensor) -> T): T {
        val shape = longArrayOf(1, 3, (data.size / 3 / width).toLong(), width.toLong())
        OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape).use { input ->
            model.run(mapOf(model.inputNames.first() to input)).use { return block(it[0] as OnnxTensor) }
        }
    }

    private class Box(val x: Float, val y: Float, val w: Int, val h: Float, val slope: Float)

    // Connected text regions in the probability map. Fit the baseline before OCR.
    private fun boxes(map: FloatArray): List<Box> {
        val stack = IntArray(map.size)
        val result = mutableListOf<Box>()
        for (start in map.indices) {
            if (map[start] < .3f) continue
            var n = 1
            stack[0] = start
            map[start] = 0f
            var count = 0
            var x = 0.0; var y = 0.0; var xx = 0.0; var xy = 0.0
            var l = 512; var r = 0; var top = 288; var bottom = 0
            while (n > 0) {
                val p = stack[--n]
                val u = p % 512
                val v = p / 512
                x += u; y += v; xx += u*u; xy += u*v
                l = min(l,u); r = max(r,u); top = min(top,v); bottom = max(bottom,v)
                count++
                for (q in intArrayOf(p-1,p+1,p-512,p+512)) {
                    if (q in map.indices && map[q] >= .3f) {
                        stack[n++] = q
                        map[q] = 0f
                    }
                }
            }
            val w = r - l + 1
            if (count < 15 || w < 9 || w < bottom - top) continue
            val slope = ((xy - x*y/count) / max(1.0,xx - x*x/count)).toFloat()
            val h = max(count.toFloat()/w, bottom-top+1-abs(slope)*w)
            if (abs(slope) < .48f && h in 2f..64f) result.add(Box((x/count).toFloat(),(y/count).toFloat(),w,h,slope))
        }
        return result.sortedByDescending { it.h*it.w }.take(18).sortedBy { it.y }
    }

    private fun recognize(pixels: IntArray, width: Int): String {
        val n = pixels.size
        val input = FloatArray(3*n)
        for (i in pixels.indices) {
            val v = pixels[i]
            input[i] = (Color.red(v) + Color.green(v)*2 + Color.blue(v))/4f
        }
        val gray = input.copyOf(n)
        val lo = gray.min(); val hi = gray.max()
        if (hi - lo < 24) return ""
        val sign = if (gray.average() < (hi+lo)/2) -1 else 1
        for (i in input.indices) input[i] = sign * (2*(gray[i%n]-lo)/(hi-lo)-1)
        return run(reader,input,width) { tensor ->
            val classes = tensor.info.shape.last().toInt()
            val buffer = tensor.floatBuffer
            val text = StringBuilder()
            var last = 0
            while (buffer.hasRemaining()) {
                var best = 0
                var score = -1f
                for (j in 0 until classes) {
                    val value = buffer.get()
                    if (value > score) { best = j; score = value }
                }
                if (best != 0 && best != last) {
                    when (best) {
                        in 33..42 -> if (score >= .65f) text.append(best-33) else return@run ""
                        in 43..68 -> text.append('A'+(best-43))
                        in 69..94 -> text.append('a'+(best-69))
                        in 13..16 -> text.append("-./:"[best-13])
                        classes-1 -> text.append(' ')
                        else -> return@run ""
                    }
                }
                last = best
            }
            text.toString().trim()
        }
    }

    fun read(frame: Bitmap): Reading? {
        val scale = min(frame.width/512f, frame.height/288f)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val small = Bitmap.createBitmap(512,288,Bitmap.Config.ARGB_8888)
        Canvas(small).apply {
            translate(256f,144f)
            scale(1/scale,1/scale)
            drawBitmap(frame,-frame.width/2f,-frame.height/2f,paint)
        }
        val rgb = IntArray(512*288)
        small.getPixels(rgb,0,512,0,0,512,288)
        small.recycle()
        val input = FloatArray(rgb.size*3)
        for (i in rgb.indices) {
            input[i] = (Color.blue(rgb[i])/255f-.485f)/.229f
            input[i+rgb.size] = (Color.green(rgb[i])/255f-.456f)/.224f
            input[i+2*rgb.size] = (Color.red(rgb[i])/255f-.406f)/.225f
        }
        val regions = run(detector,input,512) { boxes(FloatArray(rgb.size).also { a -> it.floatBuffer.get(a) }) }
        val lines = mutableListOf<String>()
        val margin = if (attempt++ % 2 == 0) 2.35f else 2.85f
        for (box in regions) {
            val h = box.h*margin
            val w = box.w*hypot(1f,box.slope) + h*.9f
            val width = (3*w/h).roundToInt().coerceIn(6,48)*16
            val crop = Bitmap.createBitmap(width,48,Bitmap.Config.ARGB_8888)
            Canvas(crop).apply {
                translate(width/2f,24f)
                scale(width/(w*scale),48/(h*scale))
                rotate(-atan(box.slope)*180f/PI.toFloat())
                drawBitmap(frame,(255.5f-box.x)*scale-frame.width/2f,(143.5f-box.y)*scale-frame.height/2f,paint)
            }
            val pixels = IntArray(width*48)
            crop.getPixels(pixels,0,width,0,0,width,48)
            crop.recycle()
            val text = recognize(pixels,width)
            if (text.isNotEmpty()) lines.add(text)
        }
        return agreement.observe(lines)
    }

    override fun close() {
        reader.close()
        detector.close()
    }
}
