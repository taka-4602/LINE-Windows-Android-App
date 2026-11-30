package com.taka4602.line_wnt

import com.taka4602.line_wnt.line.outgoingRequiresSealing
import org.junit.Assert.*
import org.junit.Test

class OutgoingSealingTest {
    @Test fun onlyExplicitUnsealedDirectPeersCanSendPlaintext() {
        assertFalse(outgoingRequiresSealing("u1") { -1 })
        assertTrue(outgoingRequiresSealing("u1") { 2 })
        for (version in listOf(null, 0, 1, 3)) {
            assertThrows(IllegalStateException::class.java) { outgoingRequiresSealing("u1") { version } }
        }
        assertThrows(IllegalStateException::class.java) { outgoingRequiresSealing("u1") { error("offline") } }
        assertThrows(IllegalStateException::class.java) { outgoingRequiresSealing("x1") { -1 } }
        for (to in listOf("c1", "r1")) assertTrue(outgoingRequiresSealing(to) { error("unexpected lookup") })
    }
}
