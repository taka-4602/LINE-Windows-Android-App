package com.taka4602.line_wnt.line

/** A fresh explicit opt-out from a direct peer is the only plaintext text/media route. */
internal fun outgoingRequiresSealing(to: String, peerVersion: () -> Int?): Boolean =
    when (to.firstOrNull()) {
        'c', 'r' -> true
        'u' -> when (peerVersion()) {
            -1 -> false
            2 -> true
            else -> error("Unable to establish a supported Letter Sealing version.")
        }
        else -> error("Unknown chat type.")
    }
