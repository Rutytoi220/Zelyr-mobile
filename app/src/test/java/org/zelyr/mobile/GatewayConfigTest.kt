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

    @Test
    fun parsePairRequestResponse_extractsIdCodeAndExpiry() {
        val ok = GatewayConfig.parsePairRequestResponse(
            200,
            """{"pair_id": "abc123_XYZ", "code": "42", "expires_in": 90}""",
        )
        assertTrue(ok.ok)
        assertEquals("abc123_XYZ", ok.pairId)
        assertEquals("42", ok.code)
        assertEquals(90, ok.expiresInSeconds)

        val fail = GatewayConfig.parsePairRequestResponse(429, """{"ok": false}""")
        assertFalse(fail.ok)
    }

    @Test
    fun parsePairStatusResponse_handlesAllLifecycleStates() {
        val pending = GatewayConfig.parsePairStatusResponse(200, """{"status": "pending"}""")
        assertEquals("pending", pending.status)
        assertEquals(null, pending.token)

        val approved = GatewayConfig.parsePairStatusResponse(
            200,
            """{"status": "approved", "token": "tok_secret_1"}""",
        )
        assertEquals("approved", approved.status)
        assertEquals("tok_secret_1", approved.token)

        val denied = GatewayConfig.parsePairStatusResponse(200, """{"status": "denied"}""")
        assertEquals("denied", denied.status)
        assertEquals(null, denied.token)

        val expired = GatewayConfig.parsePairStatusResponse(200, """{"status": "expired"}""")
        assertEquals("expired", expired.status)
        assertEquals(null, expired.token)
    }
}
