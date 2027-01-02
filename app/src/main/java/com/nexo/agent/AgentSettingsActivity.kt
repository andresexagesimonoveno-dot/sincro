package com.nexo.agent

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.nexo.agent.agent.AccService
import com.nexo.agent.agent.CaptureService
import com.nexo.agent.net.VpnGateway
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AgentSettingsActivity : ComponentActivity() {

    private lateinit var statusView: TextView
    private lateinit var captureButton: Button

    private val vpnLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) startVpn()
    }

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val i = Intent(this, CaptureService::class.java)
                .putExtra("code", result.resultCode)
                .putExtra("data", result.data)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i)
            else startService(i)
        }
    }

    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }

        val title = TextView(this).apply {
            text = "Agente"
            textSize = 22f
        }
        statusView = TextView(this).apply { textSize = 14f }

        box.addView(title)
        box.addView(makeBtn("Activar VPN") { prepareVpn() })
        box.addView(makeBtn("Accesibilidad") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        captureButton = makeBtn("Permitir captura") {
            val mgr = getSystemService(MediaProjectionManager::class.java)
            captureLauncher.launch(mgr.createScreenCaptureIntent())
        }
        box.addView(captureButton)
        box.addView(makeBtn("Activar enlace") {
            NexoAgent.enroll(this) { ok ->
                runOnUiThread {
                    refresh()
                    if (!ok) statusView.text = "Falló el enlace"
                }
            }
        })
        box.addView(statusView)
        setContentView(box)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun prepareVpn() {
        val i = VpnService.prepare(this)
        if (i == null) startVpn() else vpnLauncher.launch(i)
    }

    private fun startVpn() {
        NexoAgent.store.vpnEnabled = true
        val serviceIntent = Intent(this, VpnGateway::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(this, serviceIntent)
            } else {
                startService(serviceIntent)
            }
        }.onFailure {
            NexoAgent.store.vpnEnabled = false
            statusView.text = "No se pudo iniciar la VPN: ${it.javaClass.simpleName}"
        }
    }

    private fun refresh() {
        val store = NexoAgent.store
        val enrolled = if (store.enrolled) "sí" else "no"
        val vpn = if (NexoAgent.vpnActive()) "sí" else "no"
        val acc = if (AccService.instance != null) "sí" else "no"
        val armed = CaptureService.instance?.isArmed() == true
        val cap = if (armed) "sí" else "no"
        val lastPoll = store.lastPoll.let {
            if (it <= 0L) "nunca"
            else SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it))
        }
        statusView.text = buildString {
            append("device_id: ").append(store.deviceId ?: "—").append('\n')
            append("enrolado: ").append(enrolled).append('\n')
            append("VPN: ").append(vpn).append('\n')
            append("accesibilidad: ").append(acc).append('\n')
            append("captura: ").append(cap).append('\n')
            append("último poll: ").append(lastPoll)
        }
        captureButton.text = if (armed) "Captura permitida" else "Rearmar captura"
    }

    private fun makeBtn(label: String, click: () -> Unit) =
        Button(this).apply {
            text = label
            gravity = Gravity.START
            setOnClickListener { click() }
        }
}
