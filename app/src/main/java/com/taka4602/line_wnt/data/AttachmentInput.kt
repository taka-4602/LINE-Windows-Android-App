package com.taka4602.line_wnt.data

import java.io.ByteArrayOutputStream
import java.io.InputStream

internal fun attachmentReadLimit(fileLimit: Int, freeHeap: Long): Int {
    // Leave room for the UI, stream buffer growth, the input and the tagged ciphertext.
    val available = (freeHeap - 16L * 1024 * 1024).coerceAtLeast(0)
    return minOf(fileLimit.toLong(), available / 3).toInt()
}

internal fun readAttachment(input: InputStream, limit: Int): ByteArray {
    require(limit > 0) { "Not enough memory to prepare an attachment." }
    val output = ByteArrayOutputStream(minOf(limit, DEFAULT_BUFFER_SIZE))
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val remaining = limit - output.size()
        if (remaining == 0) {
            require(input.read() == -1) { "This attachment is too large to send on this device." }
            break
        }
        val count = input.read(buffer, 0, minOf(buffer.size, remaining))
        if (count == -1) break
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
