package com.taka4602.line_wnt.data

import android.content.Context
import android.util.Log
import com.taka4602.line_wnt.storage.DeviceCipher

/**
 * Email and password kept for unattended re-login.
 *
 * LINE's v3 access token expires after a few days
 * (`[code=8] V3_TOKEN_CLIENT_LOGGED_OUT`) and the refresh token eventually goes
 * with it, so staying signed in means being able to log in again on our own.
 * That needs the password, which is worth handling properly: it is encrypted
 * with an AES key generated inside the Android keystore, so what lands in
 * SharedPreferences is useless without a key that cannot be extracted from the
 * device — not even with root.
 *
 * The email is stored in the clear, since it is far less sensitive and is
 * useful for pre-filling the login form.
 */
class CredentialStore(context: Context) {

    private val prefs = context.getSharedPreferences("line_credentials", Context.MODE_PRIVATE)

    val email: String? get() = prefs.getString(KEY_EMAIL, null)

    val hasCredentials: Boolean get() = email != null && prefs.contains(KEY_PASSWORD)

    fun save(email: String, password: String) {
        try {
            prefs.edit()
                .putString(KEY_EMAIL, email)
                .putString(KEY_PASSWORD, DeviceCipher.encrypt(password))
                .apply()
        } catch (e: Exception) {
            // Losing the ability to re-login unattended is not worth failing a
            // successful login over.
            Log.w(TAG, "could not store credentials: $e")
            clear()
        }
    }

    fun password(): String? {
        val stored = prefs.getString(KEY_PASSWORD, null) ?: return null
        return try {
            DeviceCipher.decrypt(stored)
        } catch (e: Exception) {
            // The keystore key is gone — reinstall, restore to a new device, or
            // a lock-screen change on some vendors.  The ciphertext is dead
            // weight now.
            Log.w(TAG, "stored password no longer decryptable: $e")
            clear()
            null
        }
    }

    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val TAG = "CredentialStore"
        const val KEY_EMAIL = "email"
        const val KEY_PASSWORD = "password"
    }
}
