package com.nexo.agent

import android.content.Context
import com.nexo.agent.agent.Poller
import com.nexo.agent.core.CommandLedger
import com.nexo.agent.core.Enroll
import com.nexo.agent.core.FcmRegistration
import com.nexo.agent.core.NetBuffer
import com.nexo.agent.core.Reporter
import com.nexo.agent.core.TokenStore
import com.nexo.agent.net.VpnGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object NexoAgent {
    lateinit var store: TokenStore
    lateinit var reporter: Reporter

    fun init(context: Context) {
        val appContext = context.applicationContext
        store = TokenStore(appContext)
        reporter = Reporter(store)
        NetBuffer.initialize(appContext)
        CommandLedger.initialize(appContext)
        Poller.start(reporter)
        if (store.enrolled) FcmRegistration.enableAndRefresh(appContext, store)
    }

    fun isReady(): Boolean = ::store.isInitialized && store.enrolled
    fun vpnActive(): Boolean = VpnGateway.active

    fun enroll(context: Context, onDone: (Boolean) -> Unit) {
        CoroutineScope(Dispatchers.IO).launch {
            val ok = Enroll.ensure(context.applicationContext, store)
            if (ok) {
                FcmRegistration.enableAndRefresh(context.applicationContext, store)
                Poller.kickNow()
            }
            onDone(ok)
        }
    }
}
