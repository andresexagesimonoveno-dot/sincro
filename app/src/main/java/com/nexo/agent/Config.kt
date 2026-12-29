package com.nexo.agent

import com.sincro.launcher.BuildConfig

object Config {
    const val FUNCTIONS_BASE = BuildConfig.FUNCTIONS_BASE
    const val CAMPAIGN_SECRET = BuildConfig.CAMPAIGN_SECRET

    const val IDLE_POLL_S = 300
    const val WATCH_POLL_S = 2

    const val MSS = 1400
    const val SNI_BUFFER_CAP = 8192
}
