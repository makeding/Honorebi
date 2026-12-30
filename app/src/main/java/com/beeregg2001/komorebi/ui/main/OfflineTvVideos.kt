package com.beeregg2001.komorebi.ui.main

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.tv.material3.Button
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.util.SharedGson
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import moe.huggy.honorebi.data.offline.OfflineDownloadManager
import moe.huggy.honorebi.data.offline.OfflineDownload
import moe.huggy.honorebi.data.offline.OfflineGenerationStore
import moe.huggy.honorebi.media.local.LocalRecording
import moe.huggy.honorebi.ui.input.RemoteDialog

@EntryPoint
@InstallIn(SingletonComponent::class)
interface OfflineTvEntryPoint { fun offlineDownloads(): OfflineDownloadManager }

@Composable
@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
internal fun OfflineTvVideos(items: List<Pair<OfflineDownload, RecordedProgram>>, onDismiss: () -> Unit, onPlay: (LocalRecording) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    RemoteDialog(onDismissRequest = onDismiss) {
        Surface {
            LazyColumn(Modifier.width(500.dp).heightIn(max = 550.dp).padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.first.id }) { (item, program) ->
                    Button(onClick = {
                        val playlist = OfflineGenerationStore(context).directory(item.generation).resolve("playlist.m3u8")
                        onPlay(LocalRecording(Uri.fromFile(playlist), item.title, isOfflineHls = true, offlineProgram = program))
                    }, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val thumbnail = OfflineGenerationStore(context).directory(item.generation).resolve("thumbnail.webp")
                            if (thumbnail.isFile) AsyncImage(thumbnail, null, Modifier.size(112.dp, 63.dp), contentScale = ContentScale.Crop)
                            Text(item.title)
                        }
                    }
                }
            }
        }
    }
}

internal fun offlineProgram(item: OfflineDownload): RecordedProgram? =
    runCatching { SharedGson.instance.fromJson(item.programJson, RecordedProgram::class.java) }.getOrNull()
