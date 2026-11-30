package com.taka4602.line_wnt.data

import android.content.Context
import com.taka4602.line_wnt.storage.DeviceCipher
import org.json.JSONObject

/** Session secrets and app preferences. */
class SessionStore(context: Context) {

    private val prefs = context.getSharedPreferences("line_session", Context.MODE_PRIVATE)

    /** How often the poller does each of the things it does.  See [PollingSettings]. */
    val polling = PollingSettings(prefs)

    data class Tokens(val access: String?, val refresh: String?)

    fun readTokens(): Tokens = synchronized(TOKEN_LOCK) {
        val stored = prefs.getString(KEY_TOKENS, null)
        if (stored != null) {
            val data = JSONObject(DeviceCipher.decrypt(stored, KEY_TOKENS))
            Tokens(data.opt("access") as? String, data.opt("refresh") as? String)
        } else {
            val legacy = Tokens(prefs.getString(KEY_ACCESS, null), prefs.getString(KEY_REFRESH, null))
            if (legacy.access != null || legacy.refresh != null) writeTokens(legacy)
            legacy
        }
    }

    var email: String?
        get() = prefs.getString(KEY_EMAIL, null)
        set(v) = prefs.edit().putString(KEY_EMAIL, v).apply()

    /** Notifications stay on unless the user turns them off in Settings. */
    var notificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY, true)
        set(v) = prefs.edit().putBoolean(KEY_NOTIFY, v).apply()

    /**
     * Official accounts broadcast a lot; muting just them keeps the master
     * switch on for people.  Off by default so nobody loses a message silently.
     */
    var muteBuddyNotifications: Boolean
        get() = prefs.getBoolean(KEY_MUTE_BUDDY, false)
        set(v) = prefs.edit().putBoolean(KEY_MUTE_BUDDY, v).apply()

    /**
     * Whether a dead session may be rebuilt from the stored password without
     * asking.  Separate from whether a password exists, so turning this off
     * does not throw the password away — and turning it back on does not mean
     * typing it again.
     */
    var autoReloginEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_RELOGIN, true)
        set(v) = prefs.edit().putBoolean(KEY_AUTO_RELOGIN, v).apply()

    /**
     * The last message id seen in each chat, surviving process death.
     *
     * Without this a restarted process cannot tell a backlog from a first
     * sweep, and the sweep suppresses everything rather than risk notifying for
     * every conversation at once — so anything that arrived while the app was
     * dead was dropped silently.
     *
     * Stored as a string set to keep this dependency-free.  The separator is a
     * tab, which cannot appear in either a MID or a message id.
     */
    var lastSeenIds: Map<String, String>
        get() = prefs.getStringSet(KEY_LAST_SEEN, null).orEmpty()
            .mapNotNull { entry ->
                val at = entry.indexOf(SEP)
                if (at <= 0) null else entry.substring(0, at) to entry.substring(at + 1)
            }
            .toMap()
        set(v) = prefs.edit()
            .putStringSet(KEY_LAST_SEEN, v.map { "${it.key}$SEP${it.value}" }.toSet())
            .apply()

    fun saveTokens(access: String, refresh: String?) = synchronized(TOKEN_LOCK) {
        writeTokens(Tokens(access, refresh))
    }

    private fun writeTokens(tokens: Tokens) {
        val json = JSONObject().put("access", tokens.access).put("refresh", tokens.refresh)
        val encrypted = DeviceCipher.encrypt(json.toString(), KEY_TOKENS)
        check(prefs.edit().putString(KEY_TOKENS, encrypted)
            .remove(KEY_ACCESS).remove(KEY_REFRESH).commit()) { "Could not save session tokens" }
    }

    fun clear() = synchronized(TOKEN_LOCK) { prefs.edit().clear().apply() }

    private companion object {
        val TOKEN_LOCK = Any()
        const val KEY_TOKENS = "sealed_tokens_v1"
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EMAIL = "email"
        const val KEY_NOTIFY = "notifications"
        const val KEY_MUTE_BUDDY = "mute_buddy_notifications"
        const val KEY_AUTO_RELOGIN = "auto_relogin"
        const val KEY_LAST_SEEN = "last_seen_ids"
        const val SEP = '\t'
    }
}
