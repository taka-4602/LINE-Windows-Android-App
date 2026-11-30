package com.taka4602.line_wnt

import com.taka4602.line_wnt.data.PollingInterval
import com.taka4602.line_wnt.data.pollingDelay
import org.junit.Assert.assertEquals
import org.junit.Test

class PollingDelayTest {
    @Test fun backgroundFloorsOnlyApplyToEnabledRequestLoops() {
        for (interval in PollingInterval.entries) {
            assertEquals(0L, pollingDelay(interval, 0L, false))
            assertEquals(120000L, pollingDelay(interval, 120000L, false))
            assertEquals(5000L, pollingDelay(interval, 5000L, true))
        }
        assertEquals(30000L, pollingDelay(PollingInterval.ShortPoll, 5000L, false))
        assertEquals(30000L, pollingDelay(PollingInterval.FallbackCheck, 10000L, false))
        assertEquals(60000L, pollingDelay(PollingInterval.SafetyNetCheck, 25000L, false))
        assertEquals(2000L, pollingDelay(PollingInterval.LongPollFloor, 2000L, false))
    }
}
