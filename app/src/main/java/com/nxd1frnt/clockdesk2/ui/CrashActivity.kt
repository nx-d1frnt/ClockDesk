package com.nxd1frnt.clockdesk2.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.transition.ChangeBounds
import androidx.transition.Fade
import androidx.transition.TransitionManager
import androidx.transition.TransitionSet
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.motion.MotionUtils
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.utils.CrashReportStore
import kotlin.math.ceil
import kotlin.math.roundToInt

class CrashActivity : AppCompatActivity() {

    private enum class PaneMode { NONE, LOG, QR }
    private enum class QrMode { GITHUB_ISSUE, PLAIN_TEXT }

    private lateinit var crashRoot: ConstraintLayout
    private lateinit var leftPane: View
    private lateinit var rightPaneCard: MaterialCardView
    private lateinit var paneLogContainer: View
    private lateinit var paneQrContainer: View
    private lateinit var tvExceptionSummary: TextView
    private lateinit var tvCrashDetails: TextView
    private lateinit var crashMessage: TextView
    private lateinit var autoRestartProgress: LinearProgressIndicator
    private lateinit var btnRestart: MaterialButton
    private lateinit var btnCancelAutoRestart: MaterialButton
    private lateinit var btnCopy: MaterialButton
    private lateinit var btnToggleDetails: MaterialButton
    private lateinit var btnToggleQr: MaterialButton
    private lateinit var qrModeToggle: MaterialButtonToggleGroup
    private lateinit var ivQrCode: ImageView
    private lateinit var tvQrHint: TextView

    private var currentPaneMode = PaneMode.NONE
    private var currentQrMode = QrMode.GITHUB_ISSUE
    private var isReviewMode = false
    private var autoRestartTimer: CountDownTimer? = null

    private var fullLogReport: String = ""
    private var githubIssueUrl: String = ""
    private var compactPlainText: String = ""
    private var githubQrBitmap: Bitmap? = null
    private var plainTextQrBitmap: Bitmap? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val resetCopyButtonRunnable = Runnable {
        btnCopy.setText(R.string.crash_btn_copy)
        btnCopy.setIconResource(R.drawable.ic_content_copy)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_crash)

