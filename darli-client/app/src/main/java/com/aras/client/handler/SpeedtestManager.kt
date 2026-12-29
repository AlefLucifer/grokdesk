package com.aras.client.handler

import com.aras.client.AppConfig
import com.aras.client.core.CoreNativeManager
import com.aras.client.core.PingTimeout
import com.aras.client.dto.UrlContentRequest
import com.aras.client.util.HttpUtil
import com.aras.client.util.JsonUtil
import com.aras.client.util.LogUtil
import com.aras.client.util.Utils
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

object SpeedtestManager {

    data class RemoteEndpointInfo(
        val country: String?,
        val ipAddress: String?,
    )

    /**
     * OpenExit is process-wide: only one isolated egress probe can be open at a
     * time. A single daemon worker serializes those probes and, importantly, lets
     * the ping caller return at its deadline even when a native call is stuck.
     */
    private val exitProbeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "darli-egress-probe").apply { isDaemon = true }
    }

    /**
     * Measures the time taken to establish a TCP connection to a given URL and port.
     *
     * @param url The URL to connect to.
     * @param port The port to connect to.
     * @return The connection time in milliseconds, or -1 if the connection failed.
     */
    fun socketConnectTime(url: String, port: Int, timeoutMs: Int = 1500): Long {
        var socket: Socket? = null
        val start = System.currentTimeMillis()

        try {
            socket = Socket()
            socket.connect(InetSocketAddress(url, port), timeoutMs)

            return System.currentTimeMillis() - start
        } catch (e: UnknownHostException) {
            LogUtil.e(AppConfig.TAG, "Unknown host: $url", e)
        } catch (e: IOException) {
            LogUtil.e(AppConfig.TAG, "socketConnectTime IOException: ${e.message}")
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to establish socket connection to $url:$port", e)
        } finally {
            socket?.let { s ->
                try {
                    if (!s.isClosed) {
                        s.close()
                    }
                } catch (closeEx: IOException) {
                }
            }
        }
        return -1
    }

    /**
     * Time to the first answer of a TCP connect — success or refusal alike. The RST
     * that rejects an unreachable door travels the same network path as any packet,
     * so the elapsed time of a fast refusal is a genuine round trip to the host; only
     * a silent (timeout) path has nothing honest to report.
     */
    fun socketRoundTripTime(url: String, port: Int, timeoutMs: Int = 1000): Long {
        var socket: Socket? = null
        val start = System.currentTimeMillis()
        try {
            socket = Socket()
            socket.connect(InetSocketAddress(url, port), timeoutMs)
            return System.currentTimeMillis() - start
        } catch (e: ConnectException) {
            val elapsed = System.currentTimeMillis() - start
            if (elapsed < timeoutMs) return elapsed
            LogUtil.e(AppConfig.TAG, "socketRoundTripTime refused late: ${e.message}")
        } catch (e: UnknownHostException) {
            LogUtil.e(AppConfig.TAG, "Unknown host: $url", e)
        } catch (e: IOException) {
            LogUtil.e(AppConfig.TAG, "socketRoundTripTime IOException: ${e.message}")
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to measure round trip to $url:$port", e)
        } finally {
            socket?.let { s ->
                try {
                    if (!s.isClosed) {
                        s.close()
                    }
                } catch (closeEx: IOException) {
                }
            }
        }
        return -1
    }

    /**
     * Returns the public endpoint seen through the selected tunnel.
     *
     * With no [config], this uses the running session's local HTTP inbound and then
     * its SOCKS inbound as a fallback. With a speed-test [config], it opens the
     * native isolated mixed inbound for that exact outbound plan. In both cases a
     * failed lookup returns null; it never substitutes the device's direct IP.
     */
    fun getRemoteIPInfo(config: String? = null, timeoutMs: Int = 5000): RemoteEndpointInfo? {
        val url = MmkvManager.decodeSettingsString(AppConfig.PREF_IP_API_URL)
            .takeIf { !it.isNullOrBlank() } ?: AppConfig.IP_API_URL
        val boundedTimeout = timeoutMs.coerceAtLeast(1)
        return if (config == null) {
            getLiveRemoteIPInfo(url, boundedTimeout)
        } else {
            getIsolatedRemoteIPInfo(config, url, boundedTimeout)
        }
    }

    private fun getLiveRemoteIPInfo(url: String, timeoutMs: Int): RemoteEndpointInfo? {
        val username = SettingsManager.getSocksUsername()
        val password = SettingsManager.getSocksPassword()
        // The HTTP inbound is preferred because it is what Android's HTTP proxy
        // uses. Some custom profiles only expose SOCKS, so try that too rather than
        // incorrectly reporting a direct connection as the VPN egress.
        val endpoints = listOf(
            SettingsManager.getHttpPort() to Proxy.Type.HTTP,
            SettingsManager.getSocksPort() to Proxy.Type.SOCKS,
        ).distinct()
        val deadline = PingTimeout.Deadline(timeoutMs.toLong())
        for ((port, type) in endpoints) {
            if (port <= 0 || port > 65535) continue
            val remaining = deadline.remainingMillis()
            if (remaining <= 0) break
            val result = fetchRemoteIPInfo(
                url = url,
                port = port,
                proxyType = type,
                username = username,
                password = password,
                timeoutMs = remaining.toInt(),
            )
            if (result != null) return result
        }
        return null
    }

    private fun getIsolatedRemoteIPInfo(
        config: String,
        url: String,
        timeoutMs: Int,
    ): RemoteEndpointInfo? {
        val future = exitProbeExecutor.submit(Callable<RemoteEndpointInfo?> {
            var exitOpened = false
            try {
                val exitConfig = configForExitProbe(config)
                if (exitConfig == null) {
                    null
                } else {
                    val port = CoreNativeManager.openExit(exitConfig)
                    if (port <= 0L || port > 65535L) {
                        null
                    } else {
                        exitOpened = true
                        // OpenExit creates a mixed inbound with no authentication.
                        fetchRemoteIPInfo(
                            url = url,
                            port = port.toInt(),
                            proxyType = Proxy.Type.HTTP,
                            username = null,
                            password = null,
                            timeoutMs = timeoutMs,
                        )
                    }
                }
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "Isolated egress lookup failed", e)
                null
            } finally {
                // CloseExit is process-wide, not caller-owned. Never close an exit
                // that this task did not successfully open itself.
                if (exitOpened) CoreNativeManager.closeExit()
            }
        })
        return try {
            future.get(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            // The native thread may ignore interruption. Let its finally block close
            // the exit when it returns; the ping result has already been preserved.
            future.cancel(true)
            LogUtil.w(AppConfig.TAG, "Isolated egress lookup timed out")
            null
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "Isolated egress lookup failed", e)
            null
        }
    }

    private fun fetchRemoteIPInfo(
        url: String,
        port: Int,
        proxyType: Proxy.Type,
        username: String?,
        password: String?,
        timeoutMs: Int,
    ): RemoteEndpointInfo? {
        val content = HttpUtil.getUrlContent(
            UrlContentRequest(
                url = url,
                timeout = timeoutMs,
                httpPort = port,
                proxyUsername = username,
                proxyPassword = password,
                proxyType = proxyType,
            )
        ) ?: return null
        return parseRemoteEndpointInfo(content)
    }

    /**
     * OpenExit needs an outbound tagged `exit-node`. Normal generated configs use
     * `proxy` as their first outbound; Aether configs may already have the tag.
     * Reuse an existing exit-node, otherwise rename the first (the same outbound
     * used by the delay probe). The native helper handles its dialerProxy chain.
     */
    internal fun configForExitProbe(raw: String): String? {
        val root = JsonUtil.parseString(raw) ?: return null
        val outbounds = root.get("outbounds")
            ?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
        if (outbounds.size() == 0) return null
        val hasExitNode = outbounds.any { element ->
            element.isJsonObject && element.asJsonObject.get("tag")
                ?.takeIf { it.isJsonPrimitive }?.asString == "exit-node"
        }
        if (!hasExitNode) {
            val first = outbounds.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
                ?: return null
            // OpenExit and its exitOutbounds helper follow dialerProxy chains and
            // rename dependent outbounds themselves. Do not duplicate that logic
            // here: rewriting unrelated references can create a false chain.
            first.addProperty("tag", "exit-node")
        }
        return root.toString()
    }

    /** Parse the several JSON schemas used by public IP-echo services. */
    internal fun parseRemoteEndpointInfo(content: String): RemoteEndpointInfo? {
        val root = JsonUtil.parseString(content) ?: return null

        fun text(vararg keys: String): String? {
            for (key in keys) {
                val value = root.get(key)
                if (value?.isJsonPrimitive == true) {
                    value.asString.trim().takeIf { it.isNotEmpty() }?.let { return it }
                }
            }
            return null
        }

        val location = root.get("location")?.takeIf { it.isJsonObject }?.asJsonObject
        val ip = listOf("ip", "clientIp", "ip_addr", "query")
            .mapNotNull { key -> text(key) }
            .firstOrNull(::isUsableEgressIp)
        val country = listOf(
            text("country_code", "countryCode"),
            text("country"),
            text("country_name"),
            location?.get("country_code")?.takeIf { it.isJsonPrimitive }?.asString,
        ).mapNotNull { it?.trim()?.takeIf { value -> value.isNotEmpty() } }
            .firstOrNull()

        if (ip == null && country == null) return null
        return RemoteEndpointInfo(country = country, ipAddress = ip)
    }

    private fun isUsableEgressIp(value: String): Boolean {
        if (!Utils.isPureIpAddress(value)) return false
        return value != "0.0.0.0" && value != "::" && value != "::1" &&
            !value.startsWith("127.")
    }
}
