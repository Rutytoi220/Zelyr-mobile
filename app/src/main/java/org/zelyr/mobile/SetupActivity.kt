package org.zelyr.mobile

import android.content.Intent
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class SetupActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var store: GatewayStore
    private lateinit var urlInput: EditText
    private lateinit var tokenInput: EditText
    private lateinit var statusText: TextView
    private lateinit var testButton: Button
    private lateinit var saveButton: Button
    private lateinit var cancelButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)

        store = GatewayStore(this)
        val wordmark = findViewById<TextView>(R.id.brandWordmark)
        val styledBrand = SpannableString("zelyr.")
        styledBrand.setSpan(
            ForegroundColorSpan(ContextCompat.getColor(this, R.color.zelyr_accent)),
            5,
            6,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        wordmark.text = styledBrand

        urlInput = findViewById(R.id.urlInput)
        tokenInput = findViewById(R.id.tokenInput)
        statusText = findViewById(R.id.statusText)
        testButton = findViewById(R.id.testButton)
        saveButton = findViewById(R.id.saveButton)
        cancelButton = findViewById(R.id.cancelButton)

        store.gatewayUrl?.let { urlInput.setText(it) }
        store.bearerToken?.let { tokenInput.setText(it) }

        val editingExisting = intent.getBooleanExtra(EXTRA_EDITING, false) && store.isConfigured()
        cancelButton.visibility = if (editingExisting) View.VISIBLE else View.GONE
        cancelButton.setOnClickListener { finish() }

        testButton.setOnClickListener { runHealthTest() }
        saveButton.setOnClickListener { saveAndConnect() }
    }

    private fun runHealthTest() {
        val parsed = GatewayConfig.normalizeGatewayUrl(urlInput.text.toString())
        val normalizedUrl = parsed.getOrElse { err ->
            showStatus(err.message ?: "Invalid URL", R.color.zelyr_danger)
            return
        }

        testButton.isEnabled = false
        showStatus("Checking ${GatewayConfig.buildHealthUrl(normalizedUrl)} …", R.color.zelyr_muted)

        executor.execute {
            val result = try {
                val conn = (URL(GatewayConfig.buildHealthUrl(normalizedUrl)).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 5000
                    instanceFollowRedirects = false
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()
                GatewayConfig.parseHealthResponse(code, body)
            } catch (e: Exception) {
                HealthResult(
                    ok = false,
                    statusCode = 0,
                    service = null,
                    message = e.message ?: "Connection failed",
                )
            }

            runOnUiThread {
                testButton.isEnabled = true
                val color = if (result.ok) R.color.zelyr_green else R.color.zelyr_danger
                showStatus(result.message, color)
            }
        }
    }

    private fun saveAndConnect() {
        val parsed = GatewayConfig.normalizeGatewayUrl(urlInput.text.toString())
        val normalizedUrl = parsed.getOrElse { err ->
            showStatus(err.message ?: "Invalid URL", R.color.zelyr_danger)
            return
        }
        val token = tokenInput.text.toString().trim().takeIf { it.isNotEmpty() }
        store.save(normalizedUrl, token)

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    private fun showStatus(message: String, colorRes: Int) {
        statusText.visibility = View.VISIBLE
        statusText.setTextColor(ContextCompat.getColor(this, colorRes))
        statusText.text = message
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_EDITING = "extra_editing"
    }
}
