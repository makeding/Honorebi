package moe.huggy.honorebi.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.repository.RecordProvider
import com.beeregg2001.komorebi.ui.components.isRecordingInProgress
import com.google.gson.Gson
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.huggy.honorebi.data.offline.OfflineDownloadManager
import moe.huggy.honorebi.data.offline.OfflineDownloadState

@HiltViewModel
class OfflineDownloadsViewModel @Inject constructor(
    val manager: OfflineDownloadManager,
    private val recordings: RecordProvider,
    private val gson: Gson,
) : ViewModel() {
    private val mutableError = MutableStateFlow<String?>(null)
    val error = mutableError.asStateFlow()

    fun dismissError() { mutableError.value = null }
    fun showError(message: String) { mutableError.value = message }

    fun start(server: String, profile: String, program: RecordedProgram, quality: String, approved: Boolean) {
        viewModelScope.launch {
            try {
                val full = recordings.getRecordedProgram(program.id).getOrThrow()
                val hash = requireNotNull(full.recordedVideo.fileHash) { "Recording file hash is unavailable" }
                manager.enqueue(server, profile, full.id, hash, quality, full.title, gson.toJson(full), approved)
            } catch (error: Exception) {
                mutableError.value = error.message ?: error.toString()
            }
        }
    }

    fun startSeries(server: String, profile: String, seriesId: Int, quality: String, approved: Boolean) {
        viewModelScope.launch {
            try {
                val normalizedServer = server.trimEnd('/')
                val programs = mutableListOf<RecordedProgram>()
                var page = 1
                while (true) {
                    val response = recordings.getRecordedProgramsBySeries(seriesId, page, "asc")
                    programs.addAll(response.recordedPrograms)
                    if (response.recordedPrograms.isEmpty() || programs.size >= response.total) break
                    page++
                }
                val existing = manager.store.items.value
                val targets = programs.filter { program ->
                    !program.isRecordingInProgress() &&
                        OfflineDownloadManager.canEnqueue(existing, normalizedServer, profile, program.id) &&
                        existing.none {
                            it.server == normalizedServer &&
                                it.profile == profile &&
                                it.videoId == program.id &&
                                it.state == OfflineDownloadState.COMPLETED
                        }
                }
                for (program in targets) {
                    val full = if (!program.recordedVideo.fileHash.isNullOrBlank()) program
                        else recordings.getRecordedProgram(program.id).getOrThrow()
                    val hash = full.recordedVideo.fileHash ?: continue
                    if (OfflineDownloadManager.canEnqueue(manager.store.items.value, normalizedServer, profile, full.id)) {
                        manager.enqueue(server, profile, full.id, hash, quality, full.title, gson.toJson(full), approved)
                    }
                }
            } catch (error: Exception) {
                mutableError.value = error.message ?: error.toString()
            }
        }
    }

    fun program(json: String): RecordedProgram = gson.fromJson(json, RecordedProgram::class.java)
}
