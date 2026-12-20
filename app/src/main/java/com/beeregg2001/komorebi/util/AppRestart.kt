package com.beeregg2001.komorebi.util

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.core.content.IntentCompat
import com.beeregg2001.komorebi.MainActivity
import com.beeregg2001.komorebi.media.BackgroundPlaybackService
import java.io.File

/**
 * Restarts the application in a fresh process by handing off launch control to
 * [AppRestartActivity] in a dedicated `:restart` process.
 */
object AppRestart {
    private const val RESTART_PROCESS_SUFFIX = ":restart"
    internal const val EXTRA_RESTART_INTENT = "com.beeregg2001.komorebi.extra.RESTART_INTENT"
    internal const val EXTRA_MAIN_PID = "com.beeregg2001.komorebi.extra.MAIN_PID"

    fun isRestartProcess(context: Context): Boolean {
        val processName = currentProcessName(context) ?: return false
        return processName.endsWith(RESTART_PROCESS_SUFFIX)
    }

    fun buildMainRestartIntent(context: Context): Intent {
        val intent = Intent.makeRestartActivityTask(ComponentName(context, MainActivity::class.java))
        val activity = context.findActivity()
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val task = activityManager?.appTasks?.firstOrNull { it.taskInfo?.id == activity?.taskId }
        if (task?.taskInfo?.baseIntent?.hasCategory(Intent.CATEGORY_HOME) == true) {
            intent.removeCategory(Intent.CATEGORY_LAUNCHER)
            intent.addCategory(Intent.CATEGORY_HOME)
        }
        return intent
    }

    fun createPhoenixIntent(context: Context): Intent =
        Intent(context, AppRestartActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(EXTRA_RESTART_INTENT, buildMainRestartIntent(context))
            putExtra(EXTRA_MAIN_PID, Process.myPid())
        }

    fun restart(context: Context) {
        runCatching {
            context.stopService(Intent(context, BackgroundPlaybackService::class.java))
        }
        context.startActivity(createPhoenixIntent(context))
        context.findActivity()?.finish()
        Runtime.getRuntime().exit(0)
    }

    private fun currentProcessName(context: Context): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return Application.getProcessName()
        }
        val cmdline = runCatching {
            File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n', '\r')
        }.getOrNull()
        if (!cmdline.isNullOrEmpty()) return cmdline
        val pid = Process.myPid()
        val activityManager = context.getSystemService(ActivityManager::class.java)
        return activityManager?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

/**
 * Transient activity hosted in `:restart` so the main `singleInstance` [MainActivity]
 * process can terminate cleanly before a fresh instance is launched.
 */
class AppRestartActivity : Activity() {
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val rawIntent = IntentCompat.getParcelableExtra(
            intent,
            AppRestart.EXTRA_RESTART_INTENT,
            Intent::class.java,
        )
        val restartIntent = if (rawIntent?.component?.packageName == packageName) {
            rawIntent
        } else {
            AppRestart.buildMainRestartIntent(this)
        }
        val mainPid = intent.getIntExtra(AppRestart.EXTRA_MAIN_PID, -1)

        if (mainPid > 0 && mainPid != Process.myPid() && isProcessAlive(mainPid)) {
            Process.killProcess(mainPid)
            awaitTerminationAndLaunch(restartIntent, mainPid, remainingPolls = MAX_KILL_POLLS)
        } else {
            launchAndExit(restartIntent)
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun awaitTerminationAndLaunch(
        restartIntent: Intent,
        mainPid: Int,
        remainingPolls: Int,
    ) {
        if (remainingPolls <= 0 || !isProcessAlive(mainPid)) {
            launchAndExit(restartIntent)
            return
        }
        mainHandler.postDelayed(
            {
                if (!isFinishing && !isDestroyed) {
                    awaitTerminationAndLaunch(restartIntent, mainPid, remainingPolls - 1)
                }
            },
            KILL_POLL_INTERVAL_MS,
        )
    }

    private fun isProcessAlive(pid: Int): Boolean {
        val activityManager = getSystemService(ActivityManager::class.java) ?: return false
        return activityManager.runningAppProcesses?.any { it.pid == pid } == true
    }

    private fun launchAndExit(restartIntent: Intent) {
        restartIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(restartIntent)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        finish()
        Runtime.getRuntime().exit(0)
    }

    private companion object {
        const val KILL_POLL_INTERVAL_MS = 40L
        const val MAX_KILL_POLLS = 10
    }
}
