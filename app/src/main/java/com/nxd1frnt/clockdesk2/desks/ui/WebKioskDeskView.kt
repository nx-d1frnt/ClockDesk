package com.nxd1frnt.clockdesk2.desks.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputLayout
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.desks.DeskItem
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager

class WebKioskDeskView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val webView: WebView
    private val progressIndicator: LinearProgressIndicator
    private val emptyLayout: LinearLayout
    private val errorLayout: LinearLayout
    private val txtErrorDetail: TextView
    private val btnErrorRetry: MaterialButton
    private val btnErrorSettings: MaterialButton
    private val btnSetupUrl: MaterialButton
    private val btnBack: ImageView
    private val btnReload: ImageView
    private val btnSettings: ImageView

    private var currentDesk: DeskItem? = null
    private var onUpdatedCallback: ((DeskItem) -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var refreshRunnable: Runnable? = null
    private var configuredUrl: String? = null
    private var isPageActive = false
    private var disposed = false
    private var restoredScroll: Pair<Int, Int>? = null

    private val edgeMarginPx = (40 * resources.displayMetrics.density)

    init {
        LayoutInflater.from(context).inflate(R.layout.desk_web_kiosk_layout, this, true)

        webView = findViewById(R.id.kiosk_web_view)
        progressIndicator = findViewById(R.id.kiosk_progress)
        emptyLayout = findViewById(R.id.kiosk_empty_layout)
        errorLayout = findViewById(R.id.kiosk_error_layout)
        txtErrorDetail = findViewById(R.id.txt_kiosk_error_detail)
        btnErrorRetry = findViewById(R.id.btn_kiosk_error_retry)
        btnErrorSettings = findViewById(R.id.btn_kiosk_error_settings)
        btnSetupUrl = findViewById(R.id.btn_kiosk_setup_url)
        btnBack = findViewById(R.id.btn_kiosk_back)
        btnReload = findViewById(R.id.btn_kiosk_reload)
        btnSettings = findViewById(R.id.btn_kiosk_settings)

        initWebView()
        updateBackState()

        btnBack.setOnClickListener {
            if (webView.canGoBack()) {
                webView.goBack()
            }
        }

        btnReload.setOnClickListener {
            errorLayout.visibility = View.GONE
            webView.visibility = View.VISIBLE
            webView.reload()
        }

        btnSettings.setOnClickListener {
            showSettingsDialog()
        }

        btnSetupUrl.setOnClickListener {
            showSettingsDialog()
        }

        btnErrorRetry.setOnClickListener {
            errorLayout.visibility = View.GONE
            webView.visibility = View.VISIBLE
            webView.reload()
        }

        btnErrorSettings.setOnClickListener {
            showSettingsDialog()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun initWebView() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.cacheMode = WebSettings.LOAD_DEFAULT

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                errorLayout.visibility = View.GONE
                webView.visibility = View.VISIBLE
                progressIndicator.visibility = View.VISIBLE
                updateBackState()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressIndicator.visibility = View.GONE
                updateBackState()
                restoredScroll?.let { (x, y) ->
                    restoredScroll = null
                    webView.post { if (!disposed) webView.scrollTo(x, y) }
                }
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request == null || request.isForMainFrame) {
                    progressIndicator.visibility = View.GONE
                    webView.visibility = View.GONE
                    errorLayout.visibility = View.VISIBLE
                    txtErrorDetail.text = error?.description?.toString().orEmpty()
                    updateBackState()
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressIndicator.setProgressCompat(newProgress, true)
                if (newProgress >= 100) {
                    progressIndicator.visibility = View.GONE
                }
            }
        }

        // Edge swipe detection to allow horizontal page transitions to adjacent desks
        webView.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val isNearEdge = event.x < edgeMarginPx || event.x > (v.width - edgeMarginPx)
                    if (isNearEdge) {
                        parent?.requestDisallowInterceptTouchEvent(false)
                    } else {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    // Stay respectful of parent if near edge
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            false
        }
    }

    fun bindDesk(desk: DeskItem, onUpdated: (DeskItem) -> Unit) {
        currentDesk = desk
        onUpdatedCallback = onUpdated

        val url = desk.customUrl.trim()
        if (url.isNotEmpty() && (url.startsWith("http://") || url.startsWith("https://"))) {
            emptyLayout.visibility = View.GONE
            errorLayout.visibility = View.GONE
            webView.visibility = View.VISIBLE
            if (configuredUrl != url) {
                restoredScroll = null
                webView.loadUrl(url)
            }
        } else {
            emptyLayout.visibility = View.VISIBLE
            errorLayout.visibility = View.GONE
            webView.visibility = View.GONE
        }
        configuredUrl = url
        updateBackState()

        scheduleAutoRefresh()
    }

    private fun scheduleAutoRefresh() {
        refreshRunnable?.let { mainHandler.removeCallbacks(it) }
        refreshRunnable = null
        if (!isPageActive || !isAttachedToWindow || disposed) return
        val minutes = currentDesk?.autoRefreshMinutes ?: 0
        if (minutes > 0) {
            val intervalMs = minutes * 60 * 1000L
            val runnable = object : Runnable {
                override fun run() {
                    webView.reload()
                    mainHandler.postDelayed(this, intervalMs)
                }
            }
            refreshRunnable = runnable
            mainHandler.postDelayed(runnable, intervalMs)
        }
    }

    private fun showSettingsDialog() {
        val desk = currentDesk ?: return
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_kiosk_settings, null, false)
        val editUrl = dialogView.findViewById<EditText>(R.id.edit_kiosk_url)
        val urlLayout = editUrl.parent?.parent as? TextInputLayout
        val editInterval = dialogView.findViewById<EditText>(R.id.edit_kiosk_interval)

        editUrl.setText(desk.customUrl)
        editInterval.setText(if (desk.autoRefreshMinutes > 0) desk.autoRefreshMinutes.toString() else "0")

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.kiosk_url_dialog_title)
            .setView(dialogView)
            .setPositiveButton(R.string.apply, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                var newUrl = editUrl.text.toString().trim()
                if (newUrl.isNotEmpty() && !newUrl.startsWith("http://") && !newUrl.startsWith("https://")) {
                    newUrl = "https://$newUrl"
                }
                val valid = newUrl.isEmpty() || android.util.Patterns.WEB_URL.matcher(newUrl).matches()
                if (!valid) {
                    urlLayout?.error = context.getString(R.string.invalid_format)
                    return@setOnClickListener
                }
                urlLayout?.error = null
                val newInterval = (editInterval.text.toString().toIntOrNull() ?: 0).coerceIn(0, 1440)
                val updated = desk.copy(customUrl = newUrl, autoRefreshMinutes = newInterval)
                bindDesk(updated, onUpdatedCallback ?: {})
                onUpdatedCallback?.invoke(updated)
                dialog.dismiss()
            }
        }
        dialog.show()
        UiMonetThemeManager.styleAlertDialog(dialog)
    }

    private fun updateBackState() {
        val enabled = webView.canGoBack()
        btnBack.isEnabled = enabled
        btnBack.alpha = if (enabled) 1f else 0.38f
    }

    override fun onDetachedFromWindow() {
        refreshRunnable?.let { mainHandler.removeCallbacks(it) }
        webView.onPause()
        super.onDetachedFromWindow()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateActivity()
    }

    fun setPageActive(active: Boolean) {
        isPageActive = active
        updateActivity()
    }

    private fun updateActivity() {
        if (disposed) return
        if (isPageActive && isAttachedToWindow) webView.onResume() else webView.onPause()
        scheduleAutoRefresh()
    }

    fun savePageState(): Bundle = Bundle().apply {
        putString("configured_url", configuredUrl)
        putInt("scroll_x", webView.scrollX)
        putInt("scroll_y", webView.scrollY)
        webView.saveState(this)
    }

    fun restorePageState(state: Bundle) {
        restoredScroll = state.getInt("scroll_x") to state.getInt("scroll_y")
        if (webView.restoreState(state) != null) configuredUrl = state.getString("configured_url")
        else restoredScroll = null
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        mainHandler.removeCallbacksAndMessages(null)
        webView.stopLoading()
        webView.destroy()
        onUpdatedCallback = null
    }
}
