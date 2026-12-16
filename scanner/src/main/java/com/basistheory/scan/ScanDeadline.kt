package com.basistheory.scan

import android.view.Surface

internal class ScanDeadline(
    private val numberMs: Long = 20_000,
    private val detailsMs: Long = 10_000,
    private val settleMs: Long = 3_000,
) {
    private var startedAt = 0L
    private var firstReadAt: Long? = null
    private var lastFieldAt = 0L
    private var fields = emptyList<String>()

    fun start(now: Long) {
        startedAt = now
        firstReadAt = null
        fields = emptyList()
    }

    fun read(fields: List<String>, complete: Boolean, now: Long): ScanStatus? {
        if (complete) return ScanStatus.FILLED
        if (fields.isEmpty()) return null
        if (firstReadAt == null) firstReadAt = now
        if (fields != this.fields) lastFieldAt = now
        this.fields = fields
        return null
    }

    fun due(now: Long): ScanStatus? {
        val first = firstReadAt ?: return if (now - startedAt >= numberMs) ScanStatus.TIMED_OUT else null
        return if (now - lastFieldAt >= settleMs || now - first >= detailsMs) ScanStatus.PARTIAL else null
    }

    fun nextCheck(): Long =
        firstReadAt?.let { minOf(lastFieldAt + settleMs, it + detailsMs) } ?: (startedAt + numberMs)
}

internal fun analysisRotation(degrees: Int): Int = when (degrees) {
    in 45 until 135 -> Surface.ROTATION_270
    in 135 until 225 -> Surface.ROTATION_180
    in 225 until 315 -> Surface.ROTATION_90
    else -> Surface.ROTATION_0
}
