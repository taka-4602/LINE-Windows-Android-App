package com.taka4602.line_wnt

import com.taka4602.line_wnt.data.backgroundPaced
import org.junit.Assert.assertEquals
import org.junit.Test

class BackgroundPaceTest {
    @Test fun floorOnlyStretchesLoopsThatAreOn() {
        // Off stays off — a floor must never resurrect a disabled loop.
        assertEquals(0L, backgroundPaced(0L, 30_000L, true))
        // Slower-than-floor settings keep the user's longer interval.
        assertEquals(120_000L, backgroundPaced(120_000L, 30_000L, true))
        // A fast loop is stretched up to the floor, not replaced by it.
        assertEquals(30_000L, backgroundPaced(5_000L, 30_000L, true))
    }

    @Test fun foregroundAndOffFloorLeaveEverythingAlone() {
        assertEquals(5_000L, backgroundPaced(5_000L, 30_000L, false))
        assertEquals(5_000L, backgroundPaced(5_000L, 0L, true))
    }
}
