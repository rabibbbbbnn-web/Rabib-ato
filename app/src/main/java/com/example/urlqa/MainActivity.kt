
package com.example.urlqa

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.net.URI

class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())

    private lateinit var urlInput: EditText
    private lateinit var waitInput: EditText
    private lateinit var countInput: EditText
    private lateinit var startButton: Button
    private lateinit var stopButton: Button
    private lateinit var statusText: TextView
    private lateinit var countText: TextView
    private lateinit var timerText: TextView
    private lateinit var progress: ProgressBar
    private lateinit var webView: WebView

    private var targetUrl = ""
    private var waitSeconds = 10
    private var totalRuns = 1
    private var completedRuns = 0
    private var running = false
    private var navigating = false
    private var deadlineMs = 0L
    private var timerTask: Runnable? = null
    private var loadError: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(16))
            setBackgroundColor(Color.rgb(246, 248, 252))
        }

        val title = TextView(this).apply {
            text = "URL QA Runner"
            textSize = 25f
            setTextColor(Color.rgb(20, 35, 60))
        }
        page.addView(title)

        val subtitle = TextView(this).apply {
            text = "Website Quality Testing"
            textSize = 13f
            setTextColor(Color.DKGRAY)
        }
        page.addView(subtitle)

        urlInput = field("Website URL", "https://example.com")
        page.addView(urlInput)

        waitInput = field("Wait Time (Seconds)", "10", true)
        page.addView(waitInput)

        countInput = field("Total Test Runs", "3", true)
        page.addView(countInput)

        startButton = Button(this).apply {
            text = "START QA TEST"
            setOnClickListener { startTest() }
        }
        page.addView(startButton)

        stopButton = Button(this).apply {
            text = "STOP TEST"
            isEnabled = false
            setOnClickListener { finishTest("Stopped by user") }
        }
        page.addView(stopButton)

        statusText = TextView(this).apply {
            text = "Status: Ready"
            textSize = 15f
            setTextColor(Color.rgb(25, 70, 130))
        }
        page.addView(statusText)

        countText = TextView(this).apply {
            text = "Completed: 0 / 0"
            textSize = 14f
        }
        page.addView(countText)

        progress = ProgressBar(
            this, null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
        }
        page.addView(progress)

        timerText = TextView(this).apply {
            text = "Wait Timer: --"
            textSize = 14f
        }
        page.addView(timerText)

        webView = WebView(this).apply {
            visibility = View.GONE
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webChromeClient = WebChromeClient()

            webViewClient = object : WebViewClient() {

                override fun onPageFinished(
                    view: WebView?,
                    url: String?
                ) {
                    if (running && navigating &&
                        url != null &&
                        url.startsWith("http")
                    ) {
                        navigating = false
                        beginWaitPeriod()
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true &&
                        running && navigating
                    ) {
                        loadError = error?.description?.toString()
                            ?: "Page load failed"
                        navigating = false
                        beginWaitPeriod()
                    }
                }
            }
        }

        page.addView(
            webView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(page)
    }

    private fun field(
        label: String,
        hint: String,
        numeric: Boolean = false
    ): EditText {
        return EditText(this).apply {
            this.hint = "$label — $hint"
            textSize = 15f
            singleLine = true

            inputType = if (numeric) {
                android.text.InputType.TYPE_CLASS_NUMBER
            } else {
                android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_URI
            }
        }
    }

    private fun startTest() {
        if (running) return

        val rawUrl = urlInput.text.toString().trim()
        val parsed = runCatching { URI(rawUrl) }.getOrNull()

        if (parsed == null ||
            parsed.scheme !in listOf("http", "https") ||
            parsed.host.isNullOrBlank()
        ) {
            toast("Enter a valid website URL")
            return
        }

        val wait = waitInput.text.toString().toIntOrNull()
        val count = countInput.text.toString().toIntOrNull()

        if (wait == null || wait !in 1..3600) {
            toast("Wait time must be 1–3600 seconds")
            return
        }

        if (count == null || count !in 1..100) {
            toast("Runs must be 1–100")
            return
        }

        targetUrl = parsed.toString()
        waitSeconds = wait
        totalRuns = count
        completedRuns = 0
        running = true

        startButton.isEnabled = false
        stopButton.isEnabled = true
        urlInput.isEnabled = false
        waitInput.isEnabled = false
        countInput.isEnabled = false

        webView.visibility = View.VISIBLE
        updateProgress()
        openNextRun()
    }

    private fun openNextRun() {
        if (!running) return

        if (completedRuns >= totalRuns) {
            finishTest("QA test completed")
            return
        }

        navigating = true
        loadError = null

        statusText.text =
            "Status: Loading ${completedRuns + 1}/$totalRuns"

        timerText.text = "Wait Timer: Loading..."

        webView.loadUrl(targetUrl)
    }

    private fun beginWaitPeriod() {
        if (!running) return

        statusText.text = if (loadError == null) {
            "Status: Website loaded successfully"
        } else {
            "Status: Page error recorded"
        }

        deadlineMs =
            System.currentTimeMillis() + waitSeconds * 1000L

        val task = object : Runnable {
            override fun run() {
                if (!running) return

                val remaining =
                    ((deadlineMs - System.currentTimeMillis())
                        .coerceAtLeast(0) + 999) / 1000

                timerText.text = "Wait Timer: ${remaining}s"

                if (remaining > 0) {
                    handler.postDelayed(this, 250)
                } else {
                    completeCurrentRun()
                }
            }
        }

        timerTask = task
        handler.post(task)
    }

    private fun completeCurrentRun() {
        if (!running) return

        timerTask?.let(handler::removeCallbacks)
        timerTask = null

        completedRuns++
        updateProgress()

        statusText.text = "Status: Run $completedRuns completed"

        navigating = false
        webView.stopLoading()
        webView.loadUrl("about:blank")
        webView.visibility = View.GONE

        timerText.text = "Wait Timer: Complete"

        handler.postDelayed({
            if (running) {
                webView.visibility = View.VISIBLE
                openNextRun()
            }
        }, 700)
    }

    private fun updateProgress() {
        countText.text =
            "Completed: $completedRuns / $totalRuns"

        progress.progress =
            if (totalRuns > 0) {
                completedRuns * 100 / totalRuns
            } else 0
    }

    private fun finishTest(message: String) {
        running = false
        navigating = false

        timerTask?.let(handler::removeCallbacks)
        timerTask = null

        webView.stopLoading()
        webView.loadUrl("about:blank")
        webView.visibility = View.GONE

        statusText.text = "Status: $message"
        timerText.text = "Wait Timer: --"

        startButton.isEnabled = true
        stopButton.isEnabled = false
        urlInput.isEnabled = true
        waitInput.isEnabled = true
        countInput.isEnabled = true

        updateProgress()
        toast(message)
    }

    override fun onPause() {
        super.onPause()

        if (running && timerTask != null) {
            timerTask?.let(handler::removeCallbacks)
            timerTask = null
            statusText.text = "Status: Paused"
        }
    }

    override fun onResume() {
        super.onResume()

        if (running && timerTask == null &&
            deadlineMs > 0L && !navigating
        ) {
            if (System.currentTimeMillis() >= deadlineMs) {
                completeCurrentRun()
            } else {
                beginWaitPeriod()
            }
        }
    }

    override fun onDestroy() {
        timerTask?.let(handler::removeCallbacks)
        webView.destroy()
        super.onDestroy()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }
}
