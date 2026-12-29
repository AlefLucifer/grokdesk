package com.aras.client.core

// Single access point to the bundled native core bindings.
typealias CoreController = libv2ray.CoreController
typealias CoreCallbackHandler = libv2ray.CoreCallbackHandler
typealias ProcessFinder = libv2ray.ProcessFinder
object ArasCore {
    fun initCoreEnv(assetPath: String, deviceId: String) =
        libv2ray.Libv2ray.initCoreEnv(assetPath, deviceId)
    fun reconcileBrowserDialer(dialerAddr: String?) =
        libv2ray.Libv2ray.reconcileBrowserDialer(dialerAddr)
    fun checkVersionX() = libv2ray.Libv2ray.checkVersionX()
    fun measureOutboundDelay(config: String?, testUrl: String?) =
        libv2ray.Libv2ray.measureOutboundDelay(config, testUrl)
    fun measureOutboundDelayInBatch(config: String?, testUrl: String?, batch: String?) =
        libv2ray.Libv2ray.measureOutboundDelayInBatch(batch, config, testUrl)
    fun cancelOutboundDelays(batch: String?) =
        libv2ray.Libv2ray.cancelOutboundDelays(batch)
    fun measureOutboundDelayWithInfo(
        config: String?,
        testUrl: String?,
        ipApiUrl: String?
    ): libv2ray.OutboundDelayResult =
        libv2ray.Libv2ray.measureOutboundDelayWithInfo(config, testUrl, ipApiUrl)

    /** Open the native mixed inbound used for an isolated egress probe. */
    fun openExit(config: String?): Long = libv2ray.Libv2ray.openExit(config)

    /** Close only the isolated exit probe; the running session is untouched. */
    fun closeExit() = libv2ray.Libv2ray.closeExit()

    fun newCoreController(handler: CoreCallbackHandler?) =
        libv2ray.Libv2ray.newCoreController(handler)
    fun fetchQuicCertSha256(request: String) =
        libv2ray.Libv2ray.fetchQuicCertSha256(request)
    fun fetchTlsCertSha256(request: String) =
        libv2ray.Libv2ray.fetchTlsCertSha256(request)
}
