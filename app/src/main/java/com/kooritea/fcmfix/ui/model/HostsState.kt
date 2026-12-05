package com.kooritea.fcmfix.ui.model

import com.kooritea.fcmfix.util.SelfCheck

/** State of the optional FCM hosts feature; the verdict comes from HostsDecision. */
data class HostsState(
    val enabled: Boolean = false,
    val busy: Boolean = false,
    val url: String = "",
    val verdict: SelfCheck.Verdict? = null,
)
