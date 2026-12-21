package org.zelyr.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GatewayConfigTest {

    @Test
    fun normalizeGatewayUrl_trimsAndStripsTrailingSlashes() {
        assertEquals(
            "https://my-host.ts.net",
            GatewayConfig.normalizeGatewayUrl("  https://my-host.ts.net///  ").getOrThrow(),
        )
        assertEquals(
            "http://100.100.33.1:41146",
            GatewayConfig.normalizeGatewayUrl("http://100.100.33.1:41146/").getOrThrow(),
        )
        assertEquals(
            "http://192.168.1.42:41146",
            GatewayConfig.normalizeGatewayUrl("http://192.168.1.42:41146/").getOrThrow(),
        )
    }

    @Test
    fun normalizeGatewayUrl_rejectsBlankAndInvalidSchemes() {
        assertTrue(GatewayConfig.normalizeGatewayUrl("").isFailure)
        assertTrue(GatewayConfig.normalizeGatewayUrl("   ").isFailure)
        assertTrue(GatewayConfig.normalizeGatewayUrl("ftp://192.168.1.1").isFailure)
        assertTrue(GatewayConfig.normalizeGatewayUrl("javascript:alert(1)").isFailure)
    }

    @Test
    fun normalizeGatewayUrl_blocksCleartextHttpOnPublicHosts() {
        assertTrue(GatewayConfig.normalizeGatewayUrl("http://example.com").isFailure)
        assertTrue(GatewayConfig.normalizeGatewayUrl("https://example.com").isSuccess)
        assertTrue(GatewayConfig.normalizeGatewayUrl("http://127.0.0.1:41146").isSuccess)
        assertTrue(GatewayConfig.normalizeGatewayUrl("http://localhost:41146").isSuccess)
    }

    @Test
    fun isSameGatewayOrigin_matchesExactSchemeHostAndPort() {
        val base = "https://my-host.ts.net"
        assertTrue(GatewayConfig.isSameGatewayOrigin(base, "https://my-host.ts.net/v1/files/abc"))
        assertTrue(GatewayConfig.isSameGatewayOrigin(base, "https://my-host.ts.net:443/chat"))
        assertFalse(GatewayConfig.isSameGatewayOrigin(base, "https://evil.example.com/v1/files/abc"))
        assertFalse(GatewayConfig.isSameGatewayOrigin(base, "http://my-host.ts.net/"))
        assertFalse(GatewayConfig.isSameGatewayOrigin(base, "https://my-host.ts.net:8443/"))
    }

    @Test
    fun buildLaunchUrl_usesHashFragmentNotQueryString() {
        val url = GatewayConfig.buildLaunchUrl("https://my-host.ts.net", "tok_123")
        assertEquals("https://my-host.ts.net/#token=tok_123", url)
        assertFalse(url.contains("?token="))
        assertEquals("https://my-host.ts.net/", GatewayConfig.buildLaunchUrl("https://my-host.ts.net", null))
    }

    @Test
    fun parseHealthResponse_handlesOkAndErrorResponses() {
        val ok = GatewayConfig.parseHealthResponse(200, """{"ok": true, "service": "zelyr-gateway"}""")
        assertTrue(ok.ok)
        assertEquals("zelyr-gateway", ok.service)
        assertTrue(ok.message.contains("Connected"))

        val err = GatewayConfig.parseHealthResponse(401, """{"error": "unauthorized"}""")
        assertFalse(err.ok)
        assertEquals(401, err.statusCode)
    }
}
