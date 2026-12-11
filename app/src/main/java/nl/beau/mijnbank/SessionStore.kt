package nl.beau.mijnbank

import android.content.Context

class SessionStore(context: Context) {

    private val prefs = context.getSharedPreferences("mijnbank", Context.MODE_PRIVATE)

    var sessionId: String?
        get() = prefs.getString("session_id", null)
        set(value) = prefs.edit().putString("session_id", value).apply()

    var accountUids: List<String>
        get() = prefs.getString("account_uids", "")!!
            .split(",")
            .filter { it.isNotBlank() }
        set(value) = prefs.edit().putString("account_uids", value.joinToString(",")).apply()

    var validUntil: String?
        get() = prefs.getString("valid_until", null)
        set(value) = prefs.edit().putString("valid_until", value).apply()

    var pendingState: String?
        get() = prefs.getString("pending_state", null)
        set(value) = prefs.edit().putString("pending_state", value).apply()

    fun clear() {
        prefs.edit().clear().apply()
    }
}
