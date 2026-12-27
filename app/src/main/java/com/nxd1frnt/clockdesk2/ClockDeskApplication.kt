package com.nxd1frnt.clockdesk2

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.preference.PreferenceManager
import com.nxd1frnt.clockdesk2.ui.CrashActivity
import com.nxd1frnt.clockdesk2.utils.CrashReportStore
import java.io.PrintWriter
import java.io.StringWriter

class ClockDeskApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        com.nxd1frnt.clockdesk2.timer.TimerManager.init(this)

        val processName = getCurrentProcessName(this)
        // Only set the uncaught exception handler in the main process, not the crash reporting process itself.
        if (!processName.endsWith(":crash")) {
            com.nxd1frnt.clockdesk2.alarms.DeskAlarmManager.init(this)
            com.nxd1frnt.clockdesk2.notifications.producers.RemoteNotificationBridge.getInstance(this)
            com.nxd1frnt.clockdesk2.notifications.AppNotificationManager.getInstance(this)
            if (!Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
                Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                    try {
                        launchCrashActivity(thread, throwable)
                    } catch (e: Exception) {
                        Log.e("ClockDeskApp", "Failed to launch crash activity", e)
                        defaultHandler?.uncaughtException(thread, throwable)
                    } finally {
                        Process.killProcess(Process.myPid())
                        System.exit(10)
                    }
                }
            }
        }
    }

    private fun launchCrashActivity(thread: Thread, throwable: Throwable) {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        throwable.printStackTrace(pw)
        val stackTrace = sw.toString()
        val exceptionClass = throwable.javaClass.name
        val exceptionMessage = throwable.localizedMessage ?: throwable.message ?: "No message"

        val rapidCount = CrashReportStore.saveCrash(
            context = this,
            stackTrace = stackTrace,
            threadName = thread.name,
            exceptionClass = exceptionClass,
            exceptionMessage = exceptionMessage
        )

        val timeoutSeconds = PreferenceManager.getDefaultSharedPreferences(this)
            .getString("crash_auto_restart_timeout", "10")
            ?.toIntOrNull()
            ?: 10
        val allowAutoRestart = CrashReportStore.shouldAutoRestart(rapidCount, timeoutSeconds)
        val crashLoopBlocked = timeoutSeconds > 0 && !allowAutoRestart

        val crashIntent = Intent(this, CrashActivity::class.java).apply {
            putExtra(CrashActivity.EXTRA_STACK_TRACE, stackTrace)
            putExtra(CrashActivity.EXTRA_THREAD_NAME, thread.name)
            putExtra(CrashActivity.EXTRA_EXCEPTION_CLASS, exceptionClass)
            putExtra(CrashActivity.EXTRA_EXCEPTION_MESSAGE, exceptionMessage)
            putExtra(CrashActivity.EXTRA_AUTO_RESTART_SECONDS, if (allowAutoRestart) timeoutSeconds else 0)
            putExtra(CrashActivity.EXTRA_CRASH_LOOP_BLOCKED, crashLoopBlocked)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(crashIntent)
    }

    private fun getCurrentProcessName(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return Application.getProcessName()
        }
        val pid = Process.myPid()
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val processInfos = manager?.runningAppProcesses
        if (processInfos != null) {
            for (info in processInfos) {
                if (info.pid == pid) {
                    return info.processName
                }
            }
        }
        return context.packageName
    }
}
