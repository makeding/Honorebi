package com.beeregg2001.komorebi.util

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import com.beeregg2001.komorebi.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

sealed class UpdateState {
    object Idle : UpdateState()
    object Checking : UpdateState()
    data class UpdateAvailable(
        val versionName: String,
        val releaseNotes: String,
        val apkUrl: String,
        val userInitiated: Boolean = false,
    ) : UpdateState()

    data class Downloading(val progressPercentage: Int) : UpdateState()
    object ReadyToInstall : UpdateState()
    data class AwaitingInstallConfirmation(val intent: Intent) : UpdateState()
    object Installing : UpdateState()
    object Cancelled : UpdateState()
    object UpToDate : UpdateState()
    data class Error(
        val message: String,
        val installationFailure: Boolean = false
    ) : UpdateState()
}

@Singleton
class AppUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("access") private val client: OkHttpClient = OkHttpClient(),
) {
    private var versionJsonUrl = VERSION_JSON_URL
    private var nowMs: () -> Long = System::currentTimeMillis

    internal constructor(
        context: Context,
        versionJsonUrl: String,
        nowMs: () -> Long = System::currentTimeMillis,
    ) : this(context) {
        this.versionJsonUrl = versionJsonUrl
        this.nowMs = nowMs
    }

    private val installPreferences = context.getSharedPreferences("update_install", Context.MODE_PRIVATE)
    private val downloadMutex = Mutex()
    private val checkMutex = Mutex()
    private val _updateState = MutableStateFlow(restoreInstallState())
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    // ★ 修正: 引数に receiveBetaUpdates フラグを追加し、デフォルトは false (Stable) とする
    suspend fun checkForUpdates(receiveBetaUpdates: Boolean = false, userInitiated: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (!checkMutex.tryLock()) return@withContext true
        try {
            if (isInstallPending()) return@withContext true
            val previousState = _updateState.value
            if (!userInitiated && previousState is UpdateState.Error && previousState.installationFailure) {
                return@withContext true
            }
            if (!userInitiated && isAutoCheckInCooldown(receiveBetaUpdates)) {
                return@withContext true
            }
            if (userInitiated && previousState is UpdateState.Error) clearFailedInstall()
            installPreferences.edit().remove("error").remove("result").apply()
            _updateState.value = UpdateState.Checking
            val request = Request.Builder().url(versionJsonUrl).build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val jsonString = response.body?.string()
                    if (jsonString == null) {
                        _updateState.value = UpdateState.Error(context.getString(R.string.updater_check_failed))
                        return@withContext false
                    }
                    val rootJson = JSONObject(jsonString)

                    // ★ 修正: ベータ版の受信が有効で、かつJSON内に "beta" オブジェクトが定義されていればそちらをパースする
                    val targetJson = if (receiveBetaUpdates && rootJson.has("beta")) {
                        rootJson.getJSONObject("beta")
                    } else {
                        rootJson
                    }

                    val latestVersionCode = targetJson.getInt("versionCode")
                    val latestVersionName = targetJson.getString("versionName")
                    val releaseNotes = targetJson.getString("releaseNotes")
                    val abiUrls = targetJson.optJSONObject("apkUrls")
                    val apkUrl = UpdateApkSelector.select(
                        supportedAbis = Build.SUPPORTED_ABIS.toList(),
                        abiUrls = abiUrls?.let { urls ->
                            urls.keys().asSequence().associateWith { urls.optString(it) }
                        }.orEmpty(),
                        universalUrl = targetJson.getString("apkUrl")
                    )

                    val currentVersionCode = getCurrentVersionCode()

                    if (latestVersionCode > currentVersionCode) {
                        _updateState.value =
                            UpdateState.UpdateAvailable(latestVersionName, releaseNotes, apkUrl, userInitiated)
                    } else {
                        _updateState.value = UpdateState.UpToDate
                    }
                    recordSuccessfulCheck(receiveBetaUpdates)
                    true
                } else {
                    _updateState.value = UpdateState.Error(context.getString(R.string.updater_check_failed))
                    false
                }
            }
        } catch (e: CancellationException) {
            _updateState.compareAndSet(UpdateState.Checking, UpdateState.Idle)
            throw e
        } catch (e: Exception) {
            Log.e("AppUpdater", "Update check failed", e)
            _updateState.value = UpdateState.Error(context.getString(R.string.updater_network_error))
            false
        } finally {
            checkMutex.unlock()
        }
    }

    suspend fun downloadAndInstallUpdate(apkUrl: String) = withContext(Dispatchers.IO) {
        if (!downloadMutex.tryLock()) return@withContext
        val installer = context.packageManager.packageInstaller
        var sessionId = -1
        var committed = false
        try {
            if (isInstallPending()) return@withContext
            if (_updateState.value is UpdateState.Error) clearFailedInstall()
            _updateState.value = UpdateState.Downloading(0)
            installPreferences.edit().remove("error").remove("result").apply()
            client.newCall(Request.Builder().url(apkUrl).build()).execute().use { response ->
                check(response.isSuccessful) { context.getString(R.string.updater_download_http, response.code) }
                val body = checkNotNull(response.body) { context.getString(R.string.updater_download_empty) }
                val length = body.contentLength()
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    setAppLabel(context.applicationInfo.loadLabel(context.packageManager))
                    setAppIcon(context.applicationInfo.loadIcon(context.packageManager).toBitmap(128, 128))
                    if (length > 0) setSize(length)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                    }
                }
                sessionId = installer.createSession(params)
                installer.openSession(sessionId).use { session ->
                    var copied = 0L
                    session.openWrite("base.apk", 0, length.takeIf { it > 0 } ?: -1).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(8 * 1024)
                            var lastProgress = 0
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val count = input.read(buffer)
                                if (count == -1) break
                                output.write(buffer, 0, count)
                                copied += count
                                val progress = if (length > 0) ((copied * 100) / length).toInt().coerceIn(0, 100) else 0
                                if (progress > lastProgress) {
                                    _updateState.value = UpdateState.Downloading(progress)
                                    lastProgress = progress
                                }
                            }
                        }
                        session.fsync(output)
                    }
                    check(copied > 0 && (length <= 0 || copied == length)) { context.getString(R.string.updater_download_incomplete) }
                    check(installPreferences.edit().putInt("session_id", sessionId)
                        .putLong("previous_version", getCurrentVersionCode()).remove("confirmation").remove("result").commit()) {
                        context.getString(R.string.updater_save_failed)
                    }
                    _updateState.value = UpdateState.ReadyToInstall
                    val callback = Intent(context, UpdateInstallReceiver::class.java).apply {
                        action = INSTALL_RESULT_ACTION
                        data = Uri.parse("honorebi-update://session/$sessionId")
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                    val result = PendingIntent.getBroadcast(context, sessionId, callback, flags)
                    session.commit(result.intentSender)
                    committed = true
                }
            }
        } catch (e: CancellationException) {
            if (!committed) _updateState.value = UpdateState.Idle
            throw e
        } catch (e: Exception) {
            Log.e("AppUpdater", "Update staging failed", e)
            setInstallError(context.getString(R.string.updater_prepare_failed, e.localizedMessage ?: context.getString(R.string.updater_unknown_error)))
        } finally {
            if (!committed && sessionId >= 0) {
                runCatching { installer.abandonSession(sessionId) }
                    .onFailure { Log.w("AppUpdater", "Failed to abandon session $sessionId", it) }
                if (installPreferences.getInt("session_id", -1) == sessionId) {
                    installPreferences.edit().remove("session_id").commit()
                }
            }
            downloadMutex.unlock()
        }
    }

    private fun restoreInstallState(): UpdateState {
        val sessionId = installPreferences.getInt("session_id", -1)
        if (sessionId >= 0 && getCurrentVersionCode() > installPreferences.getLong("previous_version", Long.MAX_VALUE)) {
            installPreferences.edit().remove("session_id").remove("confirmation").remove("error")
                .putString("result", "success").commit()
            return UpdateState.UpToDate
        }
        installPreferences.getString("error", null)?.let { return UpdateState.Error(it, installationFailure = true) }
        installPreferences.getString("confirmation", null)?.let {
            return try {
                UpdateState.AwaitingInstallConfirmation(Intent.parseUri(it, 0))
            } catch (e: Exception) {
                UpdateState.Error(
                    context.getString(R.string.updater_restore_failed),
                    installationFailure = true
                )
            }
        }
        if (sessionId >= 0) {
            if (context.packageManager.packageInstaller.getSessionInfo(sessionId) != null) return UpdateState.Installing
            // A missing session alone never establishes success. A late callback may still replace this error.
            val error = context.getString(R.string.updater_interrupted)
            installPreferences.edit().putString("error", error).commit()
            return UpdateState.Error(error, installationFailure = true)
        }
        return when (installPreferences.getString("result", null)) {
            "success" -> UpdateState.UpToDate
            "cancelled" -> UpdateState.Cancelled
            else -> UpdateState.Idle
        }
    }

    private fun isInstallPending(): Boolean {
        if (_updateState.value is UpdateState.Downloading) return true
        if (_updateState.value is UpdateState.Error) return false
        return installPreferences.getInt("session_id", -1) >= 0
    }

    private var lastConfirmationIntent: Intent? = null
    private var relaunchedSessionId: Int = -1
    private var awaitingInstallPermission = false

    /** Called only by the resumed activity, so a background download never steals the screen. */
    fun launchInstallConfirmation(activity: android.app.Activity) {
        val waiting = _updateState.value as? UpdateState.AwaitingInstallConfirmation ?: return
        val sessionId = installPreferences.getInt("session_id", -1)
        lastConfirmationIntent = waiting.intent
        awaitingInstallPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        try {
            activity.startActivity(waiting.intent)
            _updateState.value = UpdateState.Installing
            runCatching {
                context.sendBroadcast(
                    Intent("moe.huggy.tvtweaks.action.OTA_UPDATING")
                        .putExtra("package_name", context.packageName),
                )
            }
        } catch (e: Exception) {
            Log.e("AppUpdater", "Install confirmation failed", e)
            lastConfirmationIntent = null
            failConfirmation(sessionId, context.getString(R.string.updater_confirmation_open_failed))
        }
    }

    /**
     * If the user was sent to "Install unknown apps" settings and returned without the system
     * installer re-opening or reporting a result, re-surface the confirmation prompt.
     */
    fun onHostResumed() {
        if (_updateState.value !is UpdateState.Installing) return
        if (!awaitingInstallPermission ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls())) return
        val sessionId = installPreferences.getInt("session_id", -1)
        if (sessionId < 0 || sessionId == relaunchedSessionId) return
        val sessionStillOpen = runCatching {
            context.packageManager.packageInstaller.getSessionInfo(sessionId) != null
        }.getOrDefault(false)
        val intent = lastConfirmationIntent
        if (sessionStillOpen && intent != null) {
            awaitingInstallPermission = false
            relaunchedSessionId = sessionId
            _updateState.value = UpdateState.AwaitingInstallConfirmation(intent)
        }
    }

    internal fun handleInstallResult(intent: Intent) {
        if (intent.action != INSTALL_RESULT_ACTION) return
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (sessionId < 0 || sessionId != installPreferences.getInt("session_id", -1)) return
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmation = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirmation == null) {
                    failConfirmation(sessionId, context.getString(R.string.updater_confirmation_missing))
                    return
                }
                installPreferences.edit().putString("confirmation", confirmation.toUri(0)).commit()
                _updateState.value = UpdateState.AwaitingInstallConfirmation(confirmation)
            }
            else -> {
                installPreferences.edit().remove("session_id").remove("confirmation").remove("error").commit()
                when (status) {
                    PackageInstaller.STATUS_SUCCESS -> {
                        installPreferences.edit().putString("result", "success").commit()
                        _updateState.value = UpdateState.UpToDate
                    }
                    PackageInstaller.STATUS_FAILURE_ABORTED -> {
                        installPreferences.edit().putString("result", "cancelled").commit()
                        _updateState.value = UpdateState.Cancelled
                    }
                    else -> {
                        val reason = when (status) {
                            PackageInstaller.STATUS_FAILURE_STORAGE -> context.getString(R.string.updater_storage)
                            PackageInstaller.STATUS_FAILURE_CONFLICT -> context.getString(R.string.updater_conflict)
                            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> context.getString(R.string.updater_incompatible)
                            PackageInstaller.STATUS_FAILURE_INVALID -> context.getString(R.string.updater_invalid)
                            PackageInstaller.STATUS_FAILURE_BLOCKED -> context.getString(R.string.updater_blocked)
                            else -> context.getString(R.string.updater_android_failed)
                        }
                        Log.w("AppUpdater", "Install failed ($status): ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                        setInstallError(context.getString(R.string.updater_install_failed, reason, status))
                    }
                }
            }
        }
    }

    private fun failConfirmation(sessionId: Int, reason: String) {
        runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
        installPreferences.edit().remove("session_id").remove("confirmation").commit()
        setInstallError(context.getString(R.string.updater_confirmation_failed, reason))
    }

    private fun setInstallError(message: String) {
        installPreferences.edit().putString("error", message).remove("result").commit()
        _updateState.value = UpdateState.Error(message, installationFailure = true)
    }

    private fun clearFailedInstall() {
        val sessionId = installPreferences.getInt("session_id", -1)
        if (sessionId >= 0) runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
        installPreferences.edit().remove("session_id").remove("confirmation").commit()
    }

    private fun getCurrentVersionCode(): Long {
        return try {
            val pInfo: PackageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
        } catch (e: PackageManager.NameNotFoundException) {
            0
        }
    }

    fun resetState() {
        if (!isInstallPending()) {
            if (_updateState.value is UpdateState.Error) clearFailedInstall()
            installPreferences.edit().remove("error").remove("result").apply()
            _updateState.value = UpdateState.Idle
        }
    }

    fun dismissAutomaticUpdate(update: UpdateState.UpdateAvailable) {
        _updateState.compareAndSet(update, UpdateState.Idle)
    }

    private fun isAutoCheckInCooldown(receiveBetaUpdates: Boolean): Boolean {
        val lastCheckMs = installPreferences.getLong(KEY_LAST_CHECK_MS, 0L)
        if (lastCheckMs <= 0L) return false
        val lastBeta = installPreferences.getBoolean(KEY_LAST_CHECK_BETA, false)
        if (lastBeta != receiveBetaUpdates) return false
        val elapsedMs = nowMs() - lastCheckMs
        return elapsedMs in 0 until AUTO_CHECK_INTERVAL_MS
    }

    private fun recordSuccessfulCheck(receiveBetaUpdates: Boolean) {
        installPreferences.edit()
            .putLong(KEY_LAST_CHECK_MS, nowMs())
            .putBoolean(KEY_LAST_CHECK_BETA, receiveBetaUpdates)
            .apply()
    }

    internal companion object {
        const val INSTALL_RESULT_ACTION = "com.beeregg2001.komorebi.UPDATE_INSTALL_RESULT"
        private const val VERSION_JSON_URL = "https://raw.githubusercontent.com/makeding/Honorebi/main/version.json"
        internal const val AUTO_CHECK_INTERVAL_MS = 12L * 60 * 60 * 1000
        private const val KEY_LAST_CHECK_MS = "last_update_check_ms"
        private const val KEY_LAST_CHECK_BETA = "last_update_check_beta"
    }
}
