package com.nxd1frnt.clockdesk2.smartchips.plugins

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.smartchips.ISmartChip
import com.nxd1frnt.clockdesk2.smartchips.setTextWithFade
import com.nxd1frnt.clockdesk2.ui.CrashActivity
import com.nxd1frnt.clockdesk2.utils.CrashReportStore

class CrashRecoveryChipPlugin(private val context: Context) : ISmartChip {

    override val preferenceKey: String = "show_crash_recovery"

    private var stateChangeListener: (() -> Unit)? = null

    override fun setOnStateChangeListener(listener: () -> Unit) {
        this.stateChangeListener = listener
    }

    override fun createView(context: Context): View {
        val view = LayoutInflater.from(context)
            .inflate(R.layout.smart_chip_layout, null, false)

        view.setOnClickListener {
            val savedCrash = CrashReportStore.getUnacknowledgedCrash(context)
            CrashReportStore.markAcknowledged(context)
            stateChangeListener?.invoke()

            if (savedCrash != null) {
                val intent = Intent(context, CrashActivity::class.java).apply {
                    putExtra(CrashActivity.EXTRA_STACK_TRACE, savedCrash.stackTrace)
                    putExtra(CrashActivity.EXTRA_THREAD_NAME, savedCrash.threadName)
                    putExtra(CrashActivity.EXTRA_EXCEPTION_CLASS, savedCrash.exceptionClass)
                    putExtra(CrashActivity.EXTRA_EXCEPTION_MESSAGE, savedCrash.exceptionMessage)
                    putExtra(CrashActivity.EXTRA_REVIEW_MODE, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
        return view
    }

    override fun update(view: View, sharedPreferences: SharedPreferences): Boolean {
        CrashReportStore.getUnacknowledgedCrash(context) ?: return false

        val iconView = view.findViewById<ImageView>(R.id.chip_icon)
        val textView = view.findViewById<TextView>(R.id.chip_text)

        if (iconView != null && iconView.tag != R.drawable.ic_crash_symbol) {
            iconView.setImageResource(R.drawable.ic_crash_symbol)
            iconView.tag = R.drawable.ic_crash_symbol
        }

        textView?.setTextWithFade(context.getString(R.string.crash_recovery_chip_text))
        return true
    }
}
