package com.taka4602.line_wnt

import com.taka4602.line_wnt.line.ContentType
import com.taka4602.line_wnt.line.Crypto
import com.taka4602.line_wnt.line.LineClient
import com.taka4602.line_wnt.line.SealedObject
import com.taka4602.line_wnt.line.attachmentMessageId
import com.taka4602.line_wnt.line.sendSealedMedia
import org.junit.Assert.*
import org.junit.Test

class SealedMediaUploadTest {
    private val receipt = LineClient.UploadedObject("server-object", "digest")
    private val data = ByteArray(128 * 1024 + 19) { (it * 31).toByte() }

    @Test fun onlyAnAcknowledgedMessageIdConfirmsDelivery() {
        assertEquals("4294967296", attachmentMessageId(mapOf(4 to "4294967296".toByteArray())))
        for (reply in listOf(emptyMap(), mapOf(4 to ""), mapOf(4 to "-1"))) {
            assertThrows(IllegalStateException::class.java) { attachmentMessageId(reply) }
        }
    }

    @Test fun imageUploadsOnlyCiphertextAndAnnouncesAfterTheMatchingPreview() {
        val objects = mutableListOf<SealedObject>()
        lateinit var key: ByteArray
        var announced = false
        val result = sendSealedMedia(data, "gif", "image/gif", null, upload = {
            assertFalse(announced)
            objects.add(it)
            receipt
        }, prepare = { material, type ->
            assertTrue(objects.isEmpty())
            assertEquals(ContentType.IMAGE, type)
            key = material
            { metadata ->
                assertEquals(2, objects.size)
                assertEquals("emi", metadata["SID"])
                assertEquals(receipt.objectId, metadata["OID"])
                assertEquals((data.size + 32).toString(), metadata["FILE_SIZE"])
                assertTrue(metadata["MEDIA_CONTENT_INFO"]!!.contains(""""animated":true"""))
                announced = true
                "42"
            }
        })
        assertEquals(receipt.copy(messageId = "42"), result)
        assertTrue(announced)
        assertTrue(objects[0].path.startsWith("/oa/r/talk/emi/reqid-"))
        assertEquals("/oa/r/talk/emi/server-object__ud-preview", objects[1].path)
        assertSame(objects[0].bytes, objects[1].bytes)
        assertFalse(data.contentEquals(objects[0].bytes.copyOf(data.size)))
        assertArrayEquals(data, Crypto.decryptMedia(objects[0].bytes, key))
    }

    @Test fun videoPublishesTheChunkDigestSidecarAndNoFakeImagePreview() {
        val objects = mutableListOf<SealedObject>()
        val key = arrayOfNulls<ByteArray>(1)
        sendSealedMedia(data, "video", "video/webm", 4510, upload = {
            objects.add(it)
            receipt
        }, prepare = { material, type ->
            assertEquals(ContentType.VIDEO, type)
            key[0] = material
            { metadata ->
                assertEquals(2, objects.size)
                assertEquals("emv", metadata["SID"])
                assertEquals("4510", metadata["DURATION"])
                assertEquals(data.size.toString(), metadata["FILE_SIZE"])
                "43"
            }
        })
        val main = objects[0]
        assertEquals("video/webm", main.mime)
        assertEquals("/oa/r/talk/emv/server-object__ud-hash", objects[1].path)
        val digests = Crypto.sha256(main.bytes.copyOfRange(0, 128 * 1024)) +
            Crypto.sha256(main.bytes.copyOfRange(128 * 1024, data.size))
        assertArrayEquals(digests, objects[1].bytes)
        val macKey = Crypto.hkdfSha256(key[0]!!, "FileEncryption".toByteArray(), 76).copyOfRange(32, 64)
        assertArrayEquals(Crypto.hmacSha256(macKey, digests), main.bytes.copyOfRange(data.size, data.size + 32))
        assertArrayEquals(data, Crypto.decryptMedia(main.bytes, key[0]!!, video = true))
    }

    @Test fun keyPreparationAndUploadFailuresNeverAnnounceTheAttachment() {
        var uploads = 0
        var announced = false
        assertThrows(IllegalStateException::class.java) {
            sendSealedMedia(data, "image", null, null, upload = { uploads++; receipt },
                prepare = { _, _ -> error("no keys") })
        }
        assertEquals(0, uploads)
        for (failedPart in 1..2) {
            uploads = 0
            assertThrows(IllegalStateException::class.java) {
                sendSealedMedia(data, "video", null, null, upload = {
                    uploads++
                    if (uploads == failedPart) error("upload failed")
                    receipt
                }, prepare = { _, _ -> { _ -> announced = true; "44" } })
            }
            assertEquals(failedPart, uploads)
            assertFalse(announced)
        }
        assertThrows(IllegalStateException::class.java) {
            sendSealedMedia(data, "image", null, null,
                upload = { if (it.path.endsWith("__ud-preview")) receipt.copy(objectId = "another") else receipt },
                prepare = { _, _ -> { _ -> announced = true; "44" } })
        }
        assertFalse(announced)
    }
}
