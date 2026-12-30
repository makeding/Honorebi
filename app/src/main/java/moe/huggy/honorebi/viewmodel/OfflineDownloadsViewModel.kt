package moe.huggy.honorebi.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.repository.RecordProvider
import com.google.gson.Gson
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.huggy.honorebi.data.offline.OfflineDownloadManager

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

    fun program(json: String): RecordedProgram = gson.fromJson(json, RecordedProgram::class.java)
}
