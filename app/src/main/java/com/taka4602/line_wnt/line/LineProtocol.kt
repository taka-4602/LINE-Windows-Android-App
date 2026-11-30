package com.taka4602.line_wnt.line

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * DESKTOPWIN (LINE for Windows 26.6.0.4004) protocol core.
 *
 * Verified live against legy.line-apps.com (see recon/FINDINGS.md):
 *   - plain Thrift over HTTP, no legy AES wrap
 *   - TCompact for /S4, /SYNC5, /acct paths, /api/v4p/rs
 *   - TBinary still accepted on /api/v3/TalkService.do
 *   - auth = X-Line-Access: <accessTokenV3 JWT>
 *
 * Reuses Thrift.kt (packCompact/unpackCompact, fields{}) and Crypto.kt
 * (x25519, AES-GCM/CBC, sha256, xorHalf, i32be) from the old app —
 * drop both files into the same package.
 */
class LineProtocol(
    var accessToken: String? = null,
    var certificate: String? = null,
    var mid: String? = null,
    var refreshToken: String? = null,
    var selfKeyId: Int = 0,
    var selfPrivKey: ByteArray? = null,
    var selfPubKey: ByteArray? = null,
) {
    companion object {
        const val APP_VER = "26.6.0.4004"
        const val OS_VER = "10.0.26200-11NT"
        const val HOST = "legy-jp.line-apps.com"   // legy.line-apps.com also works
        const val SQ_V1 = "/acct/lgn/sq/v1"
        const val SQ_LP = "/acct/lp/lgn/sq/v1"
        const val TALK = "/S4"
        const val AUTH_V4 = "/api/v4p/rs"
        const val TALK_V3 = "/api/v3/TalkService.do" // TBinary legacy path
        val APP_HEADER = "DESKTOPWIN\t$APP_VER\tWINDOWS\t$OS_VER"
        const val UA = "DESKTOP:WINDOWS:$OS_VER($APP_VER)"
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(200, TimeUnit.SECONDS)   // long-poll calls
        .build()

    private fun baseHeaders(b: Request.Builder, token: String? = accessToken) = b.apply {
        header("Accept-Encoding", "gzip, deflate")
        header("Content-Type", "application/x-thrift")
        header("User-Agent", UA)
        header("X-LAP", "5")
        header("X-LPV", "1")
        header("X-Line-Application", APP_HEADER)
        header("x-lal", "ja_JP")
        token?.let { header("X-Line-Access", it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun post(path: String, method: String, params: List<TField>,
                     token: String? = accessToken,
                     extraHeaders: Map<String, String> = emptyMap(),
                     compact: Boolean = true): Map<Int, Any?> {
        val body = (if (compact) packCompact(method, params)
                    else packBinary(method, params))
            .toRequestBody("application/x-thrift".toMediaType())
        val rb = baseHeaders(Request.Builder().url("https://$HOST$path").post(body), token)
        extraHeaders.forEach { (k, v) -> rb.header(k, v) }
        val resp = http.newCall(rb.build()).execute()
        return if (compact) unpackCompact(resp.body!!.bytes())
        else unpackBinary(resp.body!!.bytes())
    }

    // ---------------------------------------------------------------
    // QR + PIN login (SecondaryQrCodeLoginService)
    // ---------------------------------------------------------------

    data class QrLoginStart(
        val sqr: String, val qrUrl: String, val nonce: String,
        val secretPriv: ByteArray,
    )

    /** Step 1-2: create session + QR.  Show [QrLoginStart.qrUrl] as a QR image. */
    fun qrLoginBegin(): QrLoginStart {
        val sqr = post(SQ_V1, "createSession", emptyList(), token = null)[1] as String
        val r = post(SQ_V1, "createQrCodeForSecure",
            fields { struct(1) { str(1, sqr) } }, token = null)
        val url = r[1] as String
        val nonce = r[4] as String
        // x25519 keypair -> "?secret=<b64 pub>&e2eeVersion=1"
        val (priv, pub) = Crypto.x25519KeyPair()
        val enc = java.net.URLEncoder.encode(
            pub.b64(), "UTF-8")
        return QrLoginStart(sqr, "$url?secret=$enc&e2eeVersion=1", nonce, priv)
    }

    /** Step 3: long-poll until the phone scans the QR (call off-main-thread). */
    fun qrLoginWaitScan(s: QrLoginStart) {
        post(SQ_LP, "checkQrCodeVerified",
            fields { struct(1) { str(1, s.sqr) } },
            token = s.sqr, extraHeaders = mapOf("x-lst" to "150000"))
    }

    /**
     * Step 4-6: certificate check; without one we get a PIN the user types on
     * the phone.  Returns the PIN (null if certificate already verified).
     */
    fun qrLoginVerify(s: QrLoginStart): String? {
        val req = fields {
            struct(1) {
                str(1, s.sqr)
                certificate?.let { str(2, it) }
            }
        }
        return try {
            post(SQ_V1, "verifyCertificate", req, token = null)
            null
        } catch (e: LineServiceError) {
            val pin = post(SQ_V1, "createPinCode",
                fields { struct(1) { str(1, s.sqr) } }, token = null)[1] as String
            post(SQ_LP, "checkPinCodeVerified",
                fields { struct(1) { str(1, s.sqr) } },
                token = s.sqr, extraHeaders = mapOf("x-lst" to "150000"))
            pin
        }
    }

    /** Step 7: finish login — fills token/cert/mid + E2EE self key. */
    fun qrLoginFinish(s: QrLoginStart) {
        val e = post(SQ_V1, "qrCodeLoginV2ForSecure", fields {
            struct(1) {
                str(1, s.sqr)
                str(2, OS_VER)          // systemName
                str(3, "DESKTOPWIN")    // modelName
                bool(4, true)           // autoLoginIsRequired
                str(5, s.nonce)         // secureCode
            }
        }, token = null)
        certificate = e[1] as String
        val t3 = e[3] as Map<Int, Any?>
        accessToken = t3[1] as String
        refreshToken = t3[2] as String
        mid = e[4] as String
        decodeKeyChain(e[10] as Map<String, String>, s.secretPriv)
    }

    /** encryptedKeyChain -> self E2EE keypair (AES-CBC, shared w/ sqr secret). */
    private fun decodeKeyChain(meta: Map<String, String>, sqrPriv: ByteArray) {
        val shared = Crypto.x25519Shared(sqrPriv,
            meta.getValue("publicKey").unb64())
        val key = Crypto.sha256(shared, "Key".toByteArray())
        val iv = Crypto.xorHalf(Crypto.sha256(shared, "IV".toByteArray()))
        val kc = Crypto.aesCbcDecryptNoPad(key, iv,
            meta.getValue("encryptedKeyChain").unb64())
        val unpadded = Crypto.pkcs7Unpad(kc)
        // payload: TCompact list<list<struct{1:ver,2:keyId,4:pub,5:priv,6:time}>>
        val k = CompactListReader(unpadded).readKeyChainEntry()
        selfKeyId = k[2] as Int
        selfPubKey = k[4] as ByteArray
        selfPrivKey = k[5] as ByteArray
    }

    /** Minimal reader for the keychain's list-of-structs payload. */
    private class CompactListReader(private val d: ByteArray) {
        private var p = 0
        private fun u8() = d[p++].toInt() and 0xFF
        private fun varint(): Long {
            var r = 0L; var s = 0
            while (true) { val b = u8(); r = r or ((b and 0x7F).toLong() shl s)
                if (b and 0x80 == 0) return r; s += 7 }
        }
        private fun zigzag(n: Long) = (n ushr 1) xor -(n and 1)
        private fun readListHeader(): Pair<Int, Int> {
            val b = u8(); var n = b shr 4
            if (n == 15) n = varint().toInt()
            return n to (b and 0x0F)
        }
        fun readKeyChainEntry(): Map<Int, Any?> {
            val (n1, t1) = readListHeader()   // outer list
            check(t1 == 9 || t1 == 12)
            val (n2, t2) = readListHeader()   // inner list
            check(t2 == 12)
            check(n1 == 1 && n2 == 1)
            val out = LinkedHashMap<Int, Any?>()
            var lastFid = 0
            while (true) {
                val b = u8(); if (b == 0) break
                val ctype = b and 0x0F
                lastFid = if (b shr 4 == 0) zigzag(varint()).toInt()
                          else lastFid + (b shr 4)
                out[lastFid] = when (ctype) {
                    4, 5 -> zigzag(varint()).toInt()   // i16/i32
                    6 -> zigzag(varint())              // i64
                    8 -> { val n = varint().toInt()
                        d.copyOfRange(p, p + n).also { p += n } }
                    else -> error("keychain ctype $ctype")
                }
            }
            return out
        }
    }

    // ---------------------------------------------------------------
    // contacts / chats / history
    // ---------------------------------------------------------------

    fun getProfile() = post(TALK, "getProfile", emptyList())

    @Suppress("UNCHECKED_CAST")
    fun getAllContactIds(): List<String> =
        post(TALK, "getAllContactIds", emptyList())[0] as List<String>

    @Suppress("UNCHECKED_CAST")
    fun getContacts(mids: List<String>): List<Map<Int, Any?>> {
        val r = post(TALK, "getContacts", fields {
            strList(2, mids)
        })
        return (r[0] ?: r[1]) as List<Map<Int, Any?>>
    }

    @Suppress("UNCHECKED_CAST")
    fun getMessageBoxes(): Map<Int, Any?> = post(TALK, "getMessageBoxes", fields {
        struct(2) {           // NB: request lives in field 2, not 1
            i32(1, 0); i32(2, 0); i32(3, 0); i32(4, 0)
            bool(5, true); i32(6, 0); bool(7, false)
        }
    })

    @Suppress("UNCHECKED_CAST")
    fun getPreviousMessages(boxId: String, deliveredTime: Long, messageId: Long,
                            count: Int = 50): List<Map<Int, Any?>> =
        post(TALK, "getPreviousMessagesV2WithRequest", fields {
            struct(2) {
                str(1, boxId)
                struct(2) { i64(1, deliveredTime); i64(2, messageId) }
                i32(3, count); bool(4, true); bool(5, false)
            }
            i32(3, 4)
        })[0] as List<Map<Int, Any?>>

    fun getLastOpRevision(): Long =
        (post(TALK, "getLastOpRevision", emptyList())[0] as Number).toLong()

    // ---------------------------------------------------------------
    // E2EE v2 1:1 messages (AES-256-GCM)
    // ---------------------------------------------------------------

    @Suppress("UNCHECKED_CAST")
    private fun negotiate(peerMid: String): Triple<Int, Int, ByteArray> {
        val r = post(TALK, "negotiateE2EEPublicKey", fields { str(2, peerMid) })
        val res = (r[0] as? Map<Int, Any?>) ?: r
        val pk = res[2] as Map<Int, Any?>
        val spec = (res[3] as? Int) ?: 2
        return Triple(spec, pk[2] as Int, pk[4] as ByteArray)
    }

    private fun beToInt(b: ByteArray): Int {
        var v = 0; for (x in b) v = v * 256 + (x.toInt() and 0xFF); return v
    }

    private fun aad(to: String, from: String, sKid: Int, rKid: Int,
                    ver: Int = 2, ctype: Int = 0) =
        to.toByteArray() + from.toByteArray() +
                Crypto.i32be(sKid) + Crypto.i32be(rKid) +
                Crypto.i32be(ver) + Crypto.i32be(ctype)

    fun encryptText(to: String, text: String): List<ByteArray> {
        val priv = selfPrivKey ?: error("no self key")
        val (_, rKid, rPub) = negotiate(to)
        val shared = Crypto.x25519Shared(priv, rPub)
        val salt = Crypto.randomBytes(16)
        val sign = Crypto.randomBytes(16)
        val gcmKey = Crypto.sha256(shared, salt, "Key".toByteArray())
        val enc = Crypto.aesGcmEncrypt(gcmKey, sign,
            JSONObject().put("text", text).toString().toByteArray(),
            aad(to, mid!!, selfKeyId, rKid))
        return listOf(salt, enc, sign, Crypto.i32be(selfKeyId), Crypto.i32be(rKid))
    }

    fun sendText(to: String, text: String): Map<Int, Any?> {
        val chunks = encryptText(to, text)
        return post(TALK, "sendMessage", fields {
            i32(1, 1)
            struct(2) {
                str(2, to); i64(5, 0); i64(6, 0); bool(14, false)
                i32(15, 0)
                strMap(18, mapOf("e2eeVersion" to "2", "contentType" to "0",
                                 "e2eeMark" to "2"))
                byte(19, 0)
                binList(20, chunks)
            }
        })
    }

    @Suppress("UNCHECKED_CAST")
    fun decryptText(m: Map<Int, Any?>): String {
        val from = m[1] as String
        val to = m[2] as String
        val toType = (m[3] as Int)
        val meta = m[18] as? Map<String, String> ?: emptyMap()
        val chunks = (m[20] as List<Any?>).map {
            when (it) { is ByteArray -> it; is String -> it.toByteArray()
                else -> error("chunk") } }
        val sKid = beToInt(chunks[3])
        val rKid = beToInt(chunks[4])
        val priv = selfPrivKey ?: error("no self key")
        check(toType == 0) { "group E2EE not implemented" }
        val (_, _, peerPub) = negotiate(if (from == mid) to else from)
        val shared = Crypto.x25519Shared(priv, peerPub)
        val spec = meta["e2eeVersion"]?.toInt() ?: 2
        return if (spec == 2) {
            val gcmKey = Crypto.sha256(shared, chunks[0], "Key".toByteArray())
            val d = Crypto.aesGcmDecrypt(gcmKey, chunks[2], chunks[1],
                aad(to, from, sKid, rKid, spec, (m[15] as? Int) ?: 0))
            JSONObject(String(d)).optString("text")
        } else {
            val k = Crypto.sha256(shared, chunks[0], "Key".toByteArray())
            val iv = Crypto.xorHalf(Crypto.sha256(shared, chunks[0], "IV".toByteArray()))
            String(Crypto.pkcs7Unpad(Crypto.aesCbcDecryptNoPad(k, iv, chunks[1])))
        }
    }
}
