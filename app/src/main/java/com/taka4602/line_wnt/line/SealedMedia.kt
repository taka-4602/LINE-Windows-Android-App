package com.taka4602.line_wnt.line

import java.util.UUID

internal class SealedObject(
    val path: String,
    val bytes: ByteArray,
    val name: String,
    val mime: String = "application/octet-stream",
)

/** Upload all objects before announcing them. Nothing sent to OBS includes the original filename or key. */
internal fun sendSealedMedia(
    data: ByteArray, mediaType: String, mimeType: String?, durationMs: Long?,
    upload: (SealedObject) -> LineClient.UploadedObject,
    prepare: (key: ByteArray, contentType: Int) -> (Map<String, String>) -> String,
): LineClient.UploadedObject {
    val (namespace, contentType) = when (mediaType) {
        "image", "gif" -> "emi" to ContentType.IMAGE
        "video" -> "emv" to ContentType.VIDEO
        "audio" -> "ema" to ContentType.AUDIO
        "file" -> "emf" to ContentType.FILE
        else -> error("Unsupported sealed attachment type.")
    }
    val video = contentType == ContentType.VIDEO
    val image = contentType == ContentType.IMAGE
    val key = Crypto.randomBytes(32)
    val announce = prepare(key, contentType)
    val encrypted = Crypto.encryptMedia(data, key, video)
    val directory = "/oa/r/talk/$namespace/"
    val requestId = UUID.randomUUID().toString()
    val normalizedMime = mimeType?.lowercase()?.substringBefore(';')?.trim()
    val videoMime = normalizedMime?.takeIf { it.matches(Regex("video/[a-z0-9.+-]+")) } ?: "video/mp4"
    val extension = when (normalizedMime) {
        "video/quicktime" -> "mov"
        "video/webm" -> "webm"
        "video/3gpp" -> "3gp"
        "video/3gpp2" -> "3g2"
        "video/x-matroska" -> "mkv"
        "video/x-msvideo" -> "avi"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/heic" -> "heic"
        "image/heif" -> "heif"
        "image/avif" -> "avif"
        else -> if (video) "mp4" else if (mediaType == "gif") "gif" else "jpg"
    }
    val primary = upload(SealedObject(
        directory + "reqid-" + requestId, encrypted.objectBytes,
        if (video) "video.$extension" else requestId,
        if (video) videoMime else "application/octet-stream",
    ))
    val id = primary.objectId
    check(id.matches(Regex("[A-Za-z0-9._~-]+")) && id != "." && id != "..") {
        "OBS returned an invalid attachment identifier."
    }

    if (image) {
        // The original already contains displayable image bytes. Reusing its identical
        // ciphertext avoids encrypting different plaintexts under the same CTR nonce.
        val preview = upload(SealedObject(directory + id + "__ud-preview", encrypted.objectBytes, "preview"))
        check(preview.objectId == id) { "OBS associated the preview with a different attachment." }
    }
    encrypted.chunkHashes?.let { upload(SealedObject(directory + id + "__ud-hash", it, "hash")) }

    val fileSize = if (video) data.size else encrypted.objectBytes.size
    val metadata = mutableMapOf("SID" to namespace, "OID" to id, "FILE_SIZE" to fileSize.toString())
    if (image) {
        metadata["MEDIA_CONTENT_INFO"] =
            """{"category":"original","fileSize":$fileSize,"extension":"$extension","animated":${mediaType == "gif"}}"""
    }
    if (video && durationMs != null && durationMs > 0) metadata["DURATION"] = durationMs.toString()
    return primary.copy(messageId = announce(metadata))
}

/** The successful TalkService reply is an unwrapped Message, with its server ID in field 4. */
internal fun attachmentMessageId(reply: Map<Int, Any?>): String =
    tStr(reply, 4)?.takeIf { (it.toLongOrNull() ?: 0L) > 0L }
        ?: error("The service did not confirm delivery. Check the chat before retrying.")
