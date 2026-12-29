package com.aras.client.handler

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedtestManagerTest {
    @Test fun exitProbeTagsOnlyThePrimaryOutbound() {
        val raw = """
            {"outbounds":[
              {"tag":"proxy","dialerProxy":"entry"},
              {"tag":"entry","protocol":"freedom"}
            ]}
        """.trimIndent()
        val result = JsonParser.parseString(SpeedtestManager.configForExitProbe(raw)!!).asJsonObject
        val outbounds = result.getAsJsonArray("outbounds")
        assertEquals("exit-node", outbounds[0].asJsonObject.get("tag").asString)
        // OpenExit's native exitOutbounds helper owns chain relinking.
        assertEquals("entry", outbounds[0].asJsonObject.get("dialerProxy").asString)
        assertEquals("entry", outbounds[1].asJsonObject.get("tag").asString)
    }

    @Test fun existingExitNodeIsNotReplaced() {
        val raw = """{"outbounds":[{"tag":"proxy"},{"tag":"exit-node"}]}"""
        val result = JsonParser.parseString(SpeedtestManager.configForExitProbe(raw)!!).asJsonObject
        assertEquals(
            "proxy",
            result.getAsJsonArray("outbounds")[0].asJsonObject.get("tag").asString,
        )
    }

    @Test fun endpointParserAcceptsSupportedEchoSchemas() {
        val info = SpeedtestManager.parseRemoteEndpointInfo(
            """{"query":"203.0.113.10","location":{"country_code":"US"}}"""
        )!!
        assertEquals("203.0.113.10", info.ipAddress)
        assertEquals("US", info.country)

        val countryOnly = SpeedtestManager.parseRemoteEndpointInfo(
            """{"country":"CA","ip":"not-an-ip"}"""
        )!!
        assertEquals("CA", countryOnly.country)
        assertNull(countryOnly.ipAddress)
    }

    @Test fun endpointParserDoesNotInventAnAddress() {
        assertNull(SpeedtestManager.parseRemoteEndpointInfo("""{"country":""}"""))
        assertTrue(SpeedtestManager.configForExitProbe("""{"outbounds":[]}""") == null)
    }
}
