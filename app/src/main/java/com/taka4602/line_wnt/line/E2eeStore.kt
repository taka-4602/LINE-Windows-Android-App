package com.taka4602.line_wnt.line

import android.system.Os
import android.system.OsConstants
import android.util.Log
import com.taka4602.line_wnt.storage.DeviceCipher
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class E2eeKey(
    val keyId: Int,
    val privKey: ByteArray,
    val pubKey: ByteArray,
    val e2eeVersion: Int,
) {
    fun toJson(): String = JSONObject().apply {
        put("keyId", keyId)
        put("privKey", privKey.b64())
        put("pubKey", pubKey.b64())
        put("e2eeVersion", e2eeVersion)
    }.toString()

    // ByteArray fields make the generated equals/hashCode identity-based, which
    // is wrong for a value type that gets compared across reloads.
    override fun equals(other: Any?): Boolean =
        other is E2eeKey && keyId == other.keyId && privKey.contentEquals(other.privKey)

    override fun hashCode(): Int = keyId * 31 + privKey.contentHashCode()

    companion object {
        fun fromJson(s: String): E2eeKey = JSONObject(s).let {
            E2eeKey(it.getInt("keyId"), it.getString("privKey").unb64(),
                it.getString("pubKey").unb64(), it.optInt("e2eeVersion", 1))
        }
    }
}

/** Device-bound private keys and certificates alongside the public-key cache. */
class E2eeStore(private val savePath: File) {

    private val keyDir get() = dir(".e2eeKeys")
    private val pubDir get() = dir(".e2eePublicKeys")
    private val groupDir get() = dir(".e2eeGroupKeys")

    private fun dir(name: String) = File(savePath, name).apply { mkdirs() }

    private fun read(f: File): String? = if (f.exists()) f.readText() else null

    private fun write(f: File, data: String) = try {
        f.writeText(data)
    } catch (e: Exception) {
        Log.w(TAG, "could not write ${f.name}: $e")
    }

    // Values use a separate filename so a damaged envelope cannot become legacy plaintext.
    private fun secretFile(dir: File, name: String): File {
        require('/' !in name && name.isNotEmpty()) { "Invalid account storage name" }
        return File(dir, name)
    }

    private fun sealed(file: File) = File(file.parentFile, file.name + ".sealed")
    private fun purpose(file: File) = "wnt/" + file.parentFile!!.name + "/" + file.name

    private fun writeSecret(file: File, value: String) = synchronized(FILE_LOCK) {
        val envelope = DeviceCipher.encrypt(value, purpose(file))
        val temp = File.createTempFile("write-", ".tmp", file.parentFile)
        try {
            FileOutputStream(temp).use { output ->
                output.write(envelope.toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            Os.rename(temp.path, sealed(file).path)
            // Make the new directory entry durable before deleting the only legacy copy.
            val directory = Os.open(file.parent!!, OsConstants.O_RDONLY, 0)
            try {
                Os.fsync(directory)
            } finally {
                Os.close(directory)
            }
            eraseLegacy(file)
        } finally {
            temp.delete()
        }
    }

    private fun eraseLegacy(file: File) {
        check(!file.exists() || file.delete()) { "Could not remove legacy account data" }
    }

    private fun readSecret(file: File): String? = synchronized(FILE_LOCK) {
        val encrypted = sealed(file)
        when {
            encrypted.exists() -> DeviceCipher.decrypt(encrypted.readText(), purpose(file)).also {
                eraseLegacy(file)
            }
            file.exists() -> file.readText().also { writeSecret(file, it) }
            else -> null
        }
    }

    /** Include unused key IDs and old certificates when upgrading an installation. */
    fun migrateLegacySecrets() = synchronized(FILE_LOCK) {
        for ((directory, extension) in listOf(keyDir to "json", groupDir to "json", dir(".data") to "crt")) {
            val files = checkNotNull(directory.listFiles()) { "Could not list stored account data" }
            files.filter { it.isFile && it.extension == extension }.forEach { readSecret(it) }
        }
    }

    // -- our own identity key ---------------------------------------------

    /** Written under both the mid and the key id, matching the Python layout. */
    fun saveSelfKey(key: E2eeKey, mid: String? = null): Unit = synchronized(FILE_LOCK) {
        val data = key.toJson()
        writeSecret(secretFile(keyDir, "key_${key.keyId}.json"), data)
        if (mid != null) writeSecret(secretFile(keyDir, "$mid.json"), data)
    }

    fun loadSelfKeyByMid(mid: String): E2eeKey? =
        readSecret(secretFile(keyDir, "$mid.json"))?.let { runCatching { E2eeKey.fromJson(it) }.getOrNull() }

    fun loadSelfKeyById(keyId: Int): E2eeKey? =
        readSecret(secretFile(keyDir, "key_$keyId.json"))?.let { runCatching { E2eeKey.fromJson(it) }.getOrNull() }

    fun backfillMid(mid: String, key: E2eeKey) = writeSecret(secretFile(keyDir, "$mid.json"), key.toJson())

    // -- peer public keys --------------------------------------------------

    /**
     * Cached by key id, because negotiateE2EEPublicKey only ever returns a
     * peer's *current* key — once they rotate, older messages become
     * undecryptable unless the old key was captured earlier.
     */
    fun loadPeerKey(keyId: Int): ByteArray? =
        read(File(pubDir, "key_id_$keyId.json"))
            ?.let { runCatching { JSONObject(it).getString("keyData").unb64() }.getOrNull() }

    fun savePeerKey(mid: String, keyId: Int, keyData: ByteArray) = write(
        File(pubDir, "key_id_$keyId.json"),
        JSONObject().put("mid", mid).put("keyData", keyData.b64()).toString()
    )

    // -- group shared keys -------------------------------------------------

    fun loadGroupKey(groupMid: String): Pair<Int, ByteArray>? =
        readSecret(secretFile(groupDir, "$groupMid.json"))?.let {
            runCatching {
                val o = JSONObject(it)
                o.getInt("keyId") to o.getString("privKey").unb64()
            }.getOrNull()
        }

    fun saveGroupKey(groupMid: String, keyId: Int, privKey: ByteArray) = writeSecret(
        secretFile(groupDir, "$groupMid.json"),
        JSONObject().put("keyId", keyId).put("privKey", privKey.b64()).toString()
    )

    // -- device certificate ------------------------------------------------

    fun loadCert(email: String): String? = readSecret(secretFile(dir(".data"), "$email.crt"))

    // A device certificate only skips PIN confirmation. A fresh login can replace it.
    fun loginCertificate(email: String): String? = try {
        loadCert(email)
    } catch (e: Exception) {
        Log.w(TAG, "Saved certificate unavailable; PIN confirmation required.")
        null
    }

    fun saveCert(email: String, cert: String) = writeSecret(secretFile(dir(".data"), "$email.crt"), cert)

    fun clearAll() = synchronized(FILE_LOCK) {
        listOf(keyDir, pubDir, groupDir, dir(".data")).forEach { it.deleteRecursively() }
    }

    private companion object {
        val FILE_LOCK = Any()
        const val TAG = "E2eeStore"
    }
}
