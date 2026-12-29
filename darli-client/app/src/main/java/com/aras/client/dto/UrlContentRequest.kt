package com.aras.client.dto

import java.net.Proxy

data class UrlContentRequest(
    val url: String?,
    val timeout: Int = 15000,
    val httpPort: Int = 0,
    val proxyUsername: String? = null,
    val proxyPassword: String? = null,
    val userAgent: String? = null,
    val requestHeaders: String? = null,
    /** HTTP and SOCKS inbounds are not interchangeable in Xray. */
    val proxyType: Proxy.Type = Proxy.Type.HTTP
)