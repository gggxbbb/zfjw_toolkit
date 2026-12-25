package icu.gxb.xzhmu_toolkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureWaitTest {
    @Test
    fun countsOnlyNetworkTimeAndRejectsStaleActions() {
        val queue = CaptureQueue(CaptureKind.entries, CapturePurpose.Foreground)
        queue.fetch(100)
        val initial = checkNotNull(queue.skipCandidate)
        queue.progressReceived(5_100)
        assertSame(initial, queue.skipCandidate)
        assertFalse(queue.canSkip(initial, 10_099))
        assertTrue(queue.canSkip(initial, 10_100))
        queue.fetch(20_000)
        val second = checkNotNull(queue.skipCandidate)
        assertNotSame(initial, second)
        assertFalse(queue.canSkip(initial, 40_000))
        queue.awaitInput(23_000)
        assertNull(queue.skipCandidate)
        queue.progressReceived(60_000)
        val resumed = checkNotNull(queue.skipCandidate)
        assertEquals(7_000L, resumed.remainingMillis(60_000))
        assertFalse(queue.canSkip(resumed, 66_999))
        assertTrue(queue.canSkip(resumed, 67_000))
        queue.advance(SyncStep.Skipped)
        queue.fetch(67_000)
        assertFalse(queue.canSkip(resumed, 77_000))
        assertTrue(queue.hasPassedModule(CaptureKind.Grades.path))
        assertFalse(queue.hasPassedModule(CaptureKind.Plan.path))
        assertFalse(queue.hasPassedModule("/"))
        assertEquals(10_000L, checkNotNull(queue.skipCandidate).remainingMillis(67_000))
        queue.stage = BrowserStage.Portal
        assertNull(queue.skipCandidate)
    }

    @Test
    fun excludesBackgroundAndFinalModules() {
        val single = CaptureQueue(listOf(CaptureKind.Exams), CapturePurpose.Foreground)
        single.fetch(0)
        assertNull(single.skipCandidate)
        val background = CaptureQueue(CaptureKind.entries, CapturePurpose.DataSync)
        background.fetch(0)
        assertNull(background.skipCandidate)
        val queue = CaptureQueue(listOf(CaptureKind.Grades, CaptureKind.Exams), CapturePurpose.Foreground)
        queue.fetch(0)
        queue.advance(SyncStep.Complete)
        queue.fetch(12_000)
        assertNull(queue.skipCandidate)
    }
}
