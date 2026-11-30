package com.taka4602.line_wnt

import com.taka4602.line_wnt.data.attachmentReadLimit
import com.taka4602.line_wnt.data.readAttachment
import org.junit.Assert.*
import org.junit.Test

class AttachmentInputTest {
    @Test fun lengthIsBoundedEvenWhenTheProviderDoesNotReportItsSize() {
        val contents = ByteArray(16385) { it.toByte() }
        assertArrayEquals(contents, readAttachment(contents.inputStream(), contents.size))
        val input = contents.inputStream()
        assertThrows(IllegalArgumentException::class.java) { readAttachment(input, 8192) }
        assertEquals(contents.size - 8193, input.available())
    }

    @Test fun theSmallerOfHeapBudgetAndFileLimitWins() {
        val reserve = 16L * 1024 * 1024
        assertEquals(0, attachmentReadLimit(100, reserve))
        assertEquals(50, attachmentReadLimit(100, reserve + 150))
        assertEquals(100, attachmentReadLimit(100, reserve + 1000))
    }
}
