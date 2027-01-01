package moe.huggy.honorebi.data.honolink

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.util.Log
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.util.UpdateInstallReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

sealed class HonoLinkInstallState {
    object Idle : HonoLinkInstallState()
    object Resolving : HonoLinkInstallState()
    data class Downloading(val progress: Int, val version: String) : HonoLinkInstallState()
    object Preparing : HonoLinkInstallState()
    data class AwaitingConfirmation(val intent: Intent) : HonoLinkInstallState()
    object Installing : HonoLinkInstallState()
    object Cancelled : HonoLinkInstallState()
    data class Error(val message: String) : HonoLinkInstallState()
}

internal data class HonoLinkReleaseAsset(
    val version: String,
    val apkUrl: String,
    val size: Long,
    val sha256: String?,
)

@Singleton
class HonoLinkInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("access") private val client: OkHttpClient = OkHttpClient(),
) {
    private var latestReleaseUrl = LATEST_RELEASE_URL
    private var supportedAbis: () -> List<String> = { Build.SUPPORTED_ABIS.toList() }

    internal constructor(
        context: Context,
        latestReleaseUrl: String,
        client: OkHttpClient = OkHttpClient(),
        supportedAbis: () -> List<String> = { Build.SUPPORTED_ABIS.toList() },
    ) : this(context, client) {
        this.latestReleaseUrl = latestReleaseUrl
        this.supportedAbis = supportedAbis
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val installMutex = Mutex()
    private val _state = MutableStateFlow<HonoLinkInstallState>(HonoLinkInstallState.Idle)
    val state: StateFlow<HonoLinkInstallState> = _state.asStateFlow()

    @Volatile private var activeSessionId: Int = -1
    @Volatile private var lastConfirmationIntent: Intent? = null
    @Volatile private var relaunchedSessionId: Int = -1
    @Volatile private var awaitingInstallPermission: Boolean = false

    fun startInstall() {
        scope.launch { downloadAndInstall() }
    }

    suspend fun downloadAndInstall() = withContext(Dispatchers.IO) {
        if (!installMutex.tryLock()) return@withContext
        val installer = context.packageManager.packageInstaller
        var sessionId = -1
        var committed = false
        try {
            if (isInstallPending()) return@withContext
            clearStaleSession()
            _state.value = HonoLinkInstallState.Resolving
            val asset = fetchLatestRelease()
            _state.value = HonoLinkInstallState.Downloading(0, asset.version)

            client.newCall(Request.Builder().url(asset.apkUrl).build()).execute().use { response ->
                check(response.isSuccessful) {
                    context.getString(R.string.updater_download_http, response.code)
                }
                val body = checkNotNull(response.body) {
                    context.getString(R.string.updater_download_empty)
                }
                val contentLength = body.contentLength()
                val expectedSize = contentLength.takeIf { it > 0 } ?: asset.size.takeIf { it > 0 } ?: -1L
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(HonoLinkPlugin.PACKAGE)
                    setAppLabel("HonoLink")
                    if (expectedSize > 0) setSize(expectedSize)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                    }
                }
                sessionId = installer.createSession(params)
                installer.openSession(sessionId).use { session ->
                    val digest = if (asset.sha256 != null) MessageDigest.getInstance("SHA-256") else null
                    var copied = 0L
                    session.openWrite("base.apk", 0, expectedSize).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(8 * 1024)
                            var lastProgress = 0
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val count = input.read(buffer)
                                if (count == -1) break
                                output.write(buffer, 0, count)
                                digest?.update(buffer, 0, count)
                                copied += count
                                val progress = if (expectedSize > 0) {
                                    ((copied * 100) / expectedSize).toInt().coerceIn(0, 100)
                                } else {
                                    0
                                }
                                if (progress > lastProgress) {
                                    _state.value = HonoLinkInstallState.Downloading(progress, asset.version)
                                    lastProgress = progress
                                }
                            }
                        }
                        session.fsync(output)
                    }
                    check(copied > 0 && (contentLength <= 0 || copied == contentLength)) {
                        context.getString(R.string.updater_download_incomplete)
                    }
                    if (digest != null && asset.sha256 != null) {
                        val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                        check(actual.equals(asset.sha256, ignoreCase = true)) {
                            context.getString(R.string.honolink_plugin_digest_mismatch)
                        }
                    }

                    activeSessionId = sessionId
                    lastConfirmationIntent = null
                    relaunchedSessionId = -1
                    awaitingInstallPermission = false
                    _state.value = HonoLinkInstallState.Preparing

                    val callback = Intent(context, UpdateInstallReceiver::class.java).apply {
                        action = INSTALL_RESULT_ACTION
                        data = Uri.parse("honorebi-honolink://session/$sessionId")
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                    val result = PendingIntent.getBroadcast(context, sessionId, callback, flags)
                    session.commit(result.intentSender)
                    committed = true
                }
            }
        } catch (e: CancellationException) {
            if (!committed) _state.value = HonoLinkInstallState.Idle
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "HonoLink plugin install failed", e)
            val reason = e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.updater_unknown_error)
            _state.value = HonoLinkInstallState.Error(reason)
        } finally {
            if (!committed && sessionId >= 0) {
                runCatching { installer.abandonSession(sessionId) }
                    .onFailure { Log.w(TAG, "Failed to abandon session $sessionId", it) }
                if (activeSessionId == sessionId) activeSessionId = -1
            }
            installMutex.unlock()
        }
    }

    private fun fetchLatestRelease(): HonoLinkReleaseAsset {
        val request = Request.Builder()
            .url(latestReleaseUrl)
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) {
                context.getString(R.string.updater_download_http, response.code)
            }
            val body = response.body?.string()
                ?: error(context.getString(R.string.updater_check_failed))
            return parseReleaseAsset(JSONObject(body), supportedAbis())
                ?: error(context.getString(R.string.honolink_plugin_release_not_found))
        }
    }

    fun launchInstallConfirmation(activity: Activity) {
        val waiting = _state.value as? HonoLinkInstallState.AwaitingConfirmation ?: return
        val sessionId = activeSessionId
        lastConfirmationIntent = waiting.intent
        awaitingInstallPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        try {
            activity.startActivity(waiting.intent)
            _state.value = HonoLinkInstallState.Installing
        } catch (e: Exception) {
            Log.e(TAG, "Install confirmation failed", e)
            lastConfirmationIntent = null
            failConfirmation(sessionId, context.getString(R.string.updater_confirmation_open_failed))
        }
    }

    fun onHostResumed() {
        if (_state.value !is HonoLinkInstallState.Installing) return
        if (!awaitingInstallPermission ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls())
        ) return
        val sessionId = activeSessionId
        if (sessionId < 0 || sessionId == relaunchedSessionId) return
        val sessionStillOpen = runCatching {
            context.packageManager.packageInstaller.getSessionInfo(sessionId) != null
        }.getOrDefault(false)
        val intent = lastConfirmationIntent
        if (sessionStillOpen && intent != null) {
            awaitingInstallPermission = false
            relaunchedSessionId = sessionId
            _state.value = HonoLinkInstallState.AwaitingConfirmation(intent)
        }
    }

    internal fun handleInstallResult(intent: Intent) {
        if (intent.action != INSTALL_RESULT_ACTION) return
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (sessionId < 0 || sessionId != activeSessionId) return
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmation = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirmation == null) {
                    failConfirmation(sessionId, context.getString(R.string.updater_confirmation_missing))
                    return
                }
                _state.value = HonoLinkInstallState.AwaitingConfirmation(confirmation)
            }
            else -> {
                activeSessionId = -1
                lastConfirmationIntent = null
                awaitingInstallPermission = false
                when (status) {
                    PackageInstaller.STATUS_SUCCESS -> {
                        HonoLinkPlugin.refresh()
                        _state.value = HonoLinkInstallState.Idle
                    }
                    PackageInstaller.STATUS_FAILURE_ABORTED -> {
                        _state.value = HonoLinkInstallState.Cancelled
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
                        Log.w(TAG, "Install failed ($status): ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                        _state.value = HonoLinkInstallState.Error(
                            context.getString(R.string.updater_install_failed, reason, status),
                        )
                    }
                }
            }
        }
    }

    fun reset() {
        if (!isInstallPending()) {
            _state.value = HonoLinkInstallState.Idle
        }
    }

    private fun isInstallPending(): Boolean = when (_state.value) {
        HonoLinkInstallState.Resolving,
        is HonoLinkInstallState.Downloading,
        HonoLinkInstallState.Preparing,
        is HonoLinkInstallState.AwaitingConfirmation,
        HonoLinkInstallState.Installing -> true
        else -> false
    }

    private fun clearStaleSession() {
        val sessionId = activeSessionId
        if (sessionId >= 0) {
            runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
            activeSessionId = -1
        }
        lastConfirmationIntent = null
        awaitingInstallPermission = false
    }

    private fun failConfirmation(sessionId: Int, reason: String) {
        if (sessionId >= 0) runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
        activeSessionId = -1
        lastConfirmationIntent = null
        awaitingInstallPermission = false
        _state.value = HonoLinkInstallState.Error(
            context.getString(R.string.updater_confirmation_failed, reason),
        )
    }

    internal companion object {
        private const val TAG = "HonoLinkInstaller"
        const val INSTALL_RESULT_ACTION = "com.beeregg2001.komorebi.HONOLINK_INSTALL_RESULT"
        private const val LATEST_RELEASE_URL = "https://api.github.com/repos/honolink/HonoLink-Android/releases/latest"
        private val KNOWN_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

        internal fun parseReleaseAsset(
            release: JSONObject,
            supportedAbis: List<String>,
        ): HonoLinkReleaseAsset? {
            val version = release.optString("tag_name").ifBlank { release.optString("name") }
            val assets = release.optJSONArray("assets") ?: return null
            val apkAssets = buildList {
                for (index in 0 until assets.length()) {
                    val item = assets.optJSONObject(index) ?: continue
                    val name = item.optString("name")
                    val url = item.optString("browser_download_url")
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                        add(item)
                    }
                }
            }
            if (apkAssets.isEmpty()) return null

            val chosen = selectApkAsset(apkAssets, supportedAbis)
            val digest = chosen.optString("digest")
                .takeIf { it.startsWith("sha256:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.takeIf { it.length == 64 }
            return HonoLinkReleaseAsset(
                version = version,
                apkUrl = chosen.getString("browser_download_url"),
                size = chosen.optLong("size", -1L),
                sha256 = digest,
            )
        }

        private fun selectApkAsset(assets: List<JSONObject>, supportedAbis: List<String>): JSONObject {
            if (assets.size == 1) return assets.first()
            for (abi in supportedAbis) {
                assets.firstOrNull { it.optString("name").contains(abi, ignoreCase = true) }?.let { return it }
            }
            assets.firstOrNull { asset ->
                val name = asset.optString("name")
                KNOWN_ABIS.none { abi -> name.contains(abi, ignoreCase = true) }
            }?.let { return it }
            return assets.first()
        }
    }
}
