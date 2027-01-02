package com.nexo.agent.core

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.nexo.agent.NexoAgent
import com.nexo.agent.agent.Poller

/** FCM only wakes the authenticated poller; it never executes a command payload directly. */
class SincroFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (token.isBlank()) return
        if (!NexoAgent::store.isInitialized) return
        NexoAgent.store.fcmToken = token
        NexoAgent.store.fcmTokenSynced = null
        Poller.kickNow()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        Poller.kickNow()
    }
}
