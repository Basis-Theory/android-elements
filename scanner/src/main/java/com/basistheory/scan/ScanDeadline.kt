package com.basistheory.scan

import android.view.Surface

internal class ScanDeadline(
    private val numberMs: Long = 20_000,
    private val detailsMs: Long = 10_000,
    private val settleMs: Long = 3_000,
    private val settleFrames: Int = 4,
) {
    private var startedAt = 0L
    private var firstReadAt: Long? = null
    private var lastFieldAt = 0L
    private var framesSinceField = 0
    private var fields = emptyList<String>()

    fun start(now: Long) {
        startedAt = now
        firstReadAt = null
        framesSinceField = 0
        fields = emptyList()
    }

    // Settling also waits for analyzed frames, so a slow device is not cut off before it has looked again.
    fun analyzed() {
        if (firstReadAt != null) framesSinceField++
    }

    fun read(fields: List<String>, complete: Boolean, now: Long): ScanStatus? {
        if (complete) return ScanStatus.FILLED
        if (fields.isEmpty()) return null
        if (firstReadAt == null) firstReadAt = now
        if (fields != this.fields) {
            lastFieldAt = now
            framesSinceField = 0
        }
        this.fields = fields
        return null
    }

    fun due(now: Long): ScanStatus? {
        val first = firstReadAt ?: return if (now - startedAt >= numberMs) ScanStatus.TIMED_OUT else null
        val settled = now - lastFieldAt >= settleMs && framesSinceField >= settleFrames
        return if (settled || now - first >= detailsMs) ScanStatus.PARTIAL else null
    }

    fun nextCheck(): Long {
        val first = firstReadAt ?: return startedAt + numberMs
        return if (framesSinceField >= settleFrames) minOf(lastFieldAt + settleMs, first + detailsMs) else first + detailsMs
    }
}

internal fun analysisRotation(degrees: Int): Int = when (degrees) {
    in 45 until 135 -> Surface.ROTATION_270
    in 135 until 225 -> Surface.ROTATION_180
    in 225 until 315 -> Surface.ROTATION_90
    else -> Surface.ROTATION_0
}
