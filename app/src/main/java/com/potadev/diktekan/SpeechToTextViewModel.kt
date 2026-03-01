package com.potadev.diktekan

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.runanywhere.sdk.public.RunAnywhere
import com.runanywhere.sdk.public.events.EventBus
import com.runanywhere.sdk.public.events.EventCategory
import com.runanywhere.sdk.public.events.ModelEvent
import com.runanywhere.sdk.public.extensions.Models.DownloadState
import com.runanywhere.sdk.public.extensions.STT.STTOptions
import com.runanywhere.sdk.public.extensions.availableModels
import com.runanywhere.sdk.public.extensions.currentSTTModel
import com.runanywhere.sdk.public.extensions.currentSTTModelId
import com.runanywhere.sdk.public.extensions.downloadModel
import com.runanywhere.sdk.public.extensions.isModelDownloaded
import com.runanywhere.sdk.public.extensions.isSTTModelLoadedSync
import com.runanywhere.sdk.public.extensions.loadSTTModel
import com.runanywhere.sdk.public.extensions.transcribeStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import timber.log.Timber

enum class STTMode { BATCH, LIVE }
enum class RecordingState { IDLE, RECORDING, PROCESSING }

data class STTUiState(
    val mode: STTMode = STTMode.LIVE,
    val recordingState: RecordingState = RecordingState.IDLE,
    val transcription: String = "",
    val isModelLoaded: Boolean = false,
    val audioLevel: Float = 0f,
    val errorMessage: String? = null,
    val isProcessing: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadStatus: String = "",
    val selectedModelId: String? = null,
    val selectedModelName: String? = null,
    val availableModels: List<Pair<String, String>> = emptyList()
)

class SpeechToTextViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(STTUiState())
    val uiState: StateFlow<STTUiState> = _uiState.asStateFlow()

    private var audioCaptureService: AudioCaptureService? = null
    private var recordingJob: Job? = null
    private val audioBuffer = ByteArrayOutputStream()

    // Storage for the full audio of the current recording session
    private val fullSessionAudioBuffer = ByteArrayOutputStream()

    // Simpan appContext untuk cek filesystem secara manual
    private var appContext: Context? = null

    /**
     * Cek apakah folder hasil extract model ada di disk.
     * isModelDownloaded() dari SDK hanya cek in-memory JNI registry yang hilang saat app restart.
     * Folder yang diharapkan: {filesDir}/runanywhere/models/stt/{extractedFolderName}
     */
    private fun isModelOnDisk(modelId: String): Boolean {
        val ctx = appContext ?: return false
        // Mapping model ID ke nama folder hasil extract dari tar.gz
        val extractedFolderName = when (modelId) {
            "sherpa-onnx-whisper-tiny.en" -> "sherpa-onnx-whisper-tiny.en"
            "whisper-small" -> "sherpa-onnx-whisper-small"
            else -> modelId
        }
        val modelDir = ctx.filesDir.resolve("runanywhere/models/stt/$extractedFolderName")
        val exists = modelDir.exists() && modelDir.isDirectory
        Timber.d("isModelOnDisk($modelId) → path=${modelDir.absolutePath}, exists=$exists")
        return exists
    }

    private suspend fun checkInitialModelState() {
        if (RunAnywhere.isSTTModelLoadedSync) {
            val currentModel = RunAnywhere.currentSTTModel()
            val modelId = RunAnywhere.currentSTTModelId
            val displayName = currentModel?.name ?: modelId
            _uiState.update {
                it.copy(
                    isModelLoaded = true,
                    selectedModelId = modelId,
                    selectedModelName = displayName,
                )
            }
            Timber.i("STT model already loaded: $displayName")
        }
    }

    fun initialize(context: Context) {
        if (audioCaptureService != null) return // Already initialized
        appContext = context.applicationContext
        audioCaptureService = AudioCaptureService(context)
        viewModelScope.launch {
            try {
                val models = com.runanywhere.sdk.public.RunAnywhere.availableModels()
                _uiState.update { state -> state.copy(availableModels = models.map { Pair(it.id, it.name) }) }
            } catch (e: Exception) {
                Timber.e(e, "Failed to load models list")
            }

            checkInitialModelState()
            
            EventBus.events.collect { event ->
                if (event is ModelEvent && event.category == EventCategory.STT) {
                    when (event.eventType) {
                        ModelEvent.ModelEventType.LOADED -> _uiState.update { it.copy(isModelLoaded = true, isProcessing = false) }
                        ModelEvent.ModelEventType.DOWNLOAD_STARTED -> _uiState.update { it.copy(isProcessing = true, errorMessage = null) }
                        ModelEvent.ModelEventType.DOWNLOAD_COMPLETED -> _uiState.update { it.copy(isProcessing = false) }
                        ModelEvent.ModelEventType.DOWNLOAD_FAILED -> _uiState.update { it.copy(errorMessage = "Download failed: ${event.error}", isProcessing = false) }
                        else -> {}
                    }
                }
            }
        }
    }

    fun loadModel(modelIdToLoad: String = "sherpa-onnx-whisper-tiny.en", modelNameToLoad: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, errorMessage = null, downloadStatus = "Checking model...", downloadProgress = 0f) }
            try {
                // Gunakan filesystem check (bukan isModelDownloaded yang pakai in-memory registry)
                val isOnDisk = isModelOnDisk(modelIdToLoad)
                Timber.d("loadModel() → isOnDisk=[$isOnDisk], isSTTLoadedSync=[${RunAnywhere.isSTTModelLoadedSync}]")

                if (RunAnywhere.isSTTModelLoadedSync && RunAnywhere.currentSTTModelId == modelIdToLoad) {
                    _uiState.update { it.copy(isModelLoaded = true, isProcessing = false, selectedModelId = modelIdToLoad, selectedModelName = modelNameToLoad ?: modelIdToLoad) }
                    return@launch
                }

                if (!RunAnywhere.isModelDownloaded(modelIdToLoad) && !isOnDisk) {
                    Timber.d("Model not found on disk, starting download...")
                    _uiState.update { it.copy(downloadStatus = "Downloading model...") }
                    var hasSuccessfullyDownloaded = false
                    RunAnywhere.downloadModel(modelIdToLoad).collect { progress ->
                        when(progress.state) {
                            DownloadState.DOWNLOADING -> {
                                _uiState.update { it.copy(downloadProgress = progress.progress, downloadStatus = "Downloading model...") }
                            }
                            DownloadState.EXTRACTING -> {
                                _uiState.update { it.copy(downloadStatus = "Extracting model...") }
                            }
                            DownloadState.COMPLETED -> {
                                hasSuccessfullyDownloaded = true
                            }
                            DownloadState.ERROR -> {
                                _uiState.update { it.copy(errorMessage = "Failed to download model: ${progress.error}", isProcessing = false) }
                            }
                            DownloadState.PENDING -> {
                                _uiState.update { it.copy(downloadStatus = "Pending...") }
                            }
                            DownloadState.CANCELLED -> {
                                _uiState.update { it.copy(errorMessage = "Download cancelled", isProcessing = false) }
                            }
                        }
                    }
                    if (!hasSuccessfullyDownloaded) return@launch
                }
                
                _uiState.update { it.copy(downloadStatus = "Loading model...") }
                RunAnywhere.loadSTTModel(modelIdToLoad)
                _uiState.update { it.copy(isModelLoaded = true, isProcessing = false, downloadStatus = "", selectedModelId = modelIdToLoad, selectedModelName = modelNameToLoad ?: modelIdToLoad) }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "Failed to load model: ${e.message}", isProcessing = false) }
            }
        }
    }

    fun toggleRecording() {
        when (_uiState.value.recordingState) {
            RecordingState.IDLE -> startRecording()
            RecordingState.RECORDING -> stopRecording()
            RecordingState.PROCESSING -> {}
        }
    }

    private fun startRecording() {
        if (!_uiState.value.isModelLoaded) {
            _uiState.update { it.copy(errorMessage = "Model not loaded") }
            return
        }

        _uiState.update { it.copy(recordingState = RecordingState.RECORDING, transcription = "", errorMessage = null) }
        audioBuffer.reset()
        fullSessionAudioBuffer.reset()

        val audioCapture = audioCaptureService ?: return

        recordingJob = viewModelScope.launch {
            try {
                val chunkBuffer = ByteArrayOutputStream()
                var lastTranscription = ""

                audioCapture.startCapture().collect { audioData ->
                    val rawRms = audioCapture.calculateRMS(audioData)
                    // Normalize RMS (max value for 16-bit PCM is 32768, normal speech is much lower)
                    // We'll normalize against 10000 to be more sensitive
                    val normalizedRms = (rawRms / 10000f).coerceIn(0f, 1f)
                    
                    _uiState.update { it.copy(audioLevel = normalizedRms) }

                    chunkBuffer.write(audioData)
                    fullSessionAudioBuffer.write(audioData)
                    
                    // Transcribe every 1 second (16000 samples * 2 bytes = 32000 bytes)
                    if (chunkBuffer.size() >= 32000) {
                        val chunkData = chunkBuffer.toByteArray()
                        chunkBuffer.reset()

                        withContext(Dispatchers.IO) {
                            try {
                                val options = STTOptions(language = "id") // Defaulting to id based on previous tasks or keep it configurable
                                val result = RunAnywhere.transcribeStream(
                                    audioData = chunkData,
                                    options = options
                                ) { partial ->
                                    if (partial.transcript.isNotBlank()) {
                                        val newText = lastTranscription + " " + partial.transcript
                                        viewModelScope.launch(Dispatchers.Main) {
                                            _uiState.update { state -> state.copy(transcription = newText.trim()) }
                                        }
                                    }
                                }
                                lastTranscription = (lastTranscription + " " + result.text).trim()
                                withContext(Dispatchers.Main) {
                                    _uiState.update { state -> state.copy(transcription = lastTranscription) }
                                }
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Timber.e(e)
                            }
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.message, recordingState = RecordingState.IDLE) }
            }
        }
    }

    private fun stopRecording() {
        audioCaptureService?.stopCapture()
        recordingJob?.cancel()
        recordingJob = null
        
        saveRecordingData()
        
        _uiState.update { it.copy(recordingState = RecordingState.IDLE, audioLevel = 0f) }
    }
    
    private fun saveRecordingData() {
        val transcript = _uiState.value.transcription
        val rawAudio = fullSessionAudioBuffer.toByteArray()
        val context = appContext
        
        if (transcript.isBlank() || rawAudio.isEmpty() || context == null) return
        
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val timestamp = System.currentTimeMillis()
                val historyDir = java.io.File(context.filesDir, "history")
                if (!historyDir.exists()) {
                    historyDir.mkdirs()
                }
                
                // Save text
                val textFile = java.io.File(historyDir, "$timestamp.txt")
                textFile.writeText(transcript)
                
                // Save audio as WAV
                val wavFile = java.io.File(historyDir, "$timestamp.wav")
                val wavData = WavAudioUtil.convertPcmToWav(rawAudio)
                wavFile.writeBytes(wavData)
                
                Timber.d("Saved recording: $timestamp")
            } catch (e: Exception) {
                Timber.e(e, "Failed to save recording")
            }
        }
    }

    fun cleanup() {
        stopRecording()
        audioCaptureService?.release()
    }

    override fun onCleared() {
        super.onCleared()
        cleanup()
    }
}
