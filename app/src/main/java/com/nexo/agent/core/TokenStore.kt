package com.nexo.agent.core

import android.content.Context

class TokenStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("nexo_agent", Context.MODE_PRIVATE)

    var deviceId: String?
        get() = prefs.getString("device_id", null)
        set(v) = prefs.edit().putString("device_id", v).apply()

    var deviceToken: String?
        get() = prefs.getString("device_token", null)
        set(v) = prefs.edit().putString("device_token", v).apply()

    var fcmToken: String?
        get() = prefs.getString("fcm_token", null)
        set(v) = prefs.edit().putString("fcm_token", v).apply()

    var fcmTokenSynced: String?
        get() = prefs.getString("fcm_token_synced", null)
        set(v) = prefs.edit().putString("fcm_token_synced", v).apply()

    var vpnEnabled: Boolean
        get() = prefs.getBoolean("vpn_enabled_by_user", false)
        set(v) = prefs.edit().putBoolean("vpn_enabled_by_user", v).apply()

    var lastPoll: Long
        get() = prefs.getLong("last_poll", 0L)
        set(v) = prefs.edit().putLong("last_poll", v).apply()

    val enrolled: Boolean get() = !deviceToken.isNullOrEmpty()

    fun clear() = prefs.edit().clear().apply()
}