        initViews()
        applyEdgeToEdgeInsets()
        setupCrashDetails()
        setupListeners()
        setupAutoRestartOrReview()
    }

    override fun onDestroy() {
        autoRestartTimer?.cancel()
        mainHandler.removeCallbacks(resetCopyButtonRunnable)
        super.onDestroy()
    }

    private fun initViews() {
        crashRoot = findViewById(R.id.crash_root)
        leftPane = findViewById(R.id.left_pane)
        rightPaneCard = findViewById(R.id.right_pane_card)
        paneLogContainer = findViewById(R.id.pane_log_container)
        paneQrContainer = findViewById(R.id.pane_qr_container)
        tvExceptionSummary = findViewById(R.id.tv_exception_summary)
        tvCrashDetails = findViewById(R.id.tv_crash_details)
        crashMessage = findViewById(R.id.crash_message)
        autoRestartProgress = findViewById(R.id.crash_auto_restart_progress)
        btnRestart = findViewById(R.id.btn_restart)
        btnCancelAutoRestart = findViewById(R.id.btn_cancel_auto_restart)
        btnCopy = findViewById(R.id.btn_copy)
        btnToggleDetails = findViewById(R.id.btn_toggle_details)
        btnToggleQr = findViewById(R.id.btn_toggle_qr)
        qrModeToggle = findViewById(R.id.qr_mode_toggle)
        ivQrCode = findViewById(R.id.iv_qr_code)
        tvQrHint = findViewById(R.id.tv_qr_hint)
    }

    private fun applyEdgeToEdgeInsets() {
        val basePaddingPx = (24 * resources.displayMetrics.density).roundToInt()
        ViewCompat.setOnApplyWindowInsetsListener(crashRoot) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(
                basePaddingPx + insets.left,
                basePaddingPx + insets.top,
                basePaddingPx + insets.right,
                basePaddingPx + insets.bottom
            )
            windowInsets
        }
    }

    private fun setupCrashDetails() {
        val stackTrace = intent.getStringExtra(EXTRA_STACK_TRACE) ?: "No stack trace provided"
        val threadName = intent.getStringExtra(EXTRA_THREAD_NAME) ?: "Unknown"
        val exceptionClass = intent.getStringExtra(EXTRA_EXCEPTION_CLASS) ?: "Unknown"
        val exceptionMessage = intent.getStringExtra(EXTRA_EXCEPTION_MESSAGE) ?: "No message"

        val shortException = exceptionClass.substringAfterLast('.')
        tvExceptionSummary.text = if (exceptionMessage.isNotBlank() && exceptionMessage != "No message") {
            "$shortException: $exceptionMessage"
        } else {
            shortException
        }

        val appVersion = getAppVersionInfo()
        val deviceInfo = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"

        fullLogReport = buildString {
            append("ClockDesk Crash Report\n")
            append("App Version: $appVersion\n")
            append("Device:      $deviceInfo\n")
            append("Thread:      $threadName\n")
            append("Exception:   $exceptionClass: $exceptionMessage\n")
            append("\n")
            append("Stack Trace:\n")
            append(stackTrace)
        }

        tvCrashDetails.text = formatStyledCrashLog(fullLogReport, exceptionClass)

        val compactTrace = stackTrace.take(MAX_QR_TRACE_CHARS).let {
            if (stackTrace.length > MAX_QR_TRACE_CHARS) "$it\n..." else it
        }
        compactPlainText = buildString {
            append("ClockDesk $appVersion\n")
            append("$deviceInfo\n")
            append("Thread: $threadName\n")
            append("$shortException: $exceptionMessage\n\n")
            append(compactTrace)
        }

        val issueTitle = "Crash: $shortException"
        val issueBody = buildString {
            append("**App Version:** $appVersion\n")
            append("**Device:** $deviceInfo\n")
            append("**Thread:** $threadName\n")
            append("**Exception:** `$exceptionClass: $exceptionMessage`\n\n")
            append("```\n$compactTrace\n```")
        }
        val baseUrl = getString(R.string.about_github_url).trimEnd('/')
        githubIssueUrl = "$baseUrl/issues/new?title=${Uri.encode(issueTitle)}&body=${Uri.encode(issueBody)}"
    }

    private fun formatStyledCrashLog(report: String, exceptionClass: String): CharSequence {
        val errorColor = MaterialColors.getColor(
            tvCrashDetails,
            androidx.appcompat.R.attr.colorError,
            Color.RED
        )
        val spannable = SpannableStringBuilder(report)
        val start = report.indexOf("Exception:")
        if (start >= 0) {
            val end = report.indexOf('\n', start).takeIf { it > start } ?: (start + exceptionClass.length)
            spannable.setSpan(
                ForegroundColorSpan(errorColor),
                start,
                end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return spannable
    }

    private fun getAppVersionInfo(): String {
        return try {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            val version = packageInfo.versionName ?: "Unknown"
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
            "$version (build $code)"
        } catch (e: Exception) {
            "Unknown"
        }
    }

    private fun setupListeners() {
        btnRestart.setOnClickListener {
            if (isReviewMode) {
                finish()
            } else {
                restartApp(markAcknowledged = true)
            }
        }

        btnCancelAutoRestart.setOnClickListener {
            cancelAutoRestart()
        }

        btnCopy.setOnClickListener {
            cancelAutoRestart()
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("ClockDesk Crash Log", fullLogReport)
            clipboard.setPrimaryClip(clip)

            mainHandler.removeCallbacks(resetCopyButtonRunnable)
            btnCopy.setText(R.string.crash_btn_copied)
            btnCopy.setIconResource(R.drawable.ic_check)
            mainHandler.postDelayed(resetCopyButtonRunnable, 2000L)

            Snackbar.make(crashRoot, R.string.crash_log_copied, Snackbar.LENGTH_SHORT).show()
        }

        btnToggleDetails.setOnClickListener {
            cancelAutoRestart()
            val nextMode = if (currentPaneMode == PaneMode.LOG) PaneMode.NONE else PaneMode.LOG
            setPaneMode(nextMode)
        }

        btnToggleQr.setOnClickListener {
            cancelAutoRestart()
            val nextMode = if (currentPaneMode == PaneMode.QR) PaneMode.NONE else PaneMode.QR
            setPaneMode(nextMode)
        }

        qrModeToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            currentQrMode = when (checkedId) {
                R.id.btn_qr_mode_text -> QrMode.PLAIN_TEXT
                else -> QrMode.GITHUB_ISSUE
            }
            renderQrCode()
        }
    }

    private fun setPaneMode(mode: PaneMode) {
        currentPaneMode = mode
        btnToggleDetails.isChecked = (mode == PaneMode.LOG)
        btnToggleQr.isChecked = (mode == PaneMode.QR)

        val constraintSet = ConstraintSet()
        constraintSet.clone(crashRoot)

        when (mode) {
            PaneMode.NONE -> {
                constraintSet.clear(R.id.left_pane, ConstraintSet.END)
                constraintSet.connect(R.id.left_pane, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                constraintSet.setVisibility(R.id.right_pane_card, View.GONE)
            }
            PaneMode.LOG -> {
                constraintSet.clear(R.id.left_pane, ConstraintSet.END)
                constraintSet.connect(R.id.left_pane, ConstraintSet.END, R.id.pane_guideline, ConstraintSet.START)
                constraintSet.setVisibility(R.id.right_pane_card, View.VISIBLE)
                paneLogContainer.visibility = View.VISIBLE
                paneQrContainer.visibility = View.GONE
            }
            PaneMode.QR -> {
                constraintSet.clear(R.id.left_pane, ConstraintSet.END)
                constraintSet.connect(R.id.left_pane, ConstraintSet.END, R.id.pane_guideline, ConstraintSet.START)
                constraintSet.setVisibility(R.id.right_pane_card, View.VISIBLE)
                paneLogContainer.visibility = View.GONE
                paneQrContainer.visibility = View.VISIBLE
                renderQrCode()
            }
        }

        val interpolator = MotionUtils.resolveThemeInterpolator(
            this,
            com.google.android.material.R.attr.motionEasingEmphasizedInterpolator,
            FastOutSlowInInterpolator()
        )
        val transition = TransitionSet().apply {
            ordering = TransitionSet.ORDERING_TOGETHER
            addTransition(ChangeBounds())
            addTransition(Fade())
            duration = 350L
            this.interpolator = interpolator
        }
        TransitionManager.beginDelayedTransition(crashRoot, transition)
        constraintSet.applyTo(crashRoot)
    }

    private fun renderQrCode() {
        val sizePx = (220 * resources.displayMetrics.density).roundToInt()
        val bitmap = when (currentQrMode) {
            QrMode.GITHUB_ISSUE -> {
                tvQrHint.setText(R.string.crash_qr_hint_github)
                githubQrBitmap ?: generateQrBitmap(githubIssueUrl, sizePx)?.also { githubQrBitmap = it }
            }
            QrMode.PLAIN_TEXT -> {
                tvQrHint.setText(R.string.crash_qr_hint_text)
                plainTextQrBitmap ?: generateQrBitmap(compactPlainText, sizePx)?.also { plainTextQrBitmap = it }
            }
        }

        if (bitmap != null) {
            ivQrCode.setImageBitmap(bitmap)
        } else {
            ivQrCode.setImageDrawable(null)
            Snackbar.make(crashRoot, R.string.crash_qr_error, Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun generateQrBitmap(content: String, sizePx: Int): Bitmap? {
        return try {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 0,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun setupAutoRestartOrReview() {
        isReviewMode = intent.getBooleanExtra(EXTRA_REVIEW_MODE, false)
        if (isReviewMode) {
            CrashReportStore.markAcknowledged(this)
            btnRestart.setText(R.string.crash_btn_close)
            setPaneMode(PaneMode.LOG)
            return
        }

        val crashLoopBlocked = intent.getBooleanExtra(EXTRA_CRASH_LOOP_BLOCKED, false)
        if (crashLoopBlocked) {
            crashMessage.text = "${getString(R.string.crash_message)}\n\n${getString(R.string.crash_loop_blocked_note)}"
            return
        }

        val timeoutSeconds = intent.getIntExtra(EXTRA_AUTO_RESTART_SECONDS, 0)
        if (timeoutSeconds <= 0) return

        val totalMs = timeoutSeconds * 1000L
        autoRestartProgress.visibility = View.VISIBLE
        autoRestartProgress.progress = 1000
        btnCancelAutoRestart.visibility = View.VISIBLE

        autoRestartTimer = object : CountDownTimer(totalMs, 100L) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsLeft = ceil(millisUntilFinished / 1000.0).toInt().coerceAtLeast(1)
                btnRestart.text = getString(R.string.crash_btn_restarting_in, secondsLeft)
                autoRestartProgress.progress = ((millisUntilFinished.toFloat() / totalMs) * 1000f).roundToInt()
            }

            override fun onFinish() {
                restartApp(markAcknowledged = false)
            }
        }.start()
    }

    private fun cancelAutoRestart() {
        if (autoRestartTimer == null) return
        autoRestartTimer?.cancel()
        autoRestartTimer = null
        autoRestartProgress.visibility = View.GONE
        btnCancelAutoRestart.visibility = View.GONE
        btnRestart.setText(R.string.crash_btn_restart)
    }

    private fun restartApp(markAcknowledged: Boolean) {
        autoRestartTimer?.cancel()
        autoRestartTimer = null
        if (markAcknowledged) {
            CrashReportStore.markAcknowledged(this)
        }
        val restartIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (restartIntent != null) {
            restartIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            startActivity(restartIntent)
        }
        finish()
        android.os.Process.killProcess(android.os.Process.myPid())
        System.exit(0)
    }

    companion object {
        const val EXTRA_STACK_TRACE = "extra_stack_trace"
        const val EXTRA_THREAD_NAME = "extra_thread_name"
        const val EXTRA_EXCEPTION_CLASS = "extra_exception_class"
        const val EXTRA_EXCEPTION_MESSAGE = "extra_exception_message"
        const val EXTRA_AUTO_RESTART_SECONDS = "extra_auto_restart_seconds"
        const val EXTRA_CRASH_LOOP_BLOCKED = "extra_crash_loop_blocked"
        const val EXTRA_REVIEW_MODE = "extra_review_mode"
        private const val MAX_QR_TRACE_CHARS = 700
    }
}
