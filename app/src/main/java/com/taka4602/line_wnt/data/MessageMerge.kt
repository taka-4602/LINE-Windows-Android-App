package com.taka4602.line_wnt.data

import com.taka4602.line_wnt.line.Message

/**
 * Combine what we already hold with a fresh fetch, oldest first.
 *
 * Merging rather than replacing matters twice over: a message that arrived
 * by long-poll while the fetch was in flight would otherwise vanish, and a
 * copy we decrypted locally (our own sealed sends, where we know the
 * plaintext outright) must not lose to an undecryptable copy from the
 * server.
 */
internal fun mergeMessages(existing: List<Message>, fetched: List<Message>): List<Message> {
    val byKey = LinkedHashMap<String, Message>()
    for (msg in existing + fetched) {
        val key = msg.id ?: "${msg.createdTime}/${msg.sender}"
        val previous = byKey[key]
        var winner = when {
            previous == null -> msg
            previous.text.isNullOrEmpty() -> msg
            msg.text.isNullOrEmpty() -> previous
            else -> msg
        }
        // An unsend scrubs the server copy, not ours — when the stripped
        // version loses to our decrypted one, carry the flag over so the
        // message stays readable and merely marked.
        if (winner !== msg && msg.contentMetadata["UNSENT"] == "true") {
            winner = winner.copy(
                contentMetadata = winner.contentMetadata + ("UNSENT" to "true")
            )
        }
        // Reactions live on the server copy, not on ours — when the
        // decrypted local copy wins the body, still take what the server
        // reports for the badge.
        if (winner !== msg && winner.reactions != msg.reactions) {
            winner = winner.copy(reactions = msg.reactions)
        }
        byKey[key] = winner
    }
    val merged = byKey.values.sortedBy { it.createdTime ?: 0L }

    // Hand back the instances we already had when nothing actually moved.
    // A re-fetch produces fresh Message objects, and the ByteArray in
    // `chunks` compares by identity, so those would never be equal — the
    // StateFlow would re-emit on every refresh and recompose the whole
    // conversation several times a minute for no reason.
    val unchanged = merged.size == existing.size && merged.indices.all { i ->
        merged[i].id == existing[i].id && merged[i].text == existing[i].text &&
            merged[i].contentMetadata["UNSENT"] == existing[i].contentMetadata["UNSENT"] &&
            merged[i].reactions == existing[i].reactions
    }
    return if (unchanged) existing else merged
}
