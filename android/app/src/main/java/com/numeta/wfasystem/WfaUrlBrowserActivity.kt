package com.numeta.wfasystem

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.Executors

/**
 * Browser Kerja di dalam APK WFA System.
 * Mencatat alamat situs, judul halaman, dan durasi kunjungan ke node Firebase `urlActivity/{date}/{uid}/visits/{visitId}`
 * dengan struktur yang persis sama seperti ekstensi Chrome desktop.
 */
class WfaUrlBrowserActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_URL = "extra_url"
        const val EXTRA_DATABASE_URL = "extra_database_url"
        const val EXTRA_DB_ROOT = "extra_db_root"
        const val EXTRA_USER_ID = "extra_user_id"
        const val EXTRA_TOKEN = "extra_token"
        const val EXTRA_DATE = "extra_date"
    }

    private lateinit var webView: WebView
    private lateinit var etUrl: EditText
    private lateinit var progressBar: ProgressBar

    private var databaseUrl: String = ""
    private var dbRoot: String = "luzie-react"
    private var userId: String = ""
    private var token: String = ""
    private var dateStr: String = ""

    private var currentUrl: String = ""
    private var currentDomain: String = ""
    private var currentTitle: String = ""
    private var currentStartedAt: Long = 0L
    private var currentSeconds: Int = 0
    private var currentVisitId: String = ""

    private val handler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var isResumedState = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (isResumedState && currentDomain.isNotEmpty()) {
                currentSeconds += 5
                WfaTrackingState.recordAppInteraction(isKey = false)
                if (currentSeconds % 30 == 0) {
                    flushCurrentVisit(resetSession = true)
                }
            }
            handler.postDelayed(this, 5000L)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_wfa_url_browser)

        databaseUrl = (intent.getStringExtra(EXTRA_DATABASE_URL) ?: "").trimEnd('/')
        dbRoot = intent.getStringExtra(EXTRA_DB_ROOT) ?: "luzie-react"
        userId = intent.getStringExtra(EXTRA_USER_ID) ?: ""
        token = intent.getStringExtra(EXTRA_TOKEN) ?: ""
        dateStr = intent.getStringExtra(EXTRA_DATE) ?: ""
        val initialUrl = normalizeUrl(intent.getStringExtra(EXTRA_URL) ?: "https://www.google.com")

        webView = findViewById(R.id.workWebView)
        etUrl = findViewById(R.id.etUrl)
        progressBar = findViewById(R.id.progressBar)

        findViewById<Button>(R.id.btnBack).setOnClickListener {
            if (webView.canGoBack()) webView.goBack() else finish()
        }
        findViewById<Button>(R.id.btnClose).setOnClickListener {
            finish()
        }

        etUrl.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                val target = normalizeUrl(etUrl.text.toString())
                webView.loadUrl(target)
                true
            } else {
                false
            }
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                progressBar.progress = newProgress
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    currentTitle = title
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (!url.isNullOrBlank()) {
                    etUrl.setText(url)
                    switchActiveUrl(url, view?.title ?: "")
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (!url.isNullOrBlank()) {
                    etUrl.setText(url)
                    if (url == currentUrl && !view?.title.isNullOrBlank()) {
                        currentTitle = view?.title ?: currentTitle
                    }
                }
            }
        }

        etUrl.setText(initialUrl)
        webView.loadUrl(initialUrl)
        handler.postDelayed(tickRunnable, 5000L)
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        WfaTrackingState.recordAppInteraction(isKey = false)
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        WfaTrackingState.recordAppInteraction(isKey = true)
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        isResumedState = true
    }

    override fun onPause() {
        isResumedState = false
        flushCurrentVisit(resetSession = true)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        flushCurrentVisit(resetSession = false)
        ioExecutor.shutdown()
        super.onDestroy()
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "https://www.google.com"
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else if (trimmed.contains(".") && !trimmed.contains(" ")) {
            "https://$trimmed"
        } else {
            "https://www.google.com/search?q=${java.net.URLEncoder.encode(trimmed, "UTF-8")}"
        }
    }

    private fun extractDomain(url: String): String {
        return try {
            val uri = URI(url)
            val scheme = uri.scheme ?: ""
            if (scheme != "http" && scheme != "https") return ""
            (uri.host ?: "").removePrefix("www.")
        } catch (_: Exception) {
            ""
        }
    }

    private fun switchActiveUrl(url: String, title: String) {
        val domain = extractDomain(url)
        if (domain.isEmpty()) return
        if (url == currentUrl) {
            if (title.isNotBlank()) currentTitle = title
            return
        }
        flushCurrentVisit(resetSession = false)
        currentUrl = url
        currentDomain = domain
        currentTitle = title
        currentStartedAt = System.currentTimeMillis()
        currentSeconds = 0
        currentVisitId = "${currentStartedAt}_${(1000..9999).random()}"
    }

    private fun flushCurrentVisit(resetSession: Boolean) {
        if (databaseUrl.isEmpty() || userId.isEmpty() || token.isEmpty() || dateStr.isEmpty()) return
        if (currentDomain.isEmpty() || currentSeconds <= 0 || currentVisitId.isEmpty()) return

        val safeUid = userId.replace(Regex("[.#$/\\[\\]]"), "_")
        val visitId = currentVisitId
        val payload = JSONObject().apply {
            put("ts", currentStartedAt)
            put("domain", currentDomain)
            put("url", currentUrl.take(500))
            put("title", currentTitle.take(200))
            put("seconds", currentSeconds)
            put("token", token)
        }

        if (resetSession) {
            currentStartedAt = System.currentTimeMillis()
            currentSeconds = 0
            currentVisitId = "${currentStartedAt}_${(1000..9999).random()}"
        } else {
            currentSeconds = 0
        }

        val targetEndpoint = "$databaseUrl/$dbRoot/urlActivity/$dateStr/$safeUid/visits/$visitId.json"
        ioExecutor.execute {
            try {
                val conn = (URL(targetEndpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"
                    setRequestProperty("Content-Type", "application/json")
                    connectTimeout = 8000
                    readTimeout = 8000
                    doOutput = true
                }
                OutputStreamWriter(conn.outputStream, "UTF-8").use { writer ->
                    writer.write(payload.toString())
                }
                conn.responseCode
                conn.disconnect()
            } catch (_: Exception) {
                // Gagal jaringan sesaat -> lanjutkan
            }
        }
    }
}
