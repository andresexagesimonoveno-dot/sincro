package com.nexo.agent.agent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.nexo.agent.core.TokenStore
import com.nexo.agent.net.VpnGateway

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val store = TokenStore(context.applicationContext)
        if (!store.vpnEnabled) return
        // The VPN permission is granted by the user through Android's VPN dialog/settings.
        // Never try to recreate a grant after revocation or a fresh installation.
        if (VpnService.prepare(context) != null) {
            store.vpnEnabled = false
            Log.i("BootReceiver", "VPN authorization is not available; waiting for user action")
            return
        }
        runCatching {
            val serviceIntent = Intent(context, VpnGateway::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        }.onFailure {
            Log.w("BootReceiver", "VPN could not be restored after boot", it)
        }
    }
}
