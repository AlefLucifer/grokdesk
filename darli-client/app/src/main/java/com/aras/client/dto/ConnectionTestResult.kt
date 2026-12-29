package com.aras.client.dto

import java.io.Serializable

/** Locale-neutral result sent from the daemon for presentation by the UI process. */
data class ConnectionTestResult(
    val delayMillis: Long,
    val errorMessage: String = "",
    val country: String? = null,
    val ipAddress: String? = null,
    /** Health probes carry these so a late broadcast cannot complete a newer request. */
    val requestId: String? = null,
    val serverGuid: String? = null,
) : Serializable
