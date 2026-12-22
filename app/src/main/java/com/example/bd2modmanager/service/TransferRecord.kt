package com.example.bd2modmanager.service

import com.example.bd2modmanager.R
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.example.bd2modmanager.BuildConfig
import java.text.DateFormat
import java.util.Date

/** Store only the latest check and transfer locally. Exclude paths, mod names, account and device IDs. */
internal class TransferRecord(private val context: Context) {
    private val prefs = context.getSharedPreferences("studio_copy_status", Context.MODE_PRIVATE)
    private fun time(ms: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(ms))

    fun note(check: Boolean, action: String, stage: String) {
        val text = time(System.currentTimeMillis()) + " · " + action + "\n" + stage.take(350)
        prefs.edit().putString(if (check) "check" else "transfer", text).commit()
    }

    fun report(): String = buildString {
        append(context.getString(R.string.app_name) + " " + BuildConfig.VERSION_NAME + " · Android " + Build.VERSION.RELEASE)
        prefs.getString("transfer", null)?.let { append("\n\n" + it) }
        prefs.getString("check", null)?.let { append("\n\n" + it) }
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching {
                val manager = context.getSystemService(ActivityManager::class.java) ?: return@runCatching
                val mine = context.packageName
                val history = manager.getHistoricalProcessExitReasons(mine, 0, 16)
                val interesting = history.filter { it.processName == mine || it.processName == mine + ":transfer" }
                for (name in listOf(mine, mine + ":transfer")) {
                    val row = interesting.firstOrNull { it.processName == name && it.reason in listOf(
                        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
                        ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_ANR,
                        ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_EXIT_SELF)
                    } ?: continue
                    val why = when (row.reason) {
                        ApplicationExitInfo.REASON_CRASH -> "App crash"
                        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
                        ApplicationExitInfo.REASON_LOW_MEMORY -> "Low memory"
                        ApplicationExitInfo.REASON_ANR -> "App stopped responding"
                        ApplicationExitInfo.REASON_SIGNALED -> "Signal " + row.status
                        else -> "Process exited, status " + row.status
                    }
                    append("\n\nLast recorded " + (if (name == mine) "app" else "worker") + " exit\n" +
                        time(row.timestamp) + " · " + why)
                }
            }
        }
    }
}
