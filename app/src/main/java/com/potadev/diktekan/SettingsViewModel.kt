package com.potadev.diktekan

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.runanywhere.sdk.public.RunAnywhere
import com.runanywhere.sdk.public.events.EventBus
import com.runanywhere.sdk.public.events.EventCategory
import com.runanywhere.sdk.public.events.ModelEvent
import com.runanywhere.sdk.public.extensions.Models.DownloadState
import com.runanywhere.sdk.public.extensions.availableModels
import com.runanywhere.sdk.public.extensions.downloadModel
import com.runanywhere.sdk.public.extensions.isModelDownloaded
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

data class ModelItemState(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val isDownloaded: Boolean,
    val downloadProgress: Float = 0f,
    val isDownloading: Boolean = false,
    val statusText: String = ""
)

data class SettingsUiState(
    val models: List<ModelItemState> = emptyList(),
    val isLoading: Boolean = false
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            loadModels()
            
            EventBus.events.collect { event ->
                if (event is ModelEvent && event.category == EventCategory.STT) {
                    when (event.eventType) {
                        ModelEvent.ModelEventType.DOWNLOAD_COMPLETED -> loadModels()
                        ModelEvent.ModelEventType.DOWNLOAD_FAILED -> {
                            updateModelStatus(event.modelId, isDownloading = false, progress = 0f, status = "Failed")
                        }
                        else -> {}
                    }
                }
            }
        }
    }

    private fun isModelOnDisk(modelId: String): Boolean {
        val ctx = getApplication<Application>()
        val extractedFolderName = when (modelId) {
            "sherpa-onnx-whisper-tiny.en" -> "sherpa-onnx-whisper-tiny.en"
            "whisper-small" -> "sherpa-onnx-whisper-small"
            else -> modelId
        }
        val modelDir = ctx.filesDir.resolve("runanywhere/models/stt/$extractedFolderName")
        return modelDir.exists() && modelDir.isDirectory
    }

    fun loadModels() {
        viewModelScope.launch {
            try {
                val availableModels = RunAnywhere.availableModels()
                val items = availableModels.map { model ->
                    val isDownloaded = RunAnywhere.isModelDownloaded(model.id) || isModelOnDisk(model.id)
                    // Handling size correctly using downloadSize
                    val sz = try {
                        val field = model.javaClass.getDeclaredField("downloadSize")
                        field.isAccessible = true
                        (field.get(model) as? Number)?.toLong() ?: 0L
                    } catch (e: Exception) {
                        0L // fallback if reflection fails
                    }
                    
                    ModelItemState(
                        id = model.id,
                        name = model.name,
                        sizeBytes = sz,
                        isDownloaded = isDownloaded
                    )
                }
                _uiState.update { it.copy(models = items) }
            } catch (e: Exception) {
                Timber.e(e, "Failed to load models list")
            }
        }
    }

    fun downloadModel(modelId: String) {
        viewModelScope.launch {
            updateModelStatus(modelId, isDownloading = true, progress = 0f, status = "Connecting...")
            
            RunAnywhere.downloadModel(modelId).collect { progress ->
                when (progress.state) {
                    DownloadState.DOWNLOADING -> {
                        updateModelStatus(modelId, isDownloading = true, progress = progress.progress, status = "Downloading...")
                    }
                    DownloadState.EXTRACTING -> {
                        updateModelStatus(modelId, isDownloading = true, progress = 1f, status = "Extracting...")
                    }
                    DownloadState.COMPLETED -> {
                        loadModels()
                    }
                    DownloadState.ERROR -> {
                        updateModelStatus(modelId, isDownloading = false, progress = 0f, status = "Failed")
                        Timber.e("Download failed: ${progress.error}")
                    }
                    DownloadState.CANCELLED -> {
                        updateModelStatus(modelId, isDownloading = false, progress = 0f, status = "")
                    }
                    else -> {}
                }
            }
        }
    }

    fun deleteModel(modelId: String) {
        // SDK doesn't expose a delete API yet usually we delete the file folder manually
        val ctx = getApplication<Application>()
        val extractedFolderName = when (modelId) {
            "sherpa-onnx-whisper-tiny.en" -> "sherpa-onnx-whisper-tiny.en"
            "whisper-small" -> "sherpa-onnx-whisper-small"
            else -> modelId
        }
        val modelDir = ctx.filesDir.resolve("runanywhere/models/stt/$extractedFolderName")
        val zipDir = ctx.filesDir.resolve("runanywhere/models/stt/$modelId.tar.gz")
        
        if (modelDir.exists()) modelDir.deleteRecursively()
        if (zipDir.exists()) zipDir.delete()
        
        loadModels()
    }

    private fun updateModelStatus(modelId: String?, isDownloading: Boolean, progress: Float, status: String) {
        if (modelId == null) return
        _uiState.update { state ->
            val updatedModels = state.models.map {
                if (it.id == modelId) {
                    it.copy(isDownloading = isDownloading, downloadProgress = progress, statusText = status)
                } else it
            }
            state.copy(models = updatedModels)
        }
    }
}
