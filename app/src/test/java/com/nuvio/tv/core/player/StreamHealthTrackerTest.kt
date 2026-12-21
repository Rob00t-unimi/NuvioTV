package com.nuvio.tv.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StreamHealthTrackerTest {

    @Before
    fun setUp() {
        StreamHealthTracker.resetForTests()
    }

    @Test
    fun parseBitrateMbps_handlesUnits() {
        assertEquals(2.5, StreamHealthTracker.parseBitrateMbps("2.5 Mbps")!!, 0.001)
        assertEquals(1.8, StreamHealthTracker.parseBitrateMbps("1,8 mbps")!!, 0.001)
        assertEquals(0.5, StreamHealthTracker.parseBitrateMbps("500 kbps")!!, 0.001)
        assertEquals(1000.0, StreamHealthTracker.parseBitrateMbps("1 Gbps")!!, 0.001)
        assertNull(StreamHealthTracker.parseBitrateMbps("unknown"))
        assertNull(StreamHealthTracker.parseBitrateMbps(null))
    }

    @Test
    fun providerScore_boostsAndPenalizesWithinBounds() {
        StreamHealthTracker.recordPlaybackSuccess("VixSrc", bitrateMbps = 4.0, startupMs = 1500)
        assertEquals(4.0, StreamHealthTracker.providerScoreDelta("vixsrc"), 0.001)

        StreamHealthTracker.recordPlaybackFailure("vixsrc")
        assertEquals(-24.0, StreamHealthTracker.providerScoreDelta("VIXSRC"), 0.001)

        repeat(10) { StreamHealthTracker.recordPlaybackFailure("vixsrc") }
        assertEquals(-80.0, StreamHealthTracker.providerScoreDelta("vixsrc"), 0.001)
    }

    @Test
    fun bandwidthEstimate_penalizesExcessiveBitrate() {
        StreamHealthTracker.recordPlaybackSuccess("sc", bitrateMbps = 10.0)
        val bw = StreamHealthTracker.currentEstimatedBandwidthMbps()!!
        assertEquals(15.0, bw, 0.001)
        assertEquals(0.0, StreamHealthTracker.bitratePenalty(8.0), 0.001)
        assertEquals(-35.0, StreamHealthTracker.bitratePenalty(12.0), 0.001)
        assertEquals(-60.0, StreamHealthTracker.bitratePenalty(20.0), 0.001)

        StreamHealthTracker.recordBufferingStall("sc", bitrateMbps = 10.0)
        assertTrue(StreamHealthTracker.currentEstimatedBandwidthMbps()!! < bw)
    }
}
