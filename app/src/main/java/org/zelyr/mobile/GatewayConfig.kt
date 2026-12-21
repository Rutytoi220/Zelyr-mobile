package org.zelyr.mobile

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class HealthResult(
    val ok: Boolean,
    val statusCode: Int,
    val service: String?,
    val message: String,
)

data class PairRequestResult(
    val ok: Boolean,
    val pairId: String?,
    val code: String?,
    val expiresInSeconds: Int,
    val message: String,
)

data class PairStatusResult(
    val status: String,
    val token: String?,
)

object GatewayConfig {
    private val OK_TRUE_REGEX = Regex(""""ok"\s*:\s*true""", RegexOption.IGNORE_CASE)
    private val SERVICE_REGEX = Regex(""""service"\s*:\s*"([^"]+)"""")
    private val PAIR_ID_REGEX = Regex(""""pair_id"\s*:\s*"([^"]+)"""")
    private val CODE_REGEX = Regex(""""code"\s*:\s*"([0-9]{2})"""")
    private val EXPIRES_REGEX = Regex(""""expires_in"\s*:\s*([0-9]+)""")
    private val STATUS_REGEX = Regex(""""status"\s*:\s*"([^"]+)"""")
    private val TOKEN_REGEX = Regex(""""token"\s*:\s*"([^"]*)"""")

    /**
     * Normalize and validate a user-entered Zelyr Gateway URL.
     *
     * Rules:
     * - Trims whitespace and removes trailing slashes.
     * - Accepts only `http` or `https` schemes with a non-empty host.
     * - Strips query/fragment/user-info so the stored base URL stays clean.
     * - Allows `http://` only for loopback, RFC1918 LAN, Tailscale CGNAT (100.64.0.0/10),
     *   or `.local` mDNS hostnames; public hosts require `https://`.
     */
    fun normalizeGatewayUrl(raw: String): Result<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Gateway URL is required."))
        }

        val uri = try {
            URI(trimmed)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Invalid URL syntax."))
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https" && scheme != "http") {
            return Result.failure(
                IllegalArgumentException("URL must start with https:// or http://"),
            )
        }

        val host = uri.host?.lowercase(Locale.ROOT)
        if (host.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("URL must include a valid host."))
        }

        if (scheme == "http" && !isPrivateOrLocalHost(host)) {
            return Result.failure(
                IllegalArgumentException("Use https:// for public hosts (http:// is allowed only for LAN, Tailscale, or localhost)."),
            )
        }

        val port = uri.port
        val defaultPort = (scheme == "http" && port == 80) || (scheme == "https" && port == 443)
        val hostPart = if (host.contains(":") && !host.startsWith("[")) "[$host]" else host
        val portPart = if (port > 0 && !defaultPort) ":$port" else ""

        val rawPath = uri.rawPath.orEmpty().trimEnd('/')
        val pathPart = if (rawPath == "/") "" else rawPath

        return Result.success("$scheme://$hostPart$portPart$pathPart")
    }

    /** Return true for loopback, private LAN (RFC1918), Tailscale (100.64.0.0/10), or `.local` hosts. */
    fun isPrivateOrLocalHost(rawHost: String): Boolean {
        val host = rawHost.trim().lowercase(Locale.ROOT).removePrefix("[").removeSuffix("]")
        if (host == "localhost" || host == "::1" || host.endsWith(".local")) {
            return true
        }
        val parts = host.split(".")
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val a = octets[0]
        val b = octets[1]
        return when {
            a == 127 -> true // Loopback 127.0.0.0/8
            a == 10 -> true // RFC1918 10.0.0.0/8
            a == 192 && b == 168 -> true // RFC1918 192.168.0.0/16
            a == 172 && b in 16..31 -> true // RFC1918 172.16.0.0/12
            a == 100 && b in 64..127 -> true // Tailscale / CGNAT 100.64.0.0/10
            else -> false
        }
    }

    fun buildHealthUrl(normalizedBaseUrl: String): String =
        normalizedBaseUrl.trimEnd('/') + "/v1/health"

    fun buildPairRequestUrl(normalizedBaseUrl: String): String =
        normalizedBaseUrl.trimEnd('/') + "/v1/pair/request"

    fun buildPairStatusUrl(normalizedBaseUrl: String, pairId: String): String {
        val encoded = URLEncoder.encode(pairId.trim(), StandardCharsets.UTF_8.name())
        return normalizedBaseUrl.trimEnd('/') + "/v1/pair/status?id=$encoded"
    }

    /** Parse `POST /v1/pair/request` response (`{"pair_id", "code", "expires_in"}`). */
    fun parsePairRequestResponse(statusCode: Int, body: String): PairRequestResult {
        if (statusCode !in 200..299) {
            return PairRequestResult(
                ok = false,
                pairId = null,
                code = null,
                expiresInSeconds = 0,
                message = "Pairing request failed (HTTP $statusCode)",
            )
        }
        val pairId = PAIR_ID_REGEX.find(body)?.groupValues?.getOrNull(1)
        val code = CODE_REGEX.find(body)?.groupValues?.getOrNull(1)
        val expires = EXPIRES_REGEX.find(body)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 90
        return if (!pairId.isNullOrBlank() && !code.isNullOrBlank()) {
            PairRequestResult(
                ok = true,
                pairId = pairId,
                code = code,
                expiresInSeconds = expires,
                message = "Tap $code in the notification on your PC.",
            )
        } else {
            PairRequestResult(
                ok = false,
                pairId = null,
                code = null,
                expiresInSeconds = 0,
                message = "Unexpected pairing response from gateway.",
            )
        }
    }

    /** Parse `GET /v1/pair/status?id=...` response (`pending` | `approved` | `denied` | `expired`). */
    fun parsePairStatusResponse(statusCode: Int, body: String): PairStatusResult {
        if (statusCode !in 200..299) {
            return PairStatusResult(status = "error", token = null)
        }
        val status = STATUS_REGEX.find(body)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT) ?: "error"
        val token = if (status == "approved") {
            TOKEN_REGEX.find(body)?.groupValues?.getOrNull(1)
        } else {
            null
        }
        return PairStatusResult(status = status, token = token)
    }

    /**
     * Build the WebView launch URL using a `#token=` hash fragment so bearer tokens
     * are consumed client-side by `gateway_pwa/app.js` and never sent in HTTP query logs.
     */
    fun buildLaunchUrl(normalizedBaseUrl: String, token: String?): String {
        val base = normalizedBaseUrl.trimEnd('/') + "/"
        val cleanToken = token?.trim().orEmpty()
        if (cleanToken.isEmpty()) return base
        val encoded = URLEncoder.encode(cleanToken, StandardCharsets.UTF_8.name())
        return "$base#token=$encoded"
    }

    /** Return true only if [candidateUrl] shares the exact scheme, host, and effective port as [configuredBaseUrl]. */
    fun isSameGatewayOrigin(configuredBaseUrl: String, candidateUrl: String): Boolean {
        val base = parseOrigin(configuredBaseUrl) ?: return false
        val candidate = parseOrigin(candidateUrl) ?: return false
        return base == candidate
    }

    private data class Origin(val scheme: String, val host: String, val port: Int)

    private fun parseOrigin(url: String): Origin? {
        return try {
            val uri = URI(url.trim())
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.lowercase(Locale.ROOT) ?: return null
            val port = if (uri.port > 0) {
                uri.port
            } else {
                if (scheme == "https") 443 else 80
            }
            Origin(scheme, host, port)
        } catch (_: Exception) {
            null
        }
    }

    /** Parse the response of `GET <gateway>/v1/health`. */
    fun parseHealthResponse(statusCode: Int, body: String): HealthResult {
        if (statusCode !in 200..299) {
            return HealthResult(
                ok = false,
                statusCode = statusCode,
                service = null,
                message = "HTTP $statusCode from gateway",
            )
        }
        val service = SERVICE_REGEX.find(body)?.groupValues?.getOrNull(1)
        val okFlag = OK_TRUE_REGEX.containsMatchIn(body)
        return if (okFlag) {
            val label = if (!service.isNullOrBlank()) service else "zelyr-gateway"
            HealthResult(
                ok = true,
                statusCode = statusCode,
                service = label,
                message = "Connected ($label, HTTP $statusCode)",
            )
        } else {
            HealthResult(
                ok = false,
                statusCode = statusCode,
                service = service,
                message = "Unexpected health response (HTTP $statusCode)",
            )
        }
    }
}
