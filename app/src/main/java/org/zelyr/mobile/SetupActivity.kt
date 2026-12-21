package org.zelyr.mobile

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class SetupActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: GatewayStore
    private lateinit var urlInput: EditText
    private lateinit var tokenInput: EditText
    private lateinit var statusText: TextView
    private lateinit var pairButton: Button
    private lateinit var testButton: Button
    private lateinit var saveButton: Button
    private lateinit var cancelButton: Button
    private lateinit var pairingCard: LinearLayout
    private lateinit var pairingCodeText: TextView
    private lateinit var pairingHintText: TextView
    private lateinit var pairingCountdownText: TextView
    private lateinit var cancelPairButton: Button
    private lateinit var manualToggle: TextView
    private lateinit var manualSection: LinearLayout

    private var activePairId: String? = null
    private var activePairUrl: String = ""
    private var pairExpiresAtMs: Long = 0L
    private var manualExpanded: Boolean = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            val pairId = activePairId ?: return
            val remainingSec = ((pairExpiresAtMs - System.currentTimeMillis()) / 1000L).toInt()
            if (remainingSec <= 0) {
                stopPairing(getString(R.string.setup_pair_expired), R.color.zelyr_danger)
                return
            }
            pairingCountdownText.text = "Expires in ${remainingSec}s"
            pollPairStatus(activePairUrl, pairId)
        }
    }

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
        pairButton = findViewById(R.id.pairButton)
        testButton = findViewById(R.id.testButton)
        saveButton = findViewById(R.id.saveButton)
        cancelButton = findViewById(R.id.cancelButton)
        pairingCard = findViewById(R.id.pairingCard)
        pairingCodeText = findViewById(R.id.pairingCodeText)
        pairingHintText = findViewById(R.id.pairingHintText)
        pairingCountdownText = findViewById(R.id.pairingCountdownText)
        cancelPairButton = findViewById(R.id.cancelPairButton)
        manualToggle = findViewById(R.id.manualToggle)
        manualSection = findViewById(R.id.manualSection)

        store.gatewayUrl?.let { urlInput.setText(it) }
        store.bearerToken?.let { tokenInput.setText(it) }

        val editingExisting = intent.getBooleanExtra(EXTRA_EDITING, false) && store.isConfigured()
        cancelButton.visibility = if (editingExisting) View.VISIBLE else View.GONE
        cancelButton.setOnClickListener { finish() }

        manualToggle.setOnClickListener {
            manualExpanded = !manualExpanded
            manualSection.visibility = if (manualExpanded) View.VISIBLE else View.GONE
            manualToggle.text = getString(
                if (manualExpanded) R.string.setup_manual_toggle_hide else R.string.setup_manual_toggle,
            )
        }

        pairButton.setOnClickListener { startPairing() }
        cancelPairButton.setOnClickListener { stopPairing("Pairing cancelled.", R.color.zelyr_muted) }
        testButton.setOnClickListener { runHealthTest() }
        saveButton.setOnClickListener { saveAndConnect() }
    }

    private fun startPairing() {
        val parsed = GatewayConfig.normalizeGatewayUrl(urlInput.text.toString())
        val normalizedUrl = parsed.getOrElse { err ->
            showStatus(err.message ?: "Invalid URL", R.color.zelyr_danger)
            return
        }

        pairButton.isEnabled = false
        testButton.isEnabled = false
        statusText.visibility = View.GONE
        val deviceName = (Build.MODEL ?: "Android Device").replace("\"", "").trim().ifEmpty { "Android Device" }

        executor.execute {
            val result = try {
                val conn = (URL(GatewayConfig.buildPairRequestUrl(normalizedUrl)).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 5000
                    readTimeout = 5000
                    instanceFollowRedirects = false
                    setRequestProperty("Content-Type", "application/json")
                }
                val payload = """{"device_name":"$deviceName"}""".toByteArray(Charsets.UTF_8)
                conn.outputStream.use { it.write(payload) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()
                GatewayConfig.parsePairRequestResponse(code, body)
            } catch (e: Exception) {
                PairRequestResult(
                    ok = false,
                    pairId = null,
                    code = null,
                    expiresInSeconds = 0,
                    message = e.message ?: "Could not reach gateway",
                )
            }

            runOnUiThread {
                if (!result.ok || result.pairId == null || result.code == null) {
                    pairButton.isEnabled = true
                    testButton.isEnabled = true
                    pairButton.text = getString(R.string.setup_try_again_btn)
                    showStatus(result.message, R.color.zelyr_danger)
                    return@runOnUiThread
                }
                activePairId = result.pairId
                activePairUrl = normalizedUrl
                pairExpiresAtMs = System.currentTimeMillis() + (result.expiresInSeconds * 1000L)
                pairingCodeText.text = result.code
                pairingHintText.text = getString(R.string.setup_pair_instruction, result.code)
                pairingCountdownText.text = "Expires in ${result.expiresInSeconds}s"
                pairingCard.visibility = View.VISIBLE
                handler.removeCallbacks(pollRunnable)
                handler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
            }
        }
    }

    private fun pollPairStatus(baseUrl: String, pairId: String) {
        executor.execute {
            val res = try {
                val conn = (URL(GatewayConfig.buildPairStatusUrl(baseUrl, pairId)).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 5000
                    instanceFollowRedirects = false
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()
                GatewayConfig.parsePairStatusResponse(code, body)
            } catch (_: Exception) {
                PairStatusResult(status = "pending", token = null)
            }

            runOnUiThread {
                if (activePairId != pairId) return@runOnUiThread
                when (res.status) {
                    "approved" -> {
                        handler.removeCallbacks(pollRunnable)
                        activePairId = null
                        store.save(baseUrl, res.token)
                        launchMain()
                    }
                    "denied" -> stopPairing(getString(R.string.setup_pair_denied), R.color.zelyr_danger)
                    "expired" -> stopPairing(getString(R.string.setup_pair_expired), R.color.zelyr_danger)
                    else -> handler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
                }
            }
        }
    }

    private fun stopPairing(message: String, colorRes: Int) {
        handler.removeCallbacks(pollRunnable)
        activePairId = null
        pairingCard.visibility = View.GONE
        pairButton.isEnabled = true
        testButton.isEnabled = true
        pairButton.text = getString(R.string.setup_try_again_btn)
        showStatus(message, colorRes)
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
        launchMain()
    }

    private fun launchMain() {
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
        handler.removeCallbacks(pollRunnable)
        activePairId = null
        executor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_EDITING = "extra_editing"
        private const val POLL_INTERVAL_MS = 1500L
    }
}
