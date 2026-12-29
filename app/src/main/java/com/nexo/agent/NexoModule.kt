package com.nexo.agent

import android.content.Context
import android.content.Intent
import com.nexo.agent.agent.AccService
import com.nexo.agent.agent.CaptureService
import com.sincro.launcher.module.LauncherModule

object NexoModule : LauncherModule {
    override val id = "nexo"
    override val title = "Sincronía"
    override val description = "Canal de comandos, captura y control"
    override val order = 10

    override fun status(context: Context): String? {
        val vpn = if (NexoAgent.vpnActive()) "VPN" else "sin VPN"
        val acc = if (AccService.instance != null) "accesibilidad" else "sin accesibilidad"
        val cap = if (CaptureService.instance?.isArmed() == true) "captura" else "sin captura"
        return "$vpn · $acc · $cap"
    }

    override fun openIntent(context: Context): Intent =
        Intent(context, AgentSettingsActivity::class.java)
}
