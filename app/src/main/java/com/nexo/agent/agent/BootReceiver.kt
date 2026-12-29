package com.nexo.agent.agent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nexo.agent.net.VpnGateway

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val i = Intent(ctx, VpnGateway::class.java)
        runCatching { ctx.startForegroundService(i) }
    }
}