package org.zelyr.mobile

import android.content.Context

/**
 * Stores the configured Zelyr Gateway URL and optional bearer token in app-private storage.
 * Tokens are never logged and Android backup is disabled in the manifest.
 */
class GatewayStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var gatewayUrl: String?
        get() = prefs.getString(KEY_URL, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_URL, value?.trim()).apply()
        }

    var bearerToken: String?
        get() = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_TOKEN, value?.trim()).apply()
        }

    fun isConfigured(): Boolean = gatewayUrl != null

    fun save(url: String, token: String?) {
        prefs.edit()
            .putString(KEY_URL, url.trim())
            .putString(KEY_TOKEN, token?.trim()?.takeIf { it.isNotEmpty() })
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "zelyr_gateway_prefs"
        const val KEY_URL = "gateway_url"
        const val KEY_TOKEN = "bearer_token"
    }
}
