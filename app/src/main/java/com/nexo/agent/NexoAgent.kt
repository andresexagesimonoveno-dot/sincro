package com.nexo.agent

import android.content.Context
import com.nexo.agent.agent.Poller
import com.nexo.agent.core.Enroll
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
        store = TokenStore(context.applicationContext)
        reporter = Reporter(store)
        Poller.start(reporter)
    }

    fun isReady(): Boolean = ::store.isInitialized && store.enrolled

    fun vpnActive(): Boolean = VpnGateway.active

    fun enroll(context: Context, onDone: (Boolean) -> Unit) {
        CoroutineScope(Dispatchers.IO).launch {
            val ok = Enroll.ensure(context.applicationContext, store)
            if (ok) Poller.kickNow()
            onDone(ok)
        }
    }
}

