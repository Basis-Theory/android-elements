package com.basistheory.scan

import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScanDeadlineTest {
    private val number = listOf("number")
    private val numberAndExpiry = listOf("number", "expiry")

    private fun started() = ScanDeadline().apply { start(0) }

    private fun ScanDeadline.frames(count: Int) = repeat(count) { analyzed() }

    @Test fun timesOutWhenNothingIsRead() {
        val deadline = started()
        assertEquals(20_000L, deadline.nextCheck())
        assertNull(deadline.due(19_999))
        assertEquals(ScanStatus.TIMED_OUT, deadline.due(20_000))
    }

    @Test fun fillsWhenAllFieldsAreComplete() {
        assertEquals(ScanStatus.FILLED, started().read(listOf("number", "expiry", "cvc"), true, 1_000))
    }

    @Test fun endsPartialThreeSecondsAfterLastNewField() {
        val deadline = started()
        assertNull(deadline.read(numberAndExpiry, false, 1_000))
        deadline.frames(4)
        assertEquals(4_000L, deadline.nextCheck())
        assertNull(deadline.due(3_999))
        assertEquals(ScanStatus.PARTIAL, deadline.due(4_000))
    }

    @Test fun newFieldRestartsSettle() {
        val deadline = started()
        deadline.read(number, false, 1_000)
        deadline.frames(4)
        deadline.read(numberAndExpiry, false, 3_000)
        deadline.frames(4)
        assertNull(deadline.due(5_000))
        assertEquals(6_000L, deadline.nextCheck())
        assertEquals(ScanStatus.PARTIAL, deadline.due(6_000))
    }

    @Test fun repeatedFieldsDoNotRestartSettle() {
        val deadline = started()
        deadline.read(number, false, 1_000)
        deadline.frames(2)
        deadline.read(number, false, 3_000)
        deadline.frames(2)
        assertEquals(ScanStatus.PARTIAL, deadline.due(4_000))
    }

    @Test fun capsDetailsTenSecondsAfterFirstRead() {
        val deadline = ScanDeadline(settleMs = 5_000).apply { start(0) }
        deadline.read(number, false, 1_000)
        deadline.read(numberAndExpiry, false, 5_000)
        deadline.read(listOf("number", "expiry", "cvc"), false, 9_000)
        assertEquals(11_000L, deadline.nextCheck())
        assertNull(deadline.due(10_999))
        assertEquals(ScanStatus.PARTIAL, deadline.due(11_000))
    }

    @Test fun firstReadReplacesNumberTimeout() {
        val deadline = started()
        deadline.read(number, false, 19_000)
        deadline.frames(4)
        assertNull(deadline.due(20_000))
        assertEquals(ScanStatus.PARTIAL, deadline.due(22_000))
    }

    @Test fun slowDeviceKeepsLookingUntilEnoughFramesAreAnalyzed() {
        val deadline = started()
        deadline.read(numberAndExpiry, false, 1_000)
        deadline.frames(3)
        assertNull(deadline.due(6_000))
        assertEquals(11_000L, deadline.nextCheck())
        deadline.analyzed()
        assertEquals(ScanStatus.PARTIAL, deadline.due(6_000))
    }

    @Test fun fastDeviceStillWaitsTheFullSettleTime() {
        val deadline = started()
        deadline.read(numberAndExpiry, false, 1_000)
        deadline.frames(10)
        assertEquals(4_000L, deadline.nextCheck())
        assertNull(deadline.due(3_999))
        assertEquals(ScanStatus.PARTIAL, deadline.due(4_000))
    }

    @Test fun newFieldRestartsTheFrameCount() {
        val deadline = started()
        deadline.read(number, false, 1_000)
        deadline.frames(4)
        deadline.read(numberAndExpiry, false, 2_000)
        deadline.frames(3)
        assertNull(deadline.due(9_000))
        deadline.analyzed()
        assertEquals(ScanStatus.PARTIAL, deadline.due(9_000))
    }

    @Test fun framesBeforeTheFirstReadDoNotCount() {
        val deadline = started()
        deadline.frames(10)
        deadline.read(number, false, 1_000)
        assertNull(deadline.due(5_000))
    }

    @Test fun slowDeviceStillEndsAtTheDetailsCap() {
        val deadline = started()
        deadline.read(number, false, 1_000)
        deadline.analyzed()
        assertNull(deadline.due(10_999))
        assertEquals(ScanStatus.PARTIAL, deadline.due(11_000))
    }

    @Test fun mapsDeviceOrientationToAnalysisRotation() {
        assertEquals(Surface.ROTATION_0, analysisRotation(0))
        assertEquals(Surface.ROTATION_0, analysisRotation(44))
        assertEquals(Surface.ROTATION_270, analysisRotation(45))
        assertEquals(Surface.ROTATION_270, analysisRotation(134))
        assertEquals(Surface.ROTATION_180, analysisRotation(135))
        assertEquals(Surface.ROTATION_180, analysisRotation(224))
        assertEquals(Surface.ROTATION_90, analysisRotation(225))
        assertEquals(Surface.ROTATION_90, analysisRotation(314))
        assertEquals(Surface.ROTATION_0, analysisRotation(315))
        assertEquals(Surface.ROTATION_0, analysisRotation(359))
    }
}
