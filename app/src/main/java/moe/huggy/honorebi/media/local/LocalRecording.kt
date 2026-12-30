package moe.huggy.honorebi.media.local

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import com.beeregg2001.komorebi.util.mmts.B60DataBroadcastingCallback
import com.beeregg2001.komorebi.util.mmts.B60EventInfo
import com.beeregg2001.komorebi.util.mmts.TlvTrackInfo
import com.beeregg2001.komorebi.util.mmts.TlvTrackKind
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

private val mmtsTypes = setOf("application/x-arib-mmts", "application/x-arib-tlv", "video/x-mmts", "video/x-tlv")

internal fun isLocalRecording(name: String, mimeType: String?): Boolean =
    name.endsWith(".mmts", ignoreCase = true) || name.endsWith(".tlv", ignoreCase = true) ||
        mimeType in mmtsTypes && '.' !in name

/** A transient Android read grant, never a server recording id or a history entry. */
class LocalRecording internal constructor(
    val uri: Uri,
    val name: String,
    val isOfflineHls: Boolean = false,
    val offlineProgram: com.beeregg2001.komorebi.data.model.RecordedProgram? = null,
) {
    private val current = MutableStateFlow<B60EventInfo?>(null)
    val program = current.asStateFlow()

    internal val events = EventReader(current)
}

/** The demuxer can deliver EIT before the first MPT or interleave several services. */
internal class EventReader(private val current: MutableStateFlow<B60EventInfo?>) : B60DataBroadcastingCallback {
    private val present = mutableMapOf<Long, B60EventInfo>()
    private var videoContext: Long? = null

    fun tracksChanged(tracks: List<TlvTrackInfo>) {
        val context = tracks.firstOrNull { it.kind == TlvTrackKind.VIDEO }?.contextId ?: return
        if (videoContext != context) {
            videoContext = context
            current.value = present[context]
        }
    }

    override fun onEventInfo(event: B60EventInfo) {
        if (event.tableId != 0x8b || !event.currentNext || event.sectionNumber != 0) return
        present[event.contextId] = event
        if (videoContext == event.contextId) current.value = event
    }
}

internal suspend fun resolveLocalRecording(context: Context, uri: Uri, mimeType: String?): LocalRecording? =
    withContext(Dispatchers.IO) {
        val name = try {
            when (uri.scheme) {
                "content" -> {
                    val authority = uri.authority ?: return@withContext null
                    if (context.packageManager.resolveContentProvider(authority, 0)?.applicationInfo?.uid ==
                        context.applicationInfo.uid) return@withContext null
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                        ?: uri.lastPathSegment
                }
                "file" -> {
                    val file = File(uri.path ?: return@withContext null).canonicalFile
                    if (Environment.getExternalStorageState(file) !in
                        setOf(Environment.MEDIA_MOUNTED, Environment.MEDIA_MOUNTED_READ_ONLY)) return@withContext null
                    file.name
                }
                else -> return@withContext null
            }
        } catch (_: SecurityException) {
            return@withContext null
        } catch (_: IOException) {
            return@withContext null
        } catch (_: IllegalArgumentException) {
            return@withContext null
        }
        if (name.isNullOrBlank() || !isLocalRecording(name, mimeType)) return@withContext null
        LocalRecording(uri, name)
    }
