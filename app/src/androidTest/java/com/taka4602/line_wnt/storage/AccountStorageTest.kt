package com.taka4602.line_wnt.storage

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.taka4602.line_wnt.data.SessionStore
import com.taka4602.line_wnt.line.E2eeKey
import com.taka4602.line_wnt.line.E2eeStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AccountStorageTest {
    @get:Rule val temp = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)

    @Test fun migratesBothTokensAndClearsAbsentRefreshOnRotation() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "session-test-" + UUID.randomUUID()
        val context = object : ContextWrapper(target) {
            override fun getSharedPreferences(ignored: String, mode: Int): SharedPreferences =
                target.getSharedPreferences(name, mode)
        }
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            prefs.edit().putString("access_token", "legacy-access").putString("refresh_token", "legacy-refresh")
                .putBoolean("notifications", false).commit()
            val store = SessionStore(context)
            assertEquals(SessionStore.Tokens("legacy-access", "legacy-refresh"), store.readTokens())
            assertFalse(prefs.contains("access_token"))
            assertFalse(prefs.contains("refresh_token"))
            assertFalse(prefs.all.toString().contains("legacy-"))
            assertFalse(store.notificationsEnabled)
            assertEquals(store.readTokens(), SessionStore(context).readTokens())
            store.saveTokens("rotated-access", null)
            assertEquals(SessionStore.Tokens("rotated-access", null), SessionStore(context).readTokens())
            store.clear()
            assertEquals(SessionStore.Tokens(null, null), store.readTokens())
        } finally {
            target.deleteSharedPreferences(name)
        }
    }

    @Test fun migratesBothIdentityAliasesGroupsAndCertificatesAndResumesAfterAnInterruption() {
        val dir = temp.newFolder()
        fun legacy(name: String, value: String) = File(dir, name).apply {
            parentFile!!.mkdirs()
            writeText(value)
        }
        val key = E2eeKey(17, byteArrayOf(4, 5), byteArrayOf(7, 8), 2)
        val first = legacy(".e2eeKeys/key_17.json", key.toJson())
        val second = legacy(".e2eeKeys/user.json", key.toJson())
        val group = legacy(".e2eeGroupKeys/group.json", JSONObject().put("keyId", 18).put("privKey", "AQI=").toString())
        val cert = legacy(".data/qr.crt", "old-device-cert")
        val store = E2eeStore(dir)
        store.migrateLegacySecrets()
        assertTrue(listOf(first, second, group, cert).none { it.exists() })
        assertFalse(File(cert.path + ".sealed").readText().contains("old-device-cert"))

        // The encrypted replacement is durable, but cleanup of the old copy was interrupted.
        cert.writeText("old-device-cert")
        val restarted = E2eeStore(dir)
        restarted.migrateLegacySecrets()
        assertFalse(cert.exists())
        assertEquals(key, restarted.loadSelfKeyById(17))
        assertEquals(key, restarted.loadSelfKeyByMid("user"))
        assertArrayEquals(byteArrayOf(1, 2), restarted.loadGroupKey("group")!!.second)
        assertEquals("old-device-cert", restarted.loadCert("qr"))
        restarted.saveCert("qr", "renewed-cert")
        assertEquals("renewed-cert", E2eeStore(dir).loadCert("qr"))
        assertFalse(cert.exists())
        restarted.clearAll()
        assertNull(restarted.loadSelfKeyByMid("user"))
        assertNull(restarted.loadCert("qr"))
    }

    @Test fun failedAuthenticationPreservesOldCopyAndCanBeRetried() {
        val dir = temp.newFolder()
        val store = E2eeStore(dir)
        store.saveCert("qr", "cert-a")
        store.saveCert("other", "cert-b")
        val old = File(dir, ".data/qr.crt").apply { writeText("cert-a") }
        val replacement = File(old.path + ".sealed")
        val original = replacement.readText()
        // A genuine envelope for a different record must fail authentication here.
        File(dir, ".data/other.crt.sealed").copyTo(replacement, overwrite = true)
        assertTrue(runCatching { store.loadCert("qr") }.isFailure)
        assertNull(store.loginCertificate("qr"))
        assertTrue(old.exists())
        replacement.writeText(original)
        store.migrateLegacySecrets()
        assertEquals("cert-a", store.loadCert("qr"))
        assertFalse(old.exists())
    }
}
