package com.nexo.agent.core

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.nexo.agent.agent.Poller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** FCM is optional; the authenticated HTTP poll remains the fallback. */
object FcmRegistration {
    private const val TAG = "FcmRegistration"
    private const val MAX_ATTEMPTS = 5
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshing = AtomicBoolean(false)

    fun enableAndRefresh(context: Context, store: TokenStore) {
        if (!store.enrolled || !refreshing.compareAndSet(false, true)) return
        if (FirebaseApp.getApps(context.applicationContext).isEmpty()) {
            Log.i(TAG, "Firebase is not configured; polling fallback remains enabled")
            refreshing.set(false)
            return
        }
        runCatching { FirebaseMessaging.getInstance().isAutoInitEnabled = true }
            .onFailure {
                Log.w(TAG, "FCM initialization failed", it)
                refreshing.set(false)
                scheduleRetry(context.applicationContext, store, 1)
                return
            }
        requestToken(context.applicationContext, store, 1, alreadyLocked = true)
    }

    private fun requestToken(context: Context, store: TokenStore, attempt: Int, alreadyLocked: Boolean = false) {
        if (!store.enrolled) {
            refreshing.set(false)
            return
        }
        if (!alreadyLocked && !refreshing.compareAndSet(false, true)) return
        runCatching {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (task.isSuccessful && !task.result.isNullOrBlank()) {
                    val latest = task.result
                    if (latest != store.fcmToken) {
                        store.fcmToken = latest
                        store.fcmTokenSynced = null
                    }
                    Poller.kickNow()
                    refreshing.set(false)
                } else {
                    Log.w(TAG, "Unable to refresh FCM registration (attempt $attempt)", task.exception)
                    refreshing.set(false)
                    if (attempt < MAX_ATTEMPTS) scheduleRetry(context, store, attempt + 1)
                    else Log.w(TAG, "FCM refresh retries exhausted; HTTP polling remains available")
                }
            }
        }.onFailure {
            Log.w(TAG, "Unable to request the FCM token (attempt $attempt)", it)
            refreshing.set(false)
            if (attempt < MAX_ATTEMPTS) scheduleRetry(context, store, attempt + 1)
        }
    }

    private fun scheduleRetry(context: Context, store: TokenStore, attempt: Int) {
        scope.launch {
            val delaySeconds = (2L shl (attempt - 1).coerceIn(0, 5)).coerceAtMost(60L)
            delay(delaySeconds * 1_000L)
            if (!store.enrolled) return@launch
            if (FirebaseApp.getApps(context).isNotEmpty()) requestToken(context, store, attempt)
        }
    }
}
