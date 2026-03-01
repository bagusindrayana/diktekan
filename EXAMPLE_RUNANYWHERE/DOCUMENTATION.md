# Best Practices
Source: https://docs.runanywhere.ai/kotlin/best-practices

Recommendations for optimal SDK usage

## Memory Management

<Tip>
  On-device AI models are memory-intensive. Proper memory management is critical for app stability.
</Tip>

### Load Only What You Need

```kotlin theme={null}
// ❌ Don't load multiple large models
RunAnywhere.loadLLMModel("model-3b")
RunAnywhere.loadSTTModel("whisper-large")

// ✅ Load one LLM at a time, use smaller models
RunAnywhere.loadLLMModel("model-0.5b")
```

### Unload When Not Needed

```kotlin theme={null}
// Unload models when switching tasks or backgrounding
override fun onStop() {
    super.onStop()
    lifecycleScope.launch {
        RunAnywhere.unloadLLMModel()
        RunAnywhere.unloadSTTModel()
    }
}
```

### Monitor Memory Before Loading

```kotlin theme={null}
val modelInfo = RunAnywhere.model(modelId)
val requiredMemory = modelInfo?.downloadSize ?: 0

val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
val memoryInfo = ActivityManager.MemoryInfo()
activityManager.getMemoryInfo(memoryInfo)

if (memoryInfo.availMem < requiredMemory * 1.5) {
    showWarning("Low memory - performance may be affected")
}
```

## Performance Optimization

### Use Quantized Models

| Model Type | Size     | Performance | Quality    |
| ---------- | -------- | ----------- | ---------- |
| Q8 (8-bit) | Larger   | Slower      | Best       |
| Q4 (4-bit) | Smaller  | Faster      | Good       |
| Q2 (2-bit) | Smallest | Fastest     | Acceptable |

```kotlin theme={null}
// ✅ Use Q4 models for mobile devices
val model = RunAnywhere.registerModel(
    name = "Qwen 0.5B Q4",
    url = "...qwen2.5-0.5b-instruct-q4_0.gguf",
    framework = InferenceFramework.LLAMA_CPP
)
```

### Use Streaming for Better UX

```kotlin theme={null}
// ✅ Stream tokens for perceived faster responses
RunAnywhere.generateStream(prompt)
    .collect { token ->
        textView.append(token)
    }

// ❌ Waiting for full response feels slow
val result = RunAnywhere.generate(prompt)
textView.text = result.text
```

### Set Appropriate Token Limits

```kotlin theme={null}
// ✅ Match maxTokens to your use case
val shortAnswer = LLMGenerationOptions(maxTokens = 50)   // Quick Q&A
val mediumAnswer = LLMGenerationOptions(maxTokens = 200) // General chat
val longForm = LLMGenerationOptions(maxTokens = 500)     // Stories/articles
```

## App Lifecycle

### Handle Background/Foreground

```kotlin theme={null}
class MyApplication : Application(), LifecycleEventObserver {

    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        RunAnywhere.initialize(environment = SDKEnvironment.PRODUCTION)
    }

    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
        when (event) {
            Lifecycle.Event.ON_STOP -> {
                // App backgrounded - release resources
                CoroutineScope(Dispatchers.Main).launch {
                    RunAnywhere.stopVoiceSession()
                    RunAnywhere.cleanup()
                }
            }
            Lifecycle.Event.ON_START -> {
                // App foregrounded - reinitialize if needed
            }
            else -> {}
        }
    }
}
```

### Preload Models at Launch

```kotlin theme={null}
class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        lifecycleScope.launch {
            // Show loading UI
            showLoading()

            // Preload commonly used models
            val models = listOf("qwen-0.5b", "whisper-tiny")

            models.forEach { modelId ->
                if (!RunAnywhere.isModelDownloaded(modelId)) {
                    RunAnywhere.downloadModel(modelId).collect { progress ->
                        updateProgress(modelId, progress.progress)
                    }
                }
            }

            // Pre-load the primary model
            RunAnywhere.loadLLMModel("qwen-0.5b")

            // Navigate to main screen
            startActivity(Intent(this@SplashActivity, MainActivity::class.java))
            finish()
        }
    }
}
```

## Error Handling

### Always Handle Errors

```kotlin theme={null}
// ✅ Comprehensive error handling
lifecycleScope.launch {
    try {
        val result = RunAnywhere.generate(prompt)
        showResponse(result.text)
    } catch (e: SDKError) {
        when (e.category) {
            ErrorCategory.MODEL -> promptModelDownload()
            ErrorCategory.STORAGE -> promptStorageCleanup()
            else -> showGenericError(e.message)
        }
    }
}
```

### Provide User Feedback

```kotlin theme={null}
// ✅ Show meaningful progress
RunAnywhere.downloadModel(modelId).collect { progress ->
    when (progress.state) {
        DownloadState.DOWNLOADING -> {
            progressBar.progress = (progress.progress * 100).toInt()
            statusText.text = "Downloading AI model..."
        }
        DownloadState.EXTRACTING -> {
            statusText.text = "Preparing model..."
        }
        DownloadState.COMPLETED -> {
            statusText.text = "Ready!"
        }
        DownloadState.ERROR -> {
            showError("Download failed: ${progress.error}")
        }
    }
}
```

## Testing

### Test on Real Devices

```kotlin theme={null}
// Simulators don't accurately reflect:
// - Memory constraints
// - CPU performance
// - Thermal throttling
// Always test on physical devices before release
```

### Measure Performance

```kotlin theme={null}
val result = RunAnywhere.generate(prompt, options)

Log.d("Performance", """
    Model: ${result.modelUsed}
    Tokens: ${result.tokensUsed}
    Speed: ${result.tokensPerSecond} tok/s
    Latency: ${result.latencyMs}ms
    TTFT: ${result.timeToFirstTokenMs}ms
""".trimIndent())
```

## Security

### Protect API Keys

```kotlin theme={null}
// ❌ Don't hardcode API keys
RunAnywhere.initialize(apiKey = "sk-12345...")

// ✅ Use BuildConfig or secure storage
RunAnywhere.initialize(apiKey = BuildConfig.RUNANYWHERE_API_KEY)
```

### Clear Sensitive Data

```kotlin theme={null}
// Clear conversation history when appropriate
RunAnywhere.clearVoiceConversation()

// Reset SDK to clear all state
RunAnywhere.reset()
```

## Android-Specific Gotchas

### Initialization Order

The SDK initialization on Android requires a strict sequence:

1. `AndroidPlatformContext.initialize(this)` — sets up Android storage paths
2. `RunAnywhere.initialize(environment = SDKEnvironment.DEVELOPMENT)` — SDK init
3. `CppBridgeModelPaths.setBaseDirectory(path)` — model storage path
4. `LlamaCPP.register(priority = 100)` — LLM/VLM backend
5. `ONNX.register(priority = 100)` — STT/TTS backend
6. `ModelService.registerDefaultModels()` — register model definitions

### LlamaCPP VLM Registration May Fail

Wrap `LlamaCPP.register()` in a try/catch. VLM native registration may fail if the `.so` library doesn't include `nativeRegisterVlm`, but LLM text generation still works:

```kotlin theme={null}
try {
    LlamaCPP.register(priority = 100)
} catch (e: Exception) {
    Log.w("SDK", "VLM registration failed, LLM still works: ${e.message}")
}
```

### isVLMModelLoaded is a Property

Unlike other model state checks which are suspend functions (`isLLMModelLoaded()`, `isSTTModelLoaded()`, `isTTSVoiceLoaded()`), `isVLMModelLoaded` is a direct property access — not a suspend function.

### JitPack Repository Required

The RunAnywhere SDK has transitive dependencies (`android-vad`, `PRDownloader`) hosted on JitPack. Add `maven { url = uri("https://jitpack.io") }` to your `settings.gradle.kts` repositories.

### Audio Format for STT

STT requires 16kHz mono PCM 16-bit audio. TTS output is WAV format. The voice pipeline assumes a 22050 Hz sample rate for TTS playback.

### VLM Image Path Workaround

`VLMImage.fromFilePath()` requires a file path, not a content URI. Images from the photo picker must be saved to a temporary file first:

```kotlin theme={null}
val bitmap = /* decode from content URI */
val tempFile = File(cacheDir, "vlm_temp.jpg")
bitmap.compress(Bitmap.CompressFormat.JPEG, 90, tempFile.outputStream())
val vlmImage = VLMImage.fromFilePath(tempFile.absolutePath)
```

## Summary Checklist

* [ ] Use quantized models (Q4) for mobile devices
* [ ] Unload models when backgrounding the app
* [ ] Use streaming for long text generation
* [ ] Handle all error categories appropriately
* [ ] Test on physical devices, not simulators
* [ ] Preload commonly used models at app startup
* [ ] Monitor memory before loading large models
* [ ] Secure API keys using BuildConfig or secure storage



# Configuration
Source: https://docs.runanywhere.ai/kotlin/configuration

SDK configuration options and settings

## SDK Initialization

On Android, initialization requires three steps in this exact order:

```kotlin theme={null}
import com.runanywhere.sdk.storage.AndroidPlatformContext
import com.runanywhere.sdk.foundation.bridge.extensions.CppBridgeModelPaths

// 1. Initialize Android platform context (must be first)
AndroidPlatformContext.initialize(context)

// 2. Initialize SDK
RunAnywhere.initialize(environment = SDKEnvironment.DEVELOPMENT)

// 3. Set model storage base directory
val runanywherePath = context.filesDir.resolve("runanywhere").also { it.mkdirs() }
CppBridgeModelPaths.setBaseDirectory(runanywherePath.absolutePath)
```

<Warning>
  `AndroidPlatformContext.initialize()` **must** be called before `RunAnywhere.initialize()`. The
  `CppBridgeModelPaths.setBaseDirectory()` call tells the native C++ bridge where model files are
  stored on disk.
</Warning>

## SDKEnvironment

| Environment   | Log Level | Description                         |
| ------------- | --------- | ----------------------------------- |
| `DEVELOPMENT` | Debug     | Full logging, local testing         |
| `STAGING`     | Info      | Staging backend, moderate logging   |
| `PRODUCTION`  | Warning   | Production backend, minimal logging |

## LLM Generation Options

```kotlin theme={null}
data class LLMGenerationOptions(
    val maxTokens: Int = 100,           // Maximum tokens to generate
    val temperature: Float = 0.8f,      // Creativity (0.0-2.0)
    val topP: Float = 1.0f,             // Nucleus sampling (0.0-1.0)
    val stopSequences: List<String> = emptyList(),
    val streamingEnabled: Boolean = false,
    val preferredFramework: InferenceFramework? = null,
    val systemPrompt: String? = null
)
```

### Temperature Guide

| Value   | Use Case         | Description               |
| ------- | ---------------- | ------------------------- |
| 0.0-0.3 | Code, facts      | Deterministic, consistent |
| 0.4-0.7 | General Q\&A     | Balanced                  |
| 0.8-1.0 | Creative writing | More variety              |
| 1.1-2.0 | Brainstorming    | High creativity           |

## STT Options

```kotlin theme={null}
data class STTOptions(
    val language: String = "en",
    val detectLanguage: Boolean = false,
    val enablePunctuation: Boolean = true,
    val enableDiarization: Boolean = false,
    val maxSpeakers: Int? = null,
    val enableTimestamps: Boolean = true,
    val vocabularyFilter: List<String> = emptyList(),
    val audioFormat: AudioFormat = AudioFormat.PCM,
    val sampleRate: Int = 16000
)
```

## TTS Options

```kotlin theme={null}
data class TTSOptions(
    val voice: String? = null,
    val language: String = "en-US",
    val rate: Float = 1.0f,          // 0.0-2.0
    val pitch: Float = 1.0f,         // 0.0-2.0
    val volume: Float = 1.0f,        // 0.0-1.0
    val audioFormat: AudioFormat = AudioFormat.PCM,
    val sampleRate: Int = 22050,
    val useSSML: Boolean = false
)
```

## VAD Configuration

```kotlin theme={null}
data class VADConfiguration(
    val threshold: Float = 0.5f,
    val minSpeechDurationMs: Int = 250,
    val minSilenceDurationMs: Int = 300,
    val sampleRate: Int = 16000,
    val frameSizeMs: Int = 30
)
```

## Memory Considerations

Model memory requirements vary by size and quantization:

| Model Type   | Memory  | Device Requirements |
| ------------ | ------- | ------------------- |
| LLM 0.5B Q8  | \~500MB | Any Android 7.0+    |
| LLM 0.5B Q4  | \~300MB | Any Android 7.0+    |
| LLM 1B Q4    | \~600MB | 4GB+ RAM            |
| LLM 3B Q4    | \~2GB   | 6GB+ RAM            |
| Whisper Tiny | \~75MB  | Any device          |
| Whisper Base | \~150MB | Any device          |
| TTS Voice    | \~50MB  | Any device          |

<Warning>
  Always check available memory before loading large models. Loading models that exceed available
  RAM will crash the app.
</Warning>

## Model Registry

Register custom models:

```kotlin theme={null}
val modelInfo = RunAnywhere.registerModel(
    id = "my-custom-model",           // Optional, generated from URL if null
    name = "My Custom Model",
    url = "https://...",
    framework = InferenceFramework.LLAMA_CPP,
    modality = ModelCategory.LANGUAGE,
    memoryRequirement = 500_000_000L,  // 500MB
    supportsThinking = false
)
```

## InferenceFramework

```kotlin theme={null}
enum class InferenceFramework {
    ONNX,              // ONNX Runtime (STT/TTS/VAD)
    LLAMA_CPP,         // llama.cpp (LLM)
    FOUNDATION_MODELS, // Platform foundation models
    SYSTEM_TTS,        // System text-to-speech
    BUILT_IN,          // Simple built-in services
    NONE,              // No model needed
    UNKNOWN
}
```

## ModelCategory

```kotlin theme={null}
enum class ModelCategory {
    LANGUAGE,              // LLMs (text-to-text)
    SPEECH_RECOGNITION,    // STT (voice-to-text)
    SPEECH_SYNTHESIS,      // TTS (text-to-voice)
    VISION,                // Image understanding
    IMAGE_GENERATION,      // Text-to-image
    MULTIMODAL,            // Multiple modalities
    AUDIO                  // Audio processing
}
```

## SDK Lifecycle

```kotlin theme={null}
// Check initialization state
val isInit = RunAnywhere.isInitialized
val servicesReady = RunAnywhere.areServicesReady

// Get SDK version
val version = RunAnywhere.version

// Get current environment
val env = RunAnywhere.environment

// Reset SDK (clear all state)
RunAnywhere.reset()

// Cleanup resources without full reset
RunAnywhere.cleanup()
```



# Error Handling
Source: https://docs.runanywhere.ai/kotlin/error-handling

Handle SDK errors gracefully

## SDKError

All SDK operations throw `SDKError` for error conditions:

```kotlin theme={null}
data class SDKError(
    val code: ErrorCode,           // Specific error type
    val category: ErrorCategory,   // Error group
    val message: String,           // Human-readable message
    val cause: Throwable?          // Underlying exception
) : Exception(message, cause)
```

## Basic Error Handling

```kotlin theme={null}
try {
    RunAnywhere.loadLLMModel("my-model")
    val result = RunAnywhere.generate("Hello")

} catch (e: SDKError) {
    when (e.code) {
        ErrorCode.NOT_INITIALIZED -> {
            showError("Please restart the app")
        }
        ErrorCode.MODEL_NOT_FOUND -> {
            showError("Model not found. Please download it first.")
        }
        ErrorCode.MODEL_LOAD_FAILED -> {
            showError("Failed to load model: ${e.message}")
        }
        ErrorCode.LLM_GENERATION_FAILED -> {
            showError("Generation failed: ${e.message}")
        }
        ErrorCode.INSUFFICIENT_STORAGE -> {
            showError("Not enough storage space")
        }
        else -> {
            showError(e.message ?: "Unknown error")
        }
    }
}
```

## Error Categories

Handle errors by category for broader matching:

```kotlin theme={null}
try {
    // SDK operations...
} catch (e: SDKError) {
    when (e.category) {
        ErrorCategory.INITIALIZATION -> {
            // SDK not properly initialized
            restartApp()
        }
        ErrorCategory.MODEL -> {
            // Model-related issues
            promptModelDownload()
        }
        ErrorCategory.LLM -> {
            // Text generation errors
            retryWithSmallerPrompt()
        }
        ErrorCategory.STT -> {
            // Speech recognition errors
            checkMicrophonePermission()
        }
        ErrorCategory.TTS -> {
            // Speech synthesis errors
            checkAudioOutput()
        }
        ErrorCategory.NETWORK -> {
            // Network connectivity issues
            showOfflineMessage()
        }
        ErrorCategory.STORAGE -> {
            // Storage/file system errors
            promptStorageCleanup()
        }
        else -> {
            logError(e)
            showGenericError()
        }
    }
}
```

## Error Categories Reference

| Category         | Description      | Common Errors                            |
| ---------------- | ---------------- | ---------------------------------------- |
| `INITIALIZATION` | SDK startup      | `NOT_INITIALIZED`, `ALREADY_INITIALIZED` |
| `MODEL`          | Model operations | `MODEL_NOT_FOUND`, `MODEL_LOAD_FAILED`   |
| `LLM`            | Text generation  | `LLM_GENERATION_FAILED`                  |
| `STT`            | Speech-to-text   | `STT_TRANSCRIPTION_FAILED`               |
| `TTS`            | Text-to-speech   | `TTS_SYNTHESIS_FAILED`                   |
| `VAD`            | Voice detection  | `VAD_DETECTION_FAILED`                   |
| `NETWORK`        | Network issues   | `NETWORK_UNAVAILABLE`, `TIMEOUT`         |
| `DOWNLOAD`       | Model downloads  | `DOWNLOAD_FAILED`, `DOWNLOAD_CANCELLED`  |
| `STORAGE`        | Storage issues   | `INSUFFICIENT_STORAGE`, `FILE_NOT_FOUND` |

## Common Error Codes

```kotlin theme={null}
enum class ErrorCode {
    // General
    SUCCESS,
    UNKNOWN,
    INVALID_ARGUMENT,

    // Initialization
    NOT_INITIALIZED,
    ALREADY_INITIALIZED,

    // Model
    MODEL_NOT_FOUND,
    MODEL_NOT_LOADED,
    MODEL_LOAD_FAILED,

    // LLM
    LLM_GENERATION_FAILED,

    // STT
    STT_TRANSCRIPTION_FAILED,

    // TTS
    TTS_SYNTHESIS_FAILED,

    // VAD
    VAD_DETECTION_FAILED,

    // Network
    NETWORK_ERROR,
    NETWORK_UNAVAILABLE,
    TIMEOUT,

    // Download
    DOWNLOAD_FAILED,
    DOWNLOAD_CANCELLED,

    // Storage
    INSUFFICIENT_STORAGE,
    FILE_NOT_FOUND,
    OUT_OF_MEMORY
}
```

## Error Factory Methods

Create specific errors programmatically:

```kotlin theme={null}
// These are used internally by the SDK
SDKError.modelNotFound(modelId)
SDKError.modelNotLoaded(modelId)
SDKError.modelLoadFailed(modelId, reason)
SDKError.llmGenerationFailed(reason)
SDKError.sttTranscriptionFailed(reason)
SDKError.ttsSynthesisFailed(reason)
SDKError.networkUnavailable()
SDKError.timeout(operation, timeoutMs)
SDKError.insufficientStorage(requiredBytes)
SDKError.fileNotFound(path)
```

## Example: Comprehensive Error Handler

```kotlin theme={null}
class SDKErrorHandler {

    fun handle(error: SDKError, context: Context) {
        Log.e("SDK", "Error: ${error.code} - ${error.message}", error.cause)

        val userMessage = when (error.code) {
            // Initialization errors
            ErrorCode.NOT_INITIALIZED ->
                "The AI system isn't ready yet. Please wait or restart the app."

            // Model errors
            ErrorCode.MODEL_NOT_FOUND ->
                "This model isn't available. Please download it first."
            ErrorCode.MODEL_LOAD_FAILED ->
                "Couldn't load the AI model. Try freeing up some memory."

            // Generation errors
            ErrorCode.LLM_GENERATION_FAILED ->
                "Couldn't generate a response. Please try again."
            ErrorCode.STT_TRANSCRIPTION_FAILED ->
                "Couldn't understand the audio. Please speak clearly."
            ErrorCode.TTS_SYNTHESIS_FAILED ->
                "Couldn't create audio. Please try again."

            // Network errors
            ErrorCode.NETWORK_UNAVAILABLE ->
                "No internet connection. Some features may be limited."
            ErrorCode.TIMEOUT ->
                "Request took too long. Please try again."

            // Download errors
            ErrorCode.DOWNLOAD_FAILED ->
                "Download failed. Please check your connection and try again."
            ErrorCode.DOWNLOAD_CANCELLED ->
                "Download was cancelled."

            // Storage errors
            ErrorCode.INSUFFICIENT_STORAGE ->
                "Not enough storage space. Free up some space and try again."
            ErrorCode.OUT_OF_MEMORY ->
                "Not enough memory. Try closing other apps."

            else ->
                "Something went wrong. Please try again."
        }

        Toast.makeText(context, userMessage, Toast.LENGTH_LONG).show()
    }
}
```

## Subscribe to Error Events

```kotlin theme={null}
lifecycleScope.launch {
    RunAnywhere.events.errorEvents.collect { errorEvent ->
        Log.e("SDK", "Error event: ${errorEvent.code} - ${errorEvent.message}")
        // Handle or report error
    }
}
```



# Installation
Source: https://docs.runanywhere.ai/kotlin/installation

Add the RunAnywhere Kotlin SDK to your Android project

## Gradle Setup

### Repository Configuration

Add the required repositories to your `settings.gradle.kts`:

```kotlin settings.gradle.kts theme={null}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        mavenLocal()       // For local SDK development builds
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }  // Required for transitive deps (android-vad, PRDownloader)
    }
}
```

### Dependencies

Add the RunAnywhere SDK to your module-level `build.gradle.kts`:

```kotlin build.gradle.kts (Module: app) theme={null}
dependencies {
    // Core SDK (required)
    implementation("io.github.sanchitmonga22:runanywhere-sdk-android:0.20.6")

    // LLM + VLM support - llama.cpp backend (~34MB)
    implementation("io.github.sanchitmonga22:runanywhere-llamacpp-android:0.20.6")

    // STT/TTS/VAD support - ONNX backend (~25MB)
    implementation("io.github.sanchitmonga22:runanywhere-onnx-android:0.20.6")
}
```

<Info>
  Include only the modules you need. Each native module adds to your APK size: -
  **runanywhere-llamacpp-android**: \~34MB (for LLM/VLM text generation) -
  **runanywhere-onnx-android**: \~25MB (for STT, TTS, and VAD)
</Info>

### Build Configuration

```kotlin build.gradle.kts (Module: app) theme={null}
android {
    compileSdk = 35
    defaultConfig {
        minSdk = 26
        targetSdk = 35
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
```

## Module Overview

| Module                         | Size   | Features                           |
| ------------------------------ | ------ | ---------------------------------- |
| `runanywhere-sdk-android`      | \~2MB  | Core SDK, model management, events |
| `runanywhere-llamacpp-android` | \~34MB | LLM + VLM (GGUF models)            |
| `runanywhere-onnx-android`     | \~25MB | STT, TTS, VAD (ONNX models)        |

## Supported Model Formats

| Format | Extension | Backend      | Use Case            |
| ------ | --------- | ------------ | ------------------- |
| GGUF   | `.gguf`   | llama.cpp    | LLM text generation |
| ONNX   | `.onnx`   | ONNX Runtime | STT, TTS, VAD       |
| ORT    | `.ort`    | ONNX Runtime | Optimized STT/TTS   |

## Android Manifest

Add the required permissions to your `AndroidManifest.xml`:

```xml AndroidManifest.xml theme={null}
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />

<uses-feature android:name="android.hardware.microphone" android:required="false" />
```

<Note>
  `INTERNET` is required for model downloads. `RECORD_AUDIO` is needed for STT and Voice Pipeline.
  `MODIFY_AUDIO_SETTINGS` is needed for TTS audio playback. Runtime permission for `RECORD_AUDIO`
  must be requested via `ActivityResultContracts.RequestPermission()`.
</Note>

## ProGuard Rules

If using ProGuard/R8 minification, add these rules:

```proguard proguard-rules.pro theme={null}
-keep class com.runanywhere.sdk.** { *; }
-keepclassmembers class com.runanywhere.sdk.** { *; }
```

## Next Steps

<Card title="Quick Start" icon="rocket" href="/kotlin/quick-start">
  Initialize the SDK and run your first inference →
</Card>



# Introduction
Source: https://docs.runanywhere.ai/kotlin/introduction

RunAnywhere Kotlin SDK for Android

<div>
  <button>
    Copy Full Kotlin SDK Docs for AI Agent
  </button>
</div>

<div>
  ## Overview

  The **RunAnywhere Kotlin SDK** is a production-grade, on-device AI SDK for Android. It enables developers to run AI models directly on Android devices without requiring network connectivity for inference, ensuring minimal latency and maximum privacy for your users.

  The SDK provides a unified interface to multiple AI capabilities:

  <CardGroup>
    <Card title="LLM" icon="brain" href="/kotlin/llm/chat">
      Text generation with streaming support via Kotlin Flows
    </Card>

    <Card title="STT" icon="microphone" href="/kotlin/stt/transcribe">
      Speech-to-text transcription with Whisper models
    </Card>

    <Card title="TTS" icon="volume-high" href="/kotlin/tts/synthesize">
      Neural voice synthesis with Sherpa-ONNX
    </Card>

    <Card title="VLM" icon="eye" href="/kotlin/vlm">
      Vision language models for image understanding
    </Card>

    <Card title="Tool Calling" icon="wrench" href="/kotlin/tool-calling">
      Function calling with typed tool definitions
    </Card>

    <Card title="VAD" icon="waveform" href="/kotlin/vad">
      Real-time voice activity detection
    </Card>
  </CardGroup>

  ## Key Capabilities

  * **Multi-backend architecture** – Choose from LlamaCPP (GGUF models) or ONNX Runtime
  * **GPU acceleration** – Hardware-accelerated inference on supported devices
  * **Kotlin-first** – Built with Coroutines and Flows for async operations
  * **Production-ready** – Built-in analytics, logging, and model lifecycle management

  ## Core Philosophy

  <AccordionGroup>
    <Accordion title="On-Device First" icon="microchip">
      All AI inference runs locally, ensuring low latency and data privacy. Once models are
      downloaded, no network connection is required for inference.
    </Accordion>

    <Accordion title="Modular Architecture" icon="puzzle-piece">
      Backend engines are optional modules—include only what you need. This keeps your APK size
      minimal.
    </Accordion>

    <Accordion title="Privacy by Design" icon="shield-check">
      Audio and text data never leaves the device unless explicitly configured. Only anonymous
      analytics are collected by default.
    </Accordion>

    <Accordion title="Platform Parity" icon="equals">
      API mirrors the iOS Swift SDK for consistent cross-platform development.
    </Accordion>
  </AccordionGroup>

  ## Features

  ### Language Models (LLM)

  * On-device text generation with streaming support
  * Kotlin Flow-based token streaming
  * System prompts and customizable generation parameters
  * Support for thinking/reasoning models
  * LlamaCPP backend for GGUF models

  ### Speech-to-Text (STT)

  * Real-time streaming transcription
  * Batch audio transcription
  * Multi-language support
  * Whisper-based models via ONNX Runtime

  ### Text-to-Speech (TTS)

  * Neural voice synthesis with Sherpa-ONNX
  * System voices via Android TTS
  * Streaming audio generation for long text
  * Customizable voice, pitch, rate, and volume

  ### Voice Activity Detection (VAD)

  * Energy-based speech detection with Silero VAD
  * Configurable sensitivity thresholds
  * Real-time audio stream processing

  ### Vision Language Models (VLM)

  * Multimodal image + text inference with Kotlin Flow streaming
  * VLMImage from file paths with photo picker integration
  * Multi-file model registration with GGUF files
  * Cancellation support and state checking

  ### Tool Calling

  * Register typed tool definitions via RunAnywhereToolCalling
  * Automatic tool execution with configurable limits
  * Multi-tool chaining for complex workflows
  * ToolValue factory methods with string and number support

  ### Voice Agent Pipeline

  * Full VAD → STT → LLM → TTS orchestration
  * Complete voice conversation flow
  * Streaming and batch processing modes

  ## System Requirements

  | Platform | Minimum Version |
  | -------- | --------------- |
  | Android  | API 24 (7.0+)   |

  **Kotlin:** 2.0+

  **Gradle:** 8.0+

  <Note>
    ARM64 devices are recommended for best performance. GPU acceleration provides significant speedups
    on supported devices.
  </Note>

  ## SDK Modules

  | Module                 | Purpose                              |
  | ---------------------- | ------------------------------------ |
  | `runanywhere-core`     | Core SDK (required)                  |
  | `runanywhere-llamacpp` | LLM text generation with GGUF models |
  | `runanywhere-onnx`     | STT/TTS/VAD via ONNX Runtime         |

  ## Architecture

  ```mermaid theme={null}
  graph TB
      A(Your Android App)
      A --> B(RunAnywhere SDK)

      B --> C(LLM)
      B --> D(STT)
      B --> E(TTS)
      B --> F(VAD)

      B --> G(VoiceAgent - Orchestration)

      C & D & E & F & G --> H(Native Layer - C++)

      H --> I(llama.cpp - LLM)
      H --> J(ONNX Runtime + Sherpa-ONNX)

      style A fill:#334155,color:#fff,stroke:#334155
      style B fill:#ff6900,color:#fff,stroke:#ff6900
      style C fill:#475569,color:#fff,stroke:#475569
      style D fill:#475569,color:#fff,stroke:#475569
      style E fill:#475569,color:#fff,stroke:#475569
      style F fill:#475569,color:#fff,stroke:#475569
      style G fill:#ff6900,color:#fff,stroke:#ff6900
      style H fill:#fb2c36,color:#fff,stroke:#fb2c36
      style I fill:#475569,color:#fff,stroke:#475569
      style J fill:#475569,color:#fff,stroke:#475569
  ```

  ## Next Steps

  <CardGroup>
    <Card title="Installation" icon="download" href="/kotlin/installation">
      Add the SDK to your project via Gradle
    </Card>

    <Card title="Quick Start" icon="rocket" href="/kotlin/quick-start">
      Build your first AI feature in minutes
    </Card>
  </CardGroup>
</div>



# chat()
Source: https://docs.runanywhere.ai/kotlin/llm/chat

Simple one-liner for quick text responses

The simplest way to generate text—a single function call that returns the response directly.

```kotlin theme={null}
// One-liner for quick responses
val response = RunAnywhere.chat("What is the capital of France?")
println(response)  // "The capital of France is Paris."
```

## When to Use

Use `chat()` when you need:

* Quick, simple responses
* No metrics or metadata
* Minimal code

For more control, use [`generate()`](/kotlin/llm/generate) or [`generateStream()`](/kotlin/llm/stream).

## Example: Simple Q\&A

```kotlin theme={null}
lifecycleScope.launch {
    try {
        val answer = RunAnywhere.chat("Explain machine learning in one sentence")
        textView.text = answer
    } catch (e: SDKError) {
        showError(e.message)
    }
}
```

## Example: Chat Bot

```kotlin theme={null}
suspend fun sendMessage(userMessage: String): String {
    // Ensure model is loaded
    if (!RunAnywhere.isLLMModelLoaded()) {
        RunAnywhere.loadLLMModel(modelId)
    }

    return RunAnywhere.chat(userMessage)
}
```

<Note>
  `chat()` uses default generation options. For custom temperature, max tokens, or system prompts,
  use [`generate()`](/kotlin/llm/generate) instead.
</Note>



# generate()
Source: https://docs.runanywhere.ai/kotlin/llm/generate

Full generation with detailed metrics and customization

Use `generate()` for full control over text generation with detailed performance metrics.

```kotlin theme={null}
val result = RunAnywhere.generate(
    prompt = "Write a haiku about Kotlin programming",
    options = LLMGenerationOptions(
        maxTokens = 50,
        temperature = 1.0f,
        topP = 0.9f,
        stopSequences = listOf("###")
    )
)

println("Response: ${result.text}")
println("Model: ${result.modelUsed}")
println("Tokens: ${result.tokensUsed}")
println("Speed: ${result.tokensPerSecond} tok/s")
println("Latency: ${result.latencyMs}ms")

// For reasoning models (e.g., models with thinking capability)
result.thinkingContent?.let { thinking ->
    println("Reasoning: $thinking")
}
```

## LLMGenerationResult

The result object contains comprehensive metrics:

| Property             | Type      | Description                             |
| -------------------- | --------- | --------------------------------------- |
| `text`               | `String`  | Generated response text                 |
| `thinkingContent`    | `String?` | Reasoning content (for thinking models) |
| `inputTokens`        | `Int`     | Number of prompt tokens                 |
| `tokensUsed`         | `Int`     | Number of output tokens                 |
| `modelUsed`          | `String`  | Model ID used for generation            |
| `latencyMs`          | `Double`  | Total generation time in milliseconds   |
| `tokensPerSecond`    | `Double`  | Generation speed                        |
| `timeToFirstTokenMs` | `Double?` | Time to first token (streaming)         |
| `framework`          | `String?` | Inference framework used                |

## LLMGenerationOptions

Customize generation behavior:

```kotlin theme={null}
data class LLMGenerationOptions(
    val maxTokens: Int = 100,           // Maximum tokens to generate
    val temperature: Float = 0.8f,      // Creativity (0.0-2.0)
    val topP: Float = 1.0f,             // Nucleus sampling (0.0-1.0)
    val stopSequences: List<String> = emptyList(),
    val streamingEnabled: Boolean = false,
    val systemPrompt: String? = null    // System behavior prompt
)
```

## Example: Creative Writing

```kotlin theme={null}
val story = RunAnywhere.generate(
    prompt = "Write a short story about a robot learning to paint",
    options = LLMGenerationOptions(
        maxTokens = 500,
        temperature = 1.2f,   // Higher = more creative
        topP = 0.95f
    )
)
```

## Example: Factual Response

```kotlin theme={null}
val facts = RunAnywhere.generate(
    prompt = "List the planets in our solar system",
    options = LLMGenerationOptions(
        maxTokens = 200,
        temperature = 0.1f,   // Lower = more deterministic
        topP = 0.5f
    )
)
```

## Cancel Generation

Cancel an ongoing generation:

```kotlin theme={null}
// Start generation in a coroutine
val job = lifecycleScope.launch {
    val result = RunAnywhere.generate(longPrompt, options)
}

// Cancel if needed
cancelButton.setOnClickListener {
    RunAnywhere.cancelGeneration()
    job.cancel()
}
```



# generateStream()
Source: https://docs.runanywhere.ai/kotlin/llm/stream

Stream tokens in real-time as they are generated

Use streaming for responsive UIs that display text as it's generated, providing a better user experience for longer responses.

## Basic Streaming

```kotlin theme={null}
RunAnywhere.generateStream("Tell me a story about AI")
    .collect { token ->
        // Display each token as it arrives
        print(token)
        textView.append(token)
    }
```

## Streaming with Metrics

Get both the token stream AND final metrics:

```kotlin theme={null}
val streamResult = RunAnywhere.generateStreamWithMetrics(
    prompt = "Explain quantum computing",
    options = LLMGenerationOptions(maxTokens = 500)
)

// Collect tokens as they arrive
streamResult.stream.collect { token ->
    textView.append(token)
}

// Get final metrics after streaming completes
val metrics = streamResult.result.await()
println("\n\nGenerated ${metrics.tokensUsed} tokens")
println("Speed: ${metrics.tokensPerSecond} tok/s")
println("Time to first token: ${metrics.timeToFirstTokenMs}ms")
```

## LLMStreamingResult

```kotlin theme={null}
data class LLMStreamingResult(
    val stream: Flow<String>,                    // Token stream
    val result: Deferred<LLMGenerationResult>    // Final metrics (awaitable)
)
```

## Example: Chat UI with Streaming

```kotlin theme={null}
class ChatViewModel : ViewModel() {
    private val _currentResponse = MutableStateFlow("")
    val currentResponse: StateFlow<String> = _currentResponse

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating

    fun sendMessage(prompt: String) {
        viewModelScope.launch {
            _isGenerating.value = true
            _currentResponse.value = ""

            try {
                RunAnywhere.generateStream(prompt)
                    .collect { token ->
                        _currentResponse.value += token
                    }
            } catch (e: Exception) {
                _currentResponse.value = "Error: ${e.message}"
            } finally {
                _isGenerating.value = false
            }
        }
    }

    fun cancelGeneration() {
        RunAnywhere.cancelGeneration()
    }
}
```

## Example: Jetpack Compose Integration

```kotlin theme={null}
@Composable
fun StreamingTextView(viewModel: ChatViewModel) {
    val response by viewModel.currentResponse.collectAsState()
    val isGenerating by viewModel.isGenerating.collectAsState()

    Column {
        Text(
            text = response,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        )

        if (isGenerating) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
```

## Performance Tips

<Tip>
  Streaming provides better perceived performance for long generations: - **Time to First Token
  (TTFT)**: \~50-100ms - Users see immediate feedback instead of waiting for the full response
</Tip>

| Scenario                          | Recommended Approach |
| --------------------------------- | -------------------- |
| Short responses (under 50 tokens) | `generate()`         |
| Long responses (over 100 tokens)  | `generateStream()`   |
| Chat interfaces                   | `generateStream()`   |
| Background processing             | `generate()`         |



# System Prompts
Source: https://docs.runanywhere.ai/kotlin/llm/system-prompts

Configure model behavior and personality

System prompts define how the model should behave, respond, and what role it should assume.

## Basic Usage

```kotlin theme={null}
val options = LLMGenerationOptions(
    maxTokens = 200,
    systemPrompt = """
        You are a senior Kotlin developer.
        Answer questions with code examples.
        Use modern Kotlin conventions and coroutines.
    """.trimIndent()
)

val result = RunAnywhere.generate(
    prompt = "How do I make an HTTP request?",
    options = options
)
```

## Example: Code Assistant

```kotlin theme={null}
val codeAssistant = LLMGenerationOptions(
    maxTokens = 500,
    temperature = 0.3f,  // Lower for more precise code
    systemPrompt = """
        You are an expert Android developer assistant.
        - Always provide working Kotlin code examples
        - Use Jetpack libraries when appropriate
        - Follow Material Design guidelines for UI code
        - Include error handling in your examples
        - Keep explanations concise
    """.trimIndent()
)

val result = RunAnywhere.generate(
    prompt = "How do I implement a RecyclerView with DiffUtil?",
    options = codeAssistant
)
```

## Example: Customer Support Bot

```kotlin theme={null}
val supportBot = LLMGenerationOptions(
    maxTokens = 300,
    temperature = 0.7f,
    systemPrompt = """
        You are a friendly customer support assistant for TechCorp.

        Guidelines:
        - Be helpful, patient, and empathetic
        - Keep responses under 3 paragraphs
        - If you don't know something, say so
        - Never make up product features
        - End with asking if there's anything else you can help with
    """.trimIndent()
)
```

## Example: Creative Writer

```kotlin theme={null}
val creativeWriter = LLMGenerationOptions(
    maxTokens = 1000,
    temperature = 1.2f,  // Higher for creativity
    topP = 0.95f,
    systemPrompt = """
        You are a creative fiction writer with a vivid imagination.
        Write engaging stories with:
        - Rich character development
        - Descriptive settings
        - Unexpected plot twists
        - Emotional depth
    """.trimIndent()
)
```

## Example: JSON Output

```kotlin theme={null}
val jsonFormatter = LLMGenerationOptions(
    maxTokens = 500,
    temperature = 0.1f,  // Very low for consistent structure
    systemPrompt = """
        You are a data extraction assistant.
        Always respond with valid JSON only.
        Do not include any text outside the JSON object.
        Use this schema: {"name": string, "category": string, "confidence": number}
    """.trimIndent()
)

val result = RunAnywhere.generate(
    prompt = "Extract product info: 'iPhone 15 Pro Max 256GB Space Black'",
    options = jsonFormatter
)
// Result: {"name": "iPhone 15 Pro Max", "category": "smartphone", "confidence": 0.95}
```

## Best Practices

<Tip>
  **Keep system prompts focused and specific:** - Define the role clearly - Set boundaries on what
  the model should/shouldn't do - Specify output format if needed - Include examples for complex
  tasks
</Tip>

| Goal             | Temperature | System Prompt Style                     |
| ---------------- | ----------- | --------------------------------------- |
| Code generation  | 0.1-0.4     | Precise, technical instructions         |
| Creative writing | 0.9-1.3     | Open-ended, encourage creativity        |
| Factual Q\&A     | 0.2-0.5     | Focus on accuracy, cite limitations     |
| Conversation     | 0.6-0.8     | Personality traits, response guidelines |



# Quick Start
Source: https://docs.runanywhere.ai/kotlin/quick-start

Build your first AI feature in minutes

## Complete Example

Here's a complete example to get you started with on-device text generation:

```kotlin MainActivity.kt theme={null}
import com.runanywhere.sdk.core.onnx.ONNX
import com.runanywhere.sdk.foundation.bridge.extensions.CppBridgeModelPaths
import com.runanywhere.sdk.llm.llamacpp.LlamaCPP
import com.runanywhere.sdk.public.RunAnywhere
import com.runanywhere.sdk.public.SDKEnvironment
import com.runanywhere.sdk.storage.AndroidPlatformContext

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Initialize Android platform context (must be first)
        AndroidPlatformContext.initialize(this)

        // 2. Initialize SDK
        RunAnywhere.initialize(environment = SDKEnvironment.DEVELOPMENT)

        // 3. Set model storage path
        val runanywherePath = filesDir.resolve("runanywhere").also { it.mkdirs() }
        CppBridgeModelPaths.setBaseDirectory(runanywherePath.absolutePath)

        // 4. Register backends
        try {
            LlamaCPP.register(priority = 100)
        } catch (e: Exception) {
            Log.w("SDK", "LlamaCPP VLM registration failed (LLM still works): ${e.message}")
        }
        ONNX.register(priority = 100)

        // 5. Register models
        ModelService.registerDefaultModels()

        // 6. Download, load, and generate
        lifecycleScope.launch {
            RunAnywhere.downloadModel("smollm2-360m-instruct-q8_0").collect { progress ->
                updateProgress((progress.progress * 100).toInt())
            }

            RunAnywhere.loadLLMModel("smollm2-360m-instruct-q8_0")

            val response = RunAnywhere.chat("What is 2+2?")
            showResponse(response)
        }
    }
}
```

## Step-by-Step Guide

### 1. Initialize the SDK

Initialize RunAnywhere in your `Activity.onCreate()`. The order of initialization is critical:

```kotlin theme={null}
// Step 1: Android platform context (must be first)
AndroidPlatformContext.initialize(this)

// Step 2: SDK initialization
RunAnywhere.initialize(environment = SDKEnvironment.DEVELOPMENT)

// Step 3: Set model storage base directory
val runanywherePath = filesDir.resolve("runanywhere").also { it.mkdirs() }
CppBridgeModelPaths.setBaseDirectory(runanywherePath.absolutePath)
```

<Warning>
  `AndroidPlatformContext.initialize(this)` **must** be called before `RunAnywhere.initialize()`.
  `CppBridgeModelPaths.setBaseDirectory()` tells the C++ bridge where to find model files.
</Warning>

### Environment Options

| Environment   | Log Level | Description                         |
| ------------- | --------- | ----------------------------------- |
| `DEVELOPMENT` | Debug     | Full logging, local testing         |
| `STAGING`     | Info      | Staging backend, moderate logging   |
| `PRODUCTION`  | Warning   | Production backend, minimal logging |

### 2. Register Backend Modules

Register backends **after** initialization but **before** registering models:

```kotlin theme={null}
import com.runanywhere.sdk.llm.llamacpp.LlamaCPP
import com.runanywhere.sdk.core.onnx.ONNX

// Register LlamaCPP for LLM + VLM (wrap in try/catch — VLM may fail on some devices)
try {
    LlamaCPP.register(priority = 100)
} catch (e: Exception) {
    Log.w("SDK", "LlamaCPP VLM registration failed: ${e.message}")
}

// Register ONNX for STT/TTS
ONNX.register(priority = 100)
```

<Note>
  `LlamaCPP.register()` is wrapped in try/catch because VLM native registration may fail if the
  `.so` doesn't include `nativeRegisterVlm`. LLM text generation still works because it is
  registered before VLM internally.
</Note>

### 3. Register Models

Register models with their framework, modality, and download URL:

```kotlin theme={null}
import com.runanywhere.sdk.core.types.InferenceFramework
import com.runanywhere.sdk.public.extensions.Models.ModelCategory
import com.runanywhere.sdk.public.extensions.Models.ModelFileDescriptor
import com.runanywhere.sdk.public.extensions.registerModel
import com.runanywhere.sdk.public.extensions.registerMultiFileModel

// LLM model
RunAnywhere.registerModel(
    id = "smollm2-360m-instruct-q8_0",
    name = "SmolLM2 360M Instruct Q8_0",
    url = "https://huggingface.co/.../SmolLM2-360M.Q8_0.gguf",
    framework = InferenceFramework.LLAMA_CPP,
    modality = ModelCategory.LANGUAGE,
    memoryRequirement = 400_000_000L
)

// STT model (tar.gz archive)
RunAnywhere.registerModel(
    id = "sherpa-onnx-whisper-tiny.en",
    name = "Sherpa Whisper Tiny (ONNX)",
    url = "https://github.com/RunanywhereAI/sherpa-onnx/releases/.../sherpa-onnx-whisper-tiny.en.tar.gz",
    framework = InferenceFramework.ONNX,
    modality = ModelCategory.SPEECH_RECOGNITION
)

// VLM multi-file model
RunAnywhere.registerMultiFileModel(
    id = "smolvlm-256m-instruct",
    name = "SmolVLM 256M Instruct",
    files = listOf(
        ModelFileDescriptor(url = "https://...SmolVLM-Q8_0.gguf", filename = "SmolVLM-Q8_0.gguf"),
        ModelFileDescriptor(url = "https://...mmproj-f16.gguf", filename = "mmproj-f16.gguf"),
    ),
    framework = InferenceFramework.LLAMA_CPP,
    modality = ModelCategory.MULTIMODAL,
    memoryRequirement = 365_000_000L
)
```

### 4. Download and Load Models

Download with progress tracking using Kotlin Flows:

```kotlin theme={null}
// Download
RunAnywhere.downloadModel("smollm2-360m-instruct-q8_0")
    .catch { e -> showError("Download failed: ${e.message}") }
    .collect { progress ->
        updateProgress((progress.progress * 100).toInt())
    }

// Load by modality
RunAnywhere.loadLLMModel("smollm2-360m-instruct-q8_0")   // LLM
RunAnywhere.loadSTTModel("sherpa-onnx-whisper-tiny.en")   // STT
RunAnywhere.loadTTSVoice("vits-piper-en_US-lessac-medium") // TTS
RunAnywhere.loadVLMModel("smolvlm-256m-instruct")        // VLM
```

### 5. Generate Text

```kotlin theme={null}
// Simple chat (returns String)
val response = RunAnywhere.chat("What is 2+2?")

// STT transcription (takes ByteArray of 16kHz mono PCM)
val text = RunAnywhere.transcribe(audioData)

// TTS synthesis
val ttsOutput = RunAnywhere.synthesize("Hello!", TTSOptions())
// ttsOutput.audioData contains WAV ByteArray
```

### 6. Stream Responses

For real-time token streaming:

```kotlin theme={null}
RunAnywhere.generateStream("Tell me a story about AI")
    .collect { token ->
        textView.append(token)
    }
```

## What's Next?

<CardGroup>
  <Card title="LLM Chat" icon="comments" href="/kotlin/llm/chat">
    Simple one-liner for quick responses
  </Card>

  <Card title="Streaming" icon="water" href="/kotlin/llm/stream">
    Real-time token streaming with Flows
  </Card>

  <Card title="Speech-to-Text" icon="microphone" href="/kotlin/stt/transcribe">
    Transcribe audio to text
  </Card>

  <Card title="Text-to-Speech" icon="volume-high" href="/kotlin/tts/synthesize">
    Convert text to spoken audio
  </Card>
</CardGroup>



# STT Options
Source: https://docs.runanywhere.ai/kotlin/stt/options

Configure speech-to-text transcription settings

Customize transcription behavior with `STTOptions`.

## STTOptions

```kotlin theme={null}
data class STTOptions(
    val language: String = "en",              // BCP-47 language code
    val detectLanguage: Boolean = false,      // Auto-detect spoken language
    val enablePunctuation: Boolean = true,    // Add punctuation
    val enableDiarization: Boolean = false,   // Identify speakers
    val maxSpeakers: Int? = null,             // Max speakers to identify
    val enableTimestamps: Boolean = true,     // Word-level timestamps
    val vocabularyFilter: List<String> = emptyList(),  // Custom vocabulary
    val audioFormat: AudioFormat = AudioFormat.PCM,
    val sampleRate: Int = 16000               // Audio sample rate
)
```

## Configuration Examples

### Basic English Transcription

```kotlin theme={null}
val options = STTOptions(
    language = "en",
    enablePunctuation = true
)
```

### Multi-Language Detection

```kotlin theme={null}
val options = STTOptions(
    detectLanguage = true,
    enablePunctuation = true
)

val result = RunAnywhere.transcribeWithOptions(audioData, options)
println("Detected language: ${result.detectedLanguage}")
```

### Transcription with Timestamps

```kotlin theme={null}
val options = STTOptions(
    language = "en",
    enableTimestamps = true
)

val result = RunAnywhere.transcribeWithOptions(audioData, options)
result.wordTimestamps?.forEach { word ->
    println("[${word.startTime}s - ${word.endTime}s]: ${word.word}")
}
```

### Speaker Diarization

```kotlin theme={null}
val options = STTOptions(
    language = "en",
    enableDiarization = true,
    maxSpeakers = 2
)
```

### Custom Vocabulary

Improve recognition for domain-specific terms:

```kotlin theme={null}
val options = STTOptions(
    language = "en",
    vocabularyFilter = listOf(
        "RunAnywhere",
        "Kotlin",
        "ONNX",
        "llama.cpp"
    )
)
```

## Supported Languages

| Code | Language   |
| ---- | ---------- |
| `en` | English    |
| `es` | Spanish    |
| `fr` | French     |
| `de` | German     |
| `it` | Italian    |
| `pt` | Portuguese |
| `zh` | Chinese    |
| `ja` | Japanese   |
| `ko` | Korean     |

<Note>Language support depends on the STT model. Whisper models support 99+ languages.</Note>

## AudioFormat

```kotlin theme={null}
enum class AudioFormat {
    PCM,    // Raw PCM samples
    WAV,    // WAV container
    MP3,    // MP3 compressed
    AAC,    // AAC compressed
    OGG,    // Ogg Vorbis
    OPUS,   // Opus codec
    FLAC    // FLAC lossless
}
```

## TranscriptionMetadata

Access processing metrics:

```kotlin theme={null}
val result = RunAnywhere.transcribeWithOptions(audioData, options)

val metadata = result.metadata
println("Model: ${metadata.modelId}")
println("Processing time: ${metadata.processingTime}s")
println("Audio length: ${metadata.audioLength}s")
println("Real-time factor: ${metadata.realTimeFactor}x")
```

| Property         | Description                    |
| ---------------- | ------------------------------ |
| `modelId`        | STT model used                 |
| `processingTime` | Time to process (seconds)      |
| `audioLength`    | Input audio duration (seconds) |
| `realTimeFactor` | Processing time / audio length |

<Tip>
  A real-time factor \< 1.0 means the transcription is faster than real-time. For example, 0.2x means 10 seconds of audio processed in 2 seconds.
</Tip>



# Streaming STT
Source: https://docs.runanywhere.ai/kotlin/stt/stream

Real-time streaming transcription for live audio

Stream transcription results as audio is being processed, providing real-time feedback for voice interfaces.

## Streaming Transcription

```kotlin theme={null}
val audioData = // ... recorded audio bytes

RunAnywhere.transcribeStream(
    audioData = audioData,
    options = STTOptions(language = "en"),
    onPartialResult = { partial ->
        // Update UI with partial transcription
        transcriptionTextView.text = partial.transcript
    }
)
```

## Real-Time Microphone Transcription

```kotlin theme={null}
class LiveTranscriptionViewModel : ViewModel() {
    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText

    private val _finalText = MutableStateFlow("")
    val finalText: StateFlow<String> = _finalText

    fun processAudioSamples(samples: FloatArray) {
        viewModelScope.launch {
            // Process streaming audio samples
            RunAnywhere.processStreamingAudio(samples)
        }
    }

    fun stopTranscription() {
        viewModelScope.launch {
            RunAnywhere.stopStreamingTranscription()
        }
    }
}
```

## Stream Audio Samples

For continuous microphone input:

```kotlin theme={null}
// Start streaming transcription
suspend fun startLiveTranscription(
    audioSamplesFlow: Flow<FloatArray>,
    onPartialResult: (String) -> Unit
) {
    audioSamplesFlow.collect { samples ->
        RunAnywhere.processStreamingAudio(samples)
        // Handle partial results via event system
    }
}
```

## Subscribe to STT Events

Use the event system for streaming updates:

```kotlin theme={null}
lifecycleScope.launch {
    RunAnywhere.events.sttEvents.collect { event ->
        when (event.eventType) {
            STTEventType.PARTIAL_RESULT -> {
                event.transcript?.let { partial ->
                    partialTextView.text = partial
                }
            }
            STTEventType.TRANSCRIPTION_COMPLETED -> {
                event.transcript?.let { final ->
                    finalTextView.text = final
                }
            }
            STTEventType.TRANSCRIPTION_FAILED -> {
                showError(event.error ?: "Transcription failed")
            }
        }
    }
}
```

## Example: Voice Search

```kotlin theme={null}
class VoiceSearchActivity : AppCompatActivity() {
    private lateinit var audioRecorder: AudioRecorder

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Load STT model
        lifecycleScope.launch {
            RunAnywhere.loadSTTModel("whisper-tiny")
        }

        // Subscribe to transcription events
        lifecycleScope.launch {
            RunAnywhere.events.sttEvents.collect { event ->
                if (event.eventType == STTEventType.PARTIAL_RESULT) {
                    searchInput.setText(event.transcript)
                }
            }
        }

        micButton.setOnClickListener {
            if (isRecording) {
                stopRecording()
            } else {
                startRecording()
            }
        }
    }

    private fun startRecording() {
        audioRecorder.start { samples ->
            lifecycleScope.launch {
                RunAnywhere.processStreamingAudio(samples)
            }
        }
    }

    private fun stopRecording() {
        audioRecorder.stop()
        lifecycleScope.launch {
            RunAnywhere.stopStreamingTranscription()
        }
    }
}
```

## Performance Tips

<Tip>
  For optimal streaming performance: - Process audio in chunks of 30-100ms - Use 16kHz sample rate
  for Whisper models - Consider using VAD to detect speech segments
</Tip>

| Use Case            | Recommended Approach      |
| ------------------- | ------------------------- |
| Pre-recorded audio  | `transcribe()`            |
| Live microphone     | `processStreamingAudio()` |
| Real-time dictation | Streaming + VAD           |



# transcribe()
Source: https://docs.runanywhere.ai/kotlin/stt/transcribe

Convert audio to text with Whisper-based models

Transcribe audio data to text using on-device speech recognition models.

## Basic Transcription

```kotlin theme={null}
// Load an STT model first
RunAnywhere.loadSTTModel("whisper-tiny")

// Transcribe audio bytes
val audioData: ByteArray = // ... from file or recording
val text = RunAnywhere.transcribe(audioData)
println(text)  // "Hello, how are you today?"
```

## Transcription with Options

Get detailed output including confidence scores and timestamps:

```kotlin theme={null}
val output = RunAnywhere.transcribeWithOptions(
    audioData = audioBytes,
    options = STTOptions(
        language = "en",
        enableTimestamps = true,
        enablePunctuation = true
    )
)

println("Text: ${output.text}")
println("Confidence: ${output.confidence}")

// Access word-level timestamps
output.wordTimestamps?.forEach { word ->
    println("[${word.startTime}s - ${word.endTime}s]: ${word.word}")
}
```

## STTOutput

The detailed output object:

| Property           | Type                    | Description                 |
| ------------------ | ----------------------- | --------------------------- |
| `text`             | `String`                | Transcribed text            |
| `confidence`       | `Float`                 | Confidence score (0.0-1.0)  |
| `wordTimestamps`   | `List<WordTimestamp>?`  | Word-level timing           |
| `detectedLanguage` | `String?`               | Auto-detected language code |
| `metadata`         | `TranscriptionMetadata` | Processing metrics          |

## Example: Transcribe Audio File

```kotlin theme={null}
suspend fun transcribeAudioFile(uri: Uri): String {
    val audioData = contentResolver.openInputStream(uri)?.readBytes()
        ?: throw IllegalArgumentException("Cannot read audio file")

    // Ensure STT model is loaded
    if (!RunAnywhere.isSTTModelLoaded()) {
        RunAnywhere.loadSTTModel("whisper-tiny")
    }

    return RunAnywhere.transcribe(audioData)
}
```

## Example: Record and Transcribe

```kotlin theme={null}
class VoiceRecorderViewModel : ViewModel() {
    private var audioRecorder: AudioRecord? = null
    private val audioBuffer = mutableListOf<Byte>()

    fun startRecording() {
        // Start recording audio...
    }

    fun stopAndTranscribe() {
        viewModelScope.launch {
            val audioData = audioBuffer.toByteArray()

            val result = RunAnywhere.transcribeWithOptions(
                audioData,
                options = STTOptions(
                    language = "en",
                    enablePunctuation = true
                )
            )

            _transcription.value = result.text
            _confidence.value = result.confidence
        }
    }
}
```

## Model Management

```kotlin theme={null}
// Load a specific STT model
RunAnywhere.loadSTTModel("whisper-tiny")

// Check if loaded
val isLoaded = RunAnywhere.isSTTModelLoaded()

// Get current model ID
val modelId = RunAnywhere.currentSTTModelId

// Unload when done
RunAnywhere.unloadSTTModel()
```

## Supported Audio Formats

| Format | Sample Rate | Notes                        |
| ------ | ----------- | ---------------------------- |
| PCM    | 16000 Hz    | Recommended for best quality |
| WAV    | 16000 Hz    | Standard audio file format   |
| MP3    | Any         | Converted internally         |

<Tip>
  For best transcription accuracy: - Use 16kHz mono PCM audio - Keep audio clips under 30 seconds
  for optimal performance - Use a smaller model (whisper-tiny) for faster results, larger models
  (whisper-base) for better accuracy
</Tip>



# Tool Calling
Source: https://docs.runanywhere.ai/kotlin/tool-calling

Function calling with on-device LLMs on Android

## Overview

Tool Calling enables on-device LLMs to invoke registered functions — such as fetching weather, performing calculations, or querying APIs — and incorporate the results into their responses. The SDK handles the full orchestration loop: generate → parse tool call → execute → feed result back → generate final response.

<Note>
  Tool calling uses the `RunAnywhereToolCalling` class, **not** the `RunAnywhere` singleton. Make
  sure to import from the correct package.
</Note>

## Package Imports

```kotlin theme={null}
import com.runanywhere.sdk.public.extensions.LLM.RunAnywhereToolCalling
import com.runanywhere.sdk.public.extensions.LLM.ToolDefinition
import com.runanywhere.sdk.public.extensions.LLM.ToolParameter
import com.runanywhere.sdk.public.extensions.LLM.ToolParameterType
import com.runanywhere.sdk.public.extensions.LLM.ToolCallingOptions
import com.runanywhere.sdk.public.extensions.LLM.ToolValue
```

Or import the entire LLM extensions package:

```kotlin theme={null}
import com.runanywhere.sdk.public.extensions.LLM.*
```

## Basic Usage

```kotlin theme={null}
// 1. Register a tool
RunAnywhereToolCalling.registerTool(
    ToolDefinition(
        name = "get_weather",
        description = "Get current weather for a city",
        parameters = listOf(
            ToolParameter(
                name = "city",
                type = ToolParameterType.STRING,
                description = "City name",
                required = true
            )
        ),
        category = "Utility"
    )
) { args ->
    val city = args["city"]?.stringValue ?: "Unknown"
    mapOf(
        "temperature" to ToolValue.number(72.0),
        "condition" to ToolValue.string("sunny"),
        "city" to ToolValue.string(city)
    )
}

// 2. Generate with tools
val options = ToolCallingOptions(
    maxToolCalls = 3,
    autoExecute = true,
    temperature = 0.7f,
    maxTokens = 512
)

val result = RunAnywhereToolCalling.generateWithTools(
    "What's the weather in San Francisco?",
    options
)

println(result.text)        // "The weather in San Francisco is 72°F and sunny."
println(result.toolCalls)   // List of tool calls made
println(result.toolResults) // List of tool execution results
```

## API Reference

### RunAnywhereToolCalling

| Method                               | Return Type         | Description                                       |
| ------------------------------------ | ------------------- | ------------------------------------------------- |
| `registerTool(definition, executor)` | `Unit`              | Register a tool with its definition and callback  |
| `generateWithTools(prompt, options)` | `ToolCallingResult` | Run full orchestration: generate → call → respond |

### ToolDefinition

```kotlin theme={null}
data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: List<ToolParameter>,
    val category: String? = null
)
```

| Property      | Type                  | Description                             |
| ------------- | --------------------- | --------------------------------------- |
| `name`        | `String`              | Unique tool identifier used by the LLM  |
| `description` | `String`              | What the tool does (shown to the model) |
| `parameters`  | `List<ToolParameter>` | Input parameters the tool accepts       |
| `category`    | `String?`             | Optional grouping category              |

### ToolParameter

```kotlin theme={null}
data class ToolParameter(
    val name: String,
    val type: ToolParameterType,
    val description: String,
    val required: Boolean = false
)
```

| Property      | Type                | Description                                |
| ------------- | ------------------- | ------------------------------------------ |
| `name`        | `String`            | Parameter name                             |
| `type`        | `ToolParameterType` | Data type (`STRING`, `NUMBER`, `BOOLEAN`)  |
| `description` | `String`            | Parameter description (shown to the model) |
| `required`    | `Boolean`           | Whether the parameter is required          |

### ToolParameterType

| Value                       | Description       |
| --------------------------- | ----------------- |
| `ToolParameterType.STRING`  | String parameter  |
| `ToolParameterType.NUMBER`  | Numeric parameter |
| `ToolParameterType.BOOLEAN` | Boolean parameter |

### ToolCallingOptions

```kotlin theme={null}
data class ToolCallingOptions(
    val maxToolCalls: Int = 3,
    val autoExecute: Boolean = true,
    val temperature: Float = 0.7f,
    val maxTokens: Int = 512
)
```

| Property       | Type      | Default | Description                             |
| -------------- | --------- | ------- | --------------------------------------- |
| `maxToolCalls` | `Int`     | `3`     | Maximum tool invocations per generation |
| `autoExecute`  | `Boolean` | `true`  | Automatically execute tool calls        |
| `temperature`  | `Float`   | `0.7f`  | Creativity (0.0–2.0)                    |
| `maxTokens`    | `Int`     | `512`   | Maximum tokens to generate              |

### ToolCallingResult

| Property      | Type               | Description                                    |
| ------------- | ------------------ | ---------------------------------------------- |
| `text`        | `String`           | Final response text incorporating tool results |
| `toolCalls`   | `List<ToolCall>`   | All tool calls the model made                  |
| `toolResults` | `List<ToolResult>` | Execution results for each tool call           |

### ToolCall

| Property    | Type                     | Description                        |
| ----------- | ------------------------ | ---------------------------------- |
| `toolName`  | `String`                 | Name of the tool the model invoked |
| `arguments` | `Map<String, ToolValue>` | Arguments passed by the model      |

### ToolResult

| Property  | Type                      | Description                            |
| --------- | ------------------------- | -------------------------------------- |
| `result`  | `Map<String, ToolValue>?` | Return value from the tool executor    |
| `error`   | `String?`                 | Error message if execution failed      |
| `success` | `Boolean`                 | Whether the tool executed successfully |

### ToolValue

Factory methods for creating typed values:

| Method                    | Input    | Description                  |
| ------------------------- | -------- | ---------------------------- |
| `ToolValue.string(value)` | `String` | Creates a string tool value  |
| `ToolValue.number(value)` | `Double` | Creates a numeric tool value |

Accessors for reading values:

| Property            | Return Type | Description               |
| ------------------- | ----------- | ------------------------- |
| `value.stringValue` | `String?`   | Extracts the string value |

## Examples

### Weather Tool

```kotlin theme={null}
RunAnywhereToolCalling.registerTool(
    ToolDefinition(
        name = "get_weather",
        description = "Get current weather for a city",
        parameters = listOf(
            ToolParameter(
                name = "city",
                type = ToolParameterType.STRING,
                description = "City name",
                required = true
            )
        ),
        category = "Utility"
    )
) { args ->
    val city = args["city"]?.stringValue ?: "Unknown"
    mapOf(
        "temperature" to ToolValue.number(72.0),
        "condition" to ToolValue.string("sunny"),
        "humidity" to ToolValue.number(65.0)
    )
}
```

### Calculator Tool

```kotlin theme={null}
RunAnywhereToolCalling.registerTool(
    ToolDefinition(
        name = "calculate",
        description = "Evaluate a math expression and return the result",
        parameters = listOf(
            ToolParameter(
                name = "expression",
                type = ToolParameterType.STRING,
                description = "Math expression (e.g., '2 + 3 * 4')",
                required = true
            )
        ),
        category = "Utility"
    )
) { args ->
    val expr = args["expression"]?.stringValue ?: "0"
    try {
        val engine = javax.script.ScriptEngineManager().getEngineByName("js")
        val result = engine.eval(expr) as Number
        mapOf("result" to ToolValue.number(result.toDouble()))
    } catch (e: Exception) {
        mapOf("error" to ToolValue.string("Invalid expression: $expr"))
    }
}
```

### Current Time Tool

```kotlin theme={null}
RunAnywhereToolCalling.registerTool(
    ToolDefinition(
        name = "get_current_time",
        description = "Get the current date and time",
        parameters = emptyList(),
        category = "Utility"
    )
) { _ ->
    val formatter = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    val now = java.time.LocalDateTime.now().format(formatter)
    mapOf("datetime" to ToolValue.string(now))
}
```

### Multiple Tools Together

```kotlin theme={null}
fun registerAllTools() {
    // Register weather, calculator, and time tools (see above)
    registerWeatherTool()
    registerCalculatorTool()
    registerTimeTool()
}

suspend fun askWithTools(userPrompt: String): String {
    val options = ToolCallingOptions(
        maxToolCalls = 5,
        autoExecute = true,
        temperature = 0.5f,
        maxTokens = 1024
    )

    val result = RunAnywhereToolCalling.generateWithTools(userPrompt, options)
    return result.text
}

// The LLM will automatically choose which tools to call:
// "What's 15% of 250 and what time is it?" → calls calculate + get_current_time
```

### Jetpack Compose UI

A complete tool calling chat interface:

```kotlin theme={null}
@Composable
fun ToolCallingScreen() {
    var prompt by remember { mutableStateOf("") }
    var response by remember { mutableStateOf("") }
    var toolLog by remember { mutableStateOf("") }
    var isProcessing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        registerWeatherTool()
        registerCalculatorTool()
        registerTimeTool()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Tool Calling Demo", style = MaterialTheme.typography.headlineMedium)

        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = { Text("Ask something...") },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("e.g., What's the weather in Tokyo?") }
        )

        Button(
            onClick = {
                scope.launch {
                    isProcessing = true
                    response = ""
                    toolLog = ""

                    val options = ToolCallingOptions(
                        maxToolCalls = 3,
                        autoExecute = true,
                        temperature = 0.7f,
                        maxTokens = 512
                    )

                    val result = RunAnywhereToolCalling.generateWithTools(prompt, options)

                    response = result.text

                    toolLog = result.toolCalls.joinToString("\n") { call ->
                        "Called: ${call.toolName}(${call.arguments.entries.joinToString { "${it.key}=${it.value.stringValue}" }})"
                    }

                    if (result.toolResults.isNotEmpty()) {
                        toolLog += "\n\nResults:\n"
                        toolLog += result.toolResults.joinToString("\n") { tr ->
                            if (tr.success) "  OK: ${tr.result}" else "  Error: ${tr.error}"
                        }
                    }

                    isProcessing = false
                }
            },
            enabled = prompt.isNotBlank() && !isProcessing,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isProcessing) "Processing..." else "Ask with Tools")
        }

        if (response.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Response", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(response)
                }
            }
        }

        if (toolLog.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Tool Execution Log", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(toolLog, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
            }
        }
    }
}

private fun registerWeatherTool() {
    RunAnywhereToolCalling.registerTool(
        ToolDefinition(
            name = "get_weather",
            description = "Get current weather for a city",
            parameters = listOf(
                ToolParameter(
                    name = "city",
                    type = ToolParameterType.STRING,
                    description = "City name",
                    required = true
                )
            ),
            category = "Utility"
        )
    ) { args ->
        val city = args["city"]?.stringValue ?: "Unknown"
        mapOf(
            "temperature" to ToolValue.number(72.0),
            "condition" to ToolValue.string("sunny"),
            "city" to ToolValue.string(city)
        )
    }
}

private fun registerCalculatorTool() {
    RunAnywhereToolCalling.registerTool(
        ToolDefinition(
            name = "calculate",
            description = "Evaluate a math expression",
            parameters = listOf(
                ToolParameter(
                    name = "expression",
                    type = ToolParameterType.STRING,
                    description = "Math expression (e.g., '2 + 3 * 4')",
                    required = true
                )
            ),
            category = "Utility"
        )
    ) { args ->
        val expr = args["expression"]?.stringValue ?: "0"
        try {
            val engine = javax.script.ScriptEngineManager().getEngineByName("js")
            val result = engine.eval(expr) as Number
            mapOf("result" to ToolValue.number(result.toDouble()))
        } catch (e: Exception) {
            mapOf("error" to ToolValue.string("Invalid expression"))
        }
    }
}

private fun registerTimeTool() {
    RunAnywhereToolCalling.registerTool(
        ToolDefinition(
            name = "get_current_time",
            description = "Get the current date and time",
            parameters = emptyList(),
            category = "Utility"
        )
    ) { _ ->
        val formatter = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        val now = java.time.LocalDateTime.now().format(formatter)
        mapOf("datetime" to ToolValue.string(now))
    }
}
```

## Error Handling

```kotlin theme={null}
try {
    val result = RunAnywhereToolCalling.generateWithTools(prompt, options)

    // Check individual tool results for errors
    result.toolResults.forEach { toolResult ->
        if (!toolResult.success) {
            Log.w("ToolCalling", "Tool failed: ${toolResult.error}")
        }
    }

    displayResponse(result.text)
} catch (e: Exception) {
    when {
        e.message?.contains("model not loaded") == true -> {
            showError("Please load an LLM model before using tool calling.")
        }
        e.message?.contains("no tools registered") == true -> {
            showError("Register at least one tool before calling generateWithTools.")
        }
        else -> {
            showError("Tool calling error: ${e.message}")
        }
    }
}
```

<Warning>
  Tool executors run synchronously in the generation loop. Avoid long-running operations (network
  calls, heavy I/O) inside tool executors — they will block inference until complete.
</Warning>

## Best Practices

<Tip>
  * **Write clear descriptions** — the LLM uses `description` fields to decide when and how to call
    tools. Be specific about inputs and outputs. - **Keep tool responses small** — return only the
    data the LLM needs to formulate a response. Large payloads waste context window tokens. - **Set
    `maxToolCalls` conservatively** — prevents runaway loops where the model repeatedly calls tools. -
    **Validate arguments** — always handle missing or malformed arguments with defaults or error
    values rather than throwing exceptions. - **Use categories** — grouping tools by `category` helps
    organize related functionality.
</Tip>

## Related

<CardGroup>
  <Card title="LLM Generation" icon="brain" href="/kotlin/llm/generate">
    Text generation
  </Card>

  <Card title="VLM" icon="eye" href="/kotlin/vlm">
    Vision Language Models
  </Card>

  <Card title="System Prompts" icon="robot" href="/kotlin/llm/system-prompts">
    Control AI behavior
  </Card>

  <Card title="Error Handling" icon="triangle-exclamation" href="/kotlin/error-handling">
    Error handling patterns
  </Card>
</CardGroup>



# Streaming TTS
Source: https://docs.runanywhere.ai/kotlin/tts/stream

Stream audio synthesis for long text with lower latency

Stream audio chunks as they are synthesized, enabling playback to start before the full synthesis completes.

## Streaming Synthesis

```kotlin theme={null}
val longText = """
    This is a very long text that will be synthesized in chunks.
    Each chunk will be delivered as soon as it's ready,
    allowing playback to start immediately without waiting
    for the entire synthesis to complete.
""".trimIndent()

RunAnywhere.synthesizeStream(
    text = longText,
    options = TTSOptions(rate = 1.0f),
    onAudioChunk = { chunk ->
        // Play each chunk as it arrives
        audioPlayer.enqueue(chunk)
    }
)
```

## Example: Streaming Audio Player

```kotlin theme={null}
class StreamingAudioPlayer {
    private val audioQueue = ConcurrentLinkedQueue<ByteArray>()
    private var isPlaying = false

    fun enqueue(audioChunk: ByteArray) {
        audioQueue.add(audioChunk)
        if (!isPlaying) {
            startPlayback()
        }
    }

    private fun startPlayback() {
        isPlaying = true
        CoroutineScope(Dispatchers.IO).launch {
            while (audioQueue.isNotEmpty() || isPlaying) {
                val chunk = audioQueue.poll()
                if (chunk != null) {
                    playChunk(chunk)
                } else {
                    delay(10) // Wait for more chunks
                }
            }
        }
    }

    private fun playChunk(chunk: ByteArray) {
        // Play audio chunk using AudioTrack
    }

    fun stop() {
        isPlaying = false
        audioQueue.clear()
    }
}
```

## Example: Chat Response with Streaming TTS

```kotlin theme={null}
class ChatViewModel : ViewModel() {
    private val audioPlayer = StreamingAudioPlayer()

    fun sendMessageAndSpeak(prompt: String) {
        viewModelScope.launch {
            // Generate text with streaming
            val streamResult = RunAnywhere.generateStreamWithMetrics(prompt)

            // Collect full response for TTS
            val fullResponse = StringBuilder()
            streamResult.stream.collect { token ->
                fullResponse.append(token)
                _displayText.value += token
            }

            // Stream synthesize the full response
            RunAnywhere.synthesizeStream(
                text = fullResponse.toString(),
                options = TTSOptions(),
                onAudioChunk = { chunk ->
                    audioPlayer.enqueue(chunk)
                }
            )
        }
    }
}
```

## Stop Synthesis

Cancel ongoing synthesis:

```kotlin theme={null}
// Stop synthesis mid-stream
RunAnywhere.stopSynthesis()
```

## When to Use Streaming

| Scenario                     | Recommended          |
| ---------------------------- | -------------------- |
| Short text (under 100 chars) | `synthesize()`       |
| Long text (over 200 chars)   | `synthesizeStream()` |
| Real-time chat responses     | `synthesizeStream()` |
| Pre-cached audio             | `synthesize()`       |

<Tip>
  Streaming synthesis reduces time-to-first-audio for long text: - **Regular synthesis**: Wait for
  full synthesis, then play - **Streaming synthesis**: Start playing after first chunk (\~100ms)
</Tip>

## Performance Characteristics

| Text Length | Regular Synthesis | Streaming First Audio |
| ----------- | ----------------- | --------------------- |
| 50 chars    | \~100ms           | \~100ms               |
| 200 chars   | \~400ms           | \~100ms               |
| 500 chars   | \~1000ms          | \~100ms               |
| 1000 chars  | \~2000ms          | \~100ms               |



# synthesize()
Source: https://docs.runanywhere.ai/kotlin/tts/synthesize

Convert text to natural-sounding speech

Synthesize text into audio using on-device neural TTS models.

## Basic Synthesis

```kotlin theme={null}
// Load a TTS voice first
RunAnywhere.loadTTSVoice("en-us-default")

// Synthesize text to audio
val output = RunAnywhere.synthesize(
    text = "Hello, welcome to RunAnywhere!",
    options = TTSOptions(rate = 1.0f, pitch = 1.0f)
)

// Play the audio
val audioTrack = createAudioTrack(output.format, output.audioData)
audioTrack.play()
```

## Simple Speak API

For convenience, use `speak()` which handles synthesis and playback:

```kotlin theme={null}
// Speak text aloud (handles audio playback automatically)
val result = RunAnywhere.speak(
    text = "Hello, this is a test message",
    options = TTSOptions(rate = 1.0f)
)

println("Duration: ${result.duration}s")
```

## TTSOutput

The synthesis result object:

| Property            | Type                         | Description                   |
| ------------------- | ---------------------------- | ----------------------------- |
| `audioData`         | `ByteArray`                  | Synthesized audio bytes       |
| `format`            | `AudioFormat`                | Audio format (PCM, WAV, etc.) |
| `duration`          | `Double`                     | Duration in seconds           |
| `phonemeTimestamps` | `List<TTSPhonemeTimestamp>?` | Phoneme timing                |
| `metadata`          | `TTSSynthesisMetadata`       | Processing metrics            |

## TTSOptions

Customize voice synthesis:

```kotlin theme={null}
data class TTSOptions(
    val voice: String? = null,        // Voice ID (uses loaded voice if null)
    val language: String = "en-US",   // Language code
    val rate: Float = 1.0f,           // Speed (0.0-2.0)
    val pitch: Float = 1.0f,          // Pitch (0.0-2.0)
    val volume: Float = 1.0f,         // Volume (0.0-1.0)
    val audioFormat: AudioFormat = AudioFormat.PCM,
    val sampleRate: Int = 22050,
    val useSSML: Boolean = false      // Enable SSML markup
)
```

## Example: Custom Voice Settings

```kotlin theme={null}
val output = RunAnywhere.synthesize(
    text = "The quick brown fox jumps over the lazy dog.",
    options = TTSOptions(
        rate = 0.8f,    // Slower speech
        pitch = 1.2f,   // Higher pitch
        volume = 0.9f
    )
)
```

## Example: Playing Audio with AudioTrack

```kotlin theme={null}
suspend fun playAudio(audioData: ByteArray, sampleRate: Int = 22050) {
    val audioTrack = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        .setAudioFormat(
            android.media.AudioFormat.Builder()
                .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO)
                .build()
        )
        .setBufferSizeInBytes(audioData.size)
        .setTransferMode(AudioTrack.MODE_STATIC)
        .build()

    audioTrack.write(audioData, 0, audioData.size)
    audioTrack.play()
}
```

## Example: Text-to-Speech ViewModel

```kotlin theme={null}
class TTSViewModel : ViewModel() {
    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking

    init {
        viewModelScope.launch {
            // Load TTS voice on init
            RunAnywhere.loadTTSVoice("en-us-default")
        }
    }

    fun speak(text: String) {
        viewModelScope.launch {
            _isSpeaking.value = true
            try {
                RunAnywhere.speak(text, TTSOptions(rate = 1.0f))
            } finally {
                _isSpeaking.value = false
            }
        }
    }

    fun stopSpeaking() {
        viewModelScope.launch {
            RunAnywhere.stopSpeaking()
            _isSpeaking.value = false
        }
    }
}
```

## Check Speaking Status

```kotlin theme={null}
// Check if currently speaking
val isSpeaking = RunAnywhere.isSpeaking()

// Stop current playback
RunAnywhere.stopSpeaking()
```

## Synthesis Metadata

```kotlin theme={null}
val output = RunAnywhere.synthesize(text, options)

println("Voice: ${output.metadata.voice}")
println("Language: ${output.metadata.language}")
println("Processing time: ${output.metadata.processingTime}s")
println("Characters: ${output.metadata.characterCount}")
println("Speed: ${output.metadata.charactersPerSecond} char/s")
```



# Voices
Source: https://docs.runanywhere.ai/kotlin/tts/voices

Discover and use TTS voices

## List Available Voices

```kotlin theme={null}
val voices = RunAnywhere.availableTTSVoices()
voices.forEach { voiceId ->
    println(voiceId)
}
```

## Load a Voice

```kotlin theme={null}
// Load a specific voice
RunAnywhere.loadTTSVoice("en-us-default")

// Check if voice is loaded
val isLoaded = RunAnywhere.isTTSVoiceLoaded()

// Get current voice ID
val currentVoice = RunAnywhere.currentTTSVoiceId

// Unload when done
RunAnywhere.unloadTTSVoice()
```

## Voice Configuration

Customize voice parameters in TTSOptions:

```kotlin theme={null}
val options = TTSOptions(
    voice = "en-US-Neural2-F",   // Specific voice ID
    rate = 0.8f,                  // 0.0-2.0, slower speed
    pitch = 1.3f,                 // 0.0-2.0, higher pitch
    volume = 1.0f                 // 0.0-1.0
)

val output = RunAnywhere.synthesize("Hello world", options)
```

## Rate, Pitch, and Volume

| Parameter | Range   | Default | Effect                                              |
| --------- | ------- | ------- | --------------------------------------------------- |
| `rate`    | 0.0-2.0 | 1.0     | Speech speed (0.5 = half speed, 2.0 = double speed) |
| `pitch`   | 0.0-2.0 | 1.0     | Voice pitch (lower = deeper, higher = lighter)      |
| `volume`  | 0.0-1.0 | 1.0     | Audio volume                                        |

## Example: Voice Selector

```kotlin theme={null}
class VoiceSelectorViewModel : ViewModel() {
    private val _availableVoices = MutableStateFlow<List<String>>(emptyList())
    val availableVoices: StateFlow<List<String>> = _availableVoices

    private val _selectedVoice = MutableStateFlow<String?>(null)
    val selectedVoice: StateFlow<String?> = _selectedVoice

    init {
        viewModelScope.launch {
            _availableVoices.value = RunAnywhere.availableTTSVoices()
        }
    }

    fun selectVoice(voiceId: String) {
        viewModelScope.launch {
            RunAnywhere.loadTTSVoice(voiceId)
            _selectedVoice.value = voiceId
        }
    }

    fun previewVoice(voiceId: String) {
        viewModelScope.launch {
            RunAnywhere.loadTTSVoice(voiceId)
            RunAnywhere.speak(
                "Hello! This is a preview of the selected voice.",
                TTSOptions(rate = 1.0f)
            )
        }
    }
}
```

## Sherpa-ONNX Voices

The SDK uses Sherpa-ONNX for neural TTS. Available voice packs include:

| Voice ID        | Language     | Description           |
| --------------- | ------------ | --------------------- |
| `en-us-default` | English (US) | Default English voice |
| `en-gb-default` | English (UK) | British English voice |
| `de-de-default` | German       | German voice          |
| `fr-fr-default` | French       | French voice          |
| `es-es-default` | Spanish      | Spanish voice         |

<Note>
  Voice availability depends on downloaded voice models. Use `availableTTSVoices()` to see what's
  available on the device.
</Note>

## Download Additional Voices

Register and download additional TTS voice models:

```kotlin theme={null}
// Register a TTS voice model
val voiceModel = RunAnywhere.registerModel(
    name = "Piper English Amy",
    url = "https://example.com/piper-en-us-amy.onnx",
    framework = InferenceFramework.ONNX,
    modality = ModelCategory.SPEECH_SYNTHESIS
)

// Download the voice
RunAnywhere.downloadModel(voiceModel.id).collect { progress ->
    println("Downloading: ${(progress.progress * 100).toInt()}%")
}

// Load and use
RunAnywhere.loadTTSVoice(voiceModel.id)
```

## Best Practices

<Tip>
  * **Preload voices** at app startup for instant TTS - **Use streaming** for long text to reduce
    latency - **Cache common phrases** as audio files for fastest playback - **Match voice language**
    to content language for best quality
</Tip>



# Voice Activity Detection
Source: https://docs.runanywhere.ai/kotlin/vad

Detect when users start and stop speaking

Voice Activity Detection (VAD) identifies speech segments in audio streams, enabling responsive voice interfaces.

## Basic Usage

```kotlin theme={null}
// Detect speech in audio data
val audioData: ByteArray = // ... from recording
val result = RunAnywhere.detectVoiceActivity(audioData)

if (result.hasSpeech) {
    println("Speech detected!")
    println("Confidence: ${result.confidence}")
}
```

## VADResult

| Property        | Type      | Description                    |
| --------------- | --------- | ------------------------------ |
| `hasSpeech`     | `Boolean` | Whether speech was detected    |
| `confidence`    | `Float`   | Detection confidence (0.0-1.0) |
| `speechStartMs` | `Long?`   | Start time of speech segment   |
| `speechEndMs`   | `Long?`   | End time of speech segment     |
| `frameIndex`    | `Int`     | Audio frame index              |
| `timestamp`     | `Long`    | Detection timestamp            |

## Configure VAD

Customize detection sensitivity:

```kotlin theme={null}
RunAnywhere.configureVAD(VADConfiguration(
    threshold = 0.5f,              // Detection threshold (0.0-1.0)
    minSpeechDurationMs = 250,     // Minimum speech duration
    minSilenceDurationMs = 300,    // Silence before speech end
    sampleRate = 16000,            // Audio sample rate
    frameSizeMs = 30               // Frame size for processing
))
```

## VADConfiguration

```kotlin theme={null}
data class VADConfiguration(
    val threshold: Float = 0.5f,
    val minSpeechDurationMs: Int = 250,
    val minSilenceDurationMs: Int = 300,
    val sampleRate: Int = 16000,
    val frameSizeMs: Int = 30
)
```

| Parameter              | Default | Description                                     |
| ---------------------- | ------- | ----------------------------------------------- |
| `threshold`            | 0.5     | Higher = less sensitive (fewer false positives) |
| `minSpeechDurationMs`  | 250     | Ignore speech shorter than this                 |
| `minSilenceDurationMs` | 300     | Silence needed to end speech                    |
| `sampleRate`           | 16000   | Audio sample rate                               |
| `frameSizeMs`          | 30      | Frame duration for processing                   |

## Streaming VAD

Process continuous audio with Kotlin Flows:

```kotlin theme={null}
// Create a flow of audio samples from microphone
val audioSamplesFlow: Flow<FloatArray> = microphoneManager.audioFlow

// Stream VAD results
RunAnywhere.streamVAD(audioSamplesFlow)
    .collect { result ->
        if (result.hasSpeech) {
            updateUI(state = "Speaking...")
        } else {
            updateUI(state = "Listening...")
        }
    }
```

## Calibrate with Ambient Noise

Improve accuracy by calibrating with ambient noise:

```kotlin theme={null}
// Record a few seconds of ambient noise
val ambientAudio = recordAmbientNoise(durationMs = 2000)

// Calibrate VAD
RunAnywhere.calibrateVAD(ambientAudio)
```

## Example: Voice Recording with VAD

```kotlin theme={null}
class VoiceRecorderViewModel : ViewModel() {
    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking

    private val audioBuffer = mutableListOf<FloatArray>()

    fun startListening(audioFlow: Flow<FloatArray>) {
        viewModelScope.launch {
            _isListening.value = true

            // Configure VAD
            RunAnywhere.configureVAD(VADConfiguration(
                threshold = 0.5f,
                minSpeechDurationMs = 300,
                minSilenceDurationMs = 500
            ))

            // Stream VAD
            RunAnywhere.streamVAD(audioFlow)
                .collect { result ->
                    _isSpeaking.value = result.hasSpeech

                    if (result.hasSpeech) {
                        // Buffer audio during speech
                        // (actual audio capture would be handled separately)
                    } else if (audioBuffer.isNotEmpty()) {
                        // Speech ended - process buffered audio
                        processRecordedAudio()
                    }
                }
        }
    }

    fun stopListening() {
        viewModelScope.launch {
            _isListening.value = false
            RunAnywhere.resetVAD()
        }
    }

    private suspend fun processRecordedAudio() {
        // Convert buffer to ByteArray and transcribe
        val audioData = audioBuffer.toByteArray()
        val transcription = RunAnywhere.transcribe(audioData)
        _transcription.value = transcription
        audioBuffer.clear()
    }
}
```

## VAD Statistics

Get current VAD performance metrics:

```kotlin theme={null}
val stats = RunAnywhere.getVADStatistics()
println("Total frames processed: ${stats.framesProcessed}")
println("Speech frames: ${stats.speechFrames}")
println("Current state: ${stats.currentState}")
```

## Reset VAD

Clear VAD state for a fresh start:

```kotlin theme={null}
RunAnywhere.resetVAD()
```

## Best Practices

<Tip>
  **Calibration**: Always calibrate VAD with ambient noise for best results in noisy environments.

  **Threshold tuning**:

  * Quiet environment: threshold = 0.3-0.5
  * Noisy environment: threshold = 0.6-0.8

  **Buffer management**: Use VAD to determine when to start/stop recording, but buffer audio slightly before speech detection for complete captures.
</Tip>



# Vision Language Models
Source: https://docs.runanywhere.ai/kotlin/vlm

Multimodal image + text inference on Android devices

## Overview

The VLM (Vision Language Model) module enables on-device multimodal inference — feed an image and a text prompt to get descriptions, answers, or analysis. VLM runs entirely on the device using llama.cpp with no data leaving the phone.

```mermaid theme={null}
graph LR
    A(Image Source) --> B(VLMImage)
    B --> C(processImageStream)
    C --> D("Flow&lt;String&gt;")
    D --> E(UI / Display)

    style A fill:#334155,color:#fff,stroke:#334155
    style B fill:#475569,color:#fff,stroke:#475569
    style C fill:#ff6900,color:#fff,stroke:#ff6900
    style D fill:#fb2c36,color:#fff,stroke:#fb2c36
    style E fill:#334155,color:#fff,stroke:#334155
```

## Package Imports

```kotlin theme={null}
import com.runanywhere.sdk.public.RunAnywhere
import com.runanywhere.sdk.public.extensions.VLM.VLMGenerationOptions
import com.runanywhere.sdk.public.extensions.VLM.VLMImage
import com.runanywhere.sdk.public.extensions.cancelVLMGeneration
import com.runanywhere.sdk.public.extensions.processImageStream
```

Model registration types come from the core SDK:

```kotlin theme={null}
import com.runanywhere.sdk.public.ModelFileDescriptor
import com.runanywhere.sdk.public.InferenceFramework
import com.runanywhere.sdk.public.ModelCategory
```

## Basic Usage

```kotlin theme={null}
val image = VLMImage.fromFilePath("/data/user/0/com.example/cache/photo.jpg")
val options = VLMGenerationOptions(maxTokens = 300)

var description = ""
RunAnywhere.processImageStream(image, "Describe this image.", options)
    .collect { token ->
        description += token
        updateUI(description)
    }
```

`processImageStream` returns a `Flow<String>` where each emission is a single token, enabling real-time streaming display.

## Model Setup

### Register a VLM Model

VLM models require **two files**: the main model GGUF and a multimodal projector (`mmproj`) GGUF. Register them using `registerMultiFileModel`:

```kotlin theme={null}
RunAnywhere.registerMultiFileModel(
    id = "smolvlm-256m-instruct",
    name = "SmolVLM 256M Instruct",
    files = listOf(
        ModelFileDescriptor(
            url = "https://huggingface.co/ggml-org/SmolVLM-256M-Instruct-GGUF/resolve/main/SmolVLM-256M-Instruct-Q8_0.gguf",
            filename = "SmolVLM-256M-Instruct-Q8_0.gguf"
        ),
        ModelFileDescriptor(
            url = "https://huggingface.co/ggml-org/SmolVLM-256M-Instruct-GGUF/resolve/main/mmproj-SmolVLM-256M-Instruct-f16.gguf",
            filename = "mmproj-SmolVLM-256M-Instruct-f16.gguf"
        ),
    ),
    framework = InferenceFramework.LLAMA_CPP,
    modality = ModelCategory.MULTIMODAL,
    memoryRequirement = 365_000_000L
)
```

### Load and Unload

```kotlin theme={null}
RunAnywhere.loadVLMModel("smolvlm-256m-instruct")

// Check model state
if (RunAnywhere.isVLMModelLoaded) {
    // Ready for inference
}

// Unload when done
try {
    RunAnywhere.unloadVLMModel()
} catch (e: Exception) {
    // Safe to ignore — model may already be unloaded
}
```

<Warning>
  `unloadVLMModel()` can throw if the model is not currently loaded. Always wrap it in a try/catch
  block.
</Warning>

## API Reference

### VLMImage

| Factory Method                | Parameters     | Description                                   |
| ----------------------------- | -------------- | --------------------------------------------- |
| `VLMImage.fromFilePath(path)` | `path: String` | Creates a VLM image from an on-disk file path |

<Note>
  `VLMImage.fromFilePath()` requires a **file system path**, not a content URI. If you're using
  Android's photo picker or `ACTION_OPEN_DOCUMENT`, you must first copy the image to a temporary
  file. See the [image picker example](#jetpack-compose-with-image-picker) below.
</Note>

### VLMGenerationOptions

```kotlin theme={null}
data class VLMGenerationOptions(
    val maxTokens: Int = 512
)
```

| Parameter   | Type  | Default | Description                          |
| ----------- | ----- | ------- | ------------------------------------ |
| `maxTokens` | `Int` | `512`   | Maximum number of tokens to generate |

### processImageStream

```kotlin theme={null}
fun RunAnywhere.processImageStream(
    image: VLMImage,
    prompt: String,
    options: VLMGenerationOptions
): Flow<String>
```

Returns a `Flow<String>` that emits one token at a time. Collect the flow to build up the full response incrementally.

| Parameter | Type                   | Description               |
| --------- | ---------------------- | ------------------------- |
| `image`   | `VLMImage`             | Image to analyze          |
| `prompt`  | `String`               | Text prompt for the model |
| `options` | `VLMGenerationOptions` | Generation configuration  |

### cancelVLMGeneration

```kotlin theme={null}
fun RunAnywhere.cancelVLMGeneration()
```

Cancels the current VLM generation. Safe to call even if no generation is in progress.

### Model State

| Property / Method              | Type                 | Description                               |
| ------------------------------ | -------------------- | ----------------------------------------- |
| `RunAnywhere.isVLMModelLoaded` | `Boolean` (property) | Whether a VLM model is currently loaded   |
| `RunAnywhere.loadVLMModel(id)` | `suspend`            | Loads a registered VLM model by ID        |
| `RunAnywhere.unloadVLMModel()` | `suspend`            | Unloads the current VLM model (can throw) |

<Warning>
  `isVLMModelLoaded` is a **property**, not a suspend function. Unlike other model checks in the SDK (e.g., `isLLMModelLoaded()`), you access it directly without calling it.

  ```kotlin theme={null}
  // Correct
  if (RunAnywhere.isVLMModelLoaded) { ... }

  // Incorrect — will not compile
  if (RunAnywhere.isVLMModelLoaded()) { ... }
  ```
</Warning>

### Model Registration

```kotlin theme={null}
fun RunAnywhere.registerMultiFileModel(
    id: String,
    name: String,
    files: List<ModelFileDescriptor>,
    framework: InferenceFramework,
    modality: ModelCategory,
    memoryRequirement: Long
)
```

| Parameter           | Type                        | Description                                    |
| ------------------- | --------------------------- | ---------------------------------------------- |
| `id`                | `String`                    | Unique model identifier                        |
| `name`              | `String`                    | Human-readable model name                      |
| `files`             | `List<ModelFileDescriptor>` | Model GGUF + mmproj GGUF (order matters)       |
| `framework`         | `InferenceFramework`        | Must be `InferenceFramework.LLAMA_CPP` for VLM |
| `modality`          | `ModelCategory`             | Must be `ModelCategory.MULTIMODAL` for VLM     |
| `memoryRequirement` | `Long`                      | Estimated memory usage in bytes                |

## Examples

### Jetpack Compose with Image Picker

A complete example showing image selection, VLM processing, and streaming token display:

```kotlin theme={null}
@Composable
fun VLMScreen() {
    val context = LocalContext.current
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var description by remember { mutableStateOf("") }
    var isProcessing by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf("Describe this image in detail.") }
    val scope = rememberCoroutineScope()

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> selectedImageUri = uri }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        selectedImageUri?.let { uri ->
            AsyncImage(
                model = uri,
                contentDescription = "Selected image",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop
            )
        }

        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = { Text("Prompt") },
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) {
                Text("Pick Image")
            }

            Button(
                onClick = {
                    val uri = selectedImageUri ?: return@Button
                    scope.launch {
                        isProcessing = true
                        description = ""

                        val tempFile = saveUriToTempFile(context, uri)
                        if (tempFile != null) {
                            val vlmImage = VLMImage.fromFilePath(tempFile.absolutePath)
                            val options = VLMGenerationOptions(maxTokens = 300)

                            RunAnywhere.processImageStream(vlmImage, prompt, options)
                                .collect { token -> description += token }
                        } else {
                            description = "Error: Could not load image."
                        }

                        isProcessing = false
                    }
                },
                enabled = selectedImageUri != null && !isProcessing
                    && RunAnywhere.isVLMModelLoaded
            ) {
                Text(if (isProcessing) "Analyzing..." else "Describe")
            }

            if (isProcessing) {
                Button(onClick = { RunAnywhere.cancelVLMGeneration() }) {
                    Text("Cancel")
                }
            }
        }

        if (description.isNotEmpty()) {
            Text(
                text = description,
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            )
        }
    }
}

private fun saveUriToTempFile(context: Context, uri: Uri): File? {
    return try {
        val inputStream = context.contentResolver.openInputStream(uri) ?: return null
        val tempFile = File.createTempFile("vlm_", ".jpg", context.cacheDir)
        tempFile.outputStream().use { output -> inputStream.copyTo(output) }
        inputStream.close()
        tempFile
    } catch (e: Exception) {
        null
    }
}
```

<Tip>
  The `saveUriToTempFile` helper is essential when using Android's photo picker. Content URIs from
  `PickVisualMedia` cannot be passed directly to `VLMImage.fromFilePath()` — you must first write
  the image to a temporary JPEG file on disk.
</Tip>

### Batch Image Description

```kotlin theme={null}
suspend fun describeImages(paths: List<String>): List<String> {
    val options = VLMGenerationOptions(maxTokens = 100)

    return paths.map { path ->
        var result = ""
        val image = VLMImage.fromFilePath(path)
        RunAnywhere.processImageStream(image, "Describe briefly.", options)
            .collect { token -> result += token }
        result
    }
}
```

## Error Handling

```kotlin theme={null}
try {
    RunAnywhere.processImageStream(vlmImage, prompt, options)
        .collect { token -> description += token }
} catch (e: Exception) {
    when {
        e.message?.contains("model not loaded") == true -> {
            // Load the model first
            RunAnywhere.loadVLMModel("smolvlm-256m-instruct")
        }
        e.message?.contains("file not found") == true -> {
            // Image path is invalid
            showError("Could not find image file")
        }
        else -> {
            showError("VLM error: ${e.message}")
        }
    }
}
```

## Supported Models

| Model                  | Architecture | Size    | Memory | Quality                       |
| ---------------------- | ------------ | ------- | ------ | ----------------------------- |
| **SmolVLM 256M Q8\_0** | SmolVLM      | \~300MB | 365MB  | Good — ultra-compact, fastest |
| SmolVLM 500M Q8\_0     | SmolVLM      | \~500MB | 550MB  | Good                          |
| Qwen2-VL 2B Q4\_K\_M   | Qwen2VL      | \~1.5GB | 1.8GB  | Better                        |
| LLaVA 7B Q4\_0         | LLaVA        | \~4GB   | 5GB    | Best                          |

## Performance Tips

<Tip>
  * **Start with SmolVLM 256M** — smallest multimodal model, fast and memory-efficient - **Limit
    `maxTokens`** — use 50-100 for quick descriptions, 300+ for detailed analysis - **Cancel long
    generations** — call `cancelVLMGeneration()` if the user navigates away - **Unload when idle** —
    VLM models consume significant memory; unload if the user switches to a different feature -
    **Pre-copy images** — save content URIs to temp files before starting VLM inference to avoid
    blocking on I/O during generation
</Tip>

## Related

<CardGroup>
  <Card title="LLM Generation" icon="brain" href="/kotlin/llm/generate">
    Text-only generation
  </Card>

  <Card title="LLM Streaming" icon="bars-staggered" href="/kotlin/llm/stream">
    Streaming text generation
  </Card>

  <Card title="Tool Calling" icon="wrench" href="/kotlin/tool-calling">
    Function calling with LLMs
  </Card>

  <Card title="Best Practices" icon="star" href="/kotlin/best-practices">
    Performance optimization
  </Card>
</CardGroup>



# Voice Agent
Source: https://docs.runanywhere.ai/kotlin/voice-agent

Complete voice conversation pipeline

## Overview

The Voice Agent orchestrates the complete voice interaction pipeline: **VAD → STT → LLM → TTS**. This enables full conversational AI with a single API.

```mermaid theme={null}
graph LR
    A(User Speaks) --> B(VAD)
    B --> C(STT)
    C --> D(LLM)
    D --> E(TTS)
    E --> F(Audio Out)

    style A fill:#334155,color:#fff,stroke:#334155
    style B fill:#ff6900,color:#fff,stroke:#ff6900
    style C fill:#ff6900,color:#fff,stroke:#ff6900
    style D fill:#ff6900,color:#fff,stroke:#ff6900
    style E fill:#ff6900,color:#fff,stroke:#ff6900
    style F fill:#334155,color:#fff,stroke:#334155
```

## Prerequisites

All three models (LLM + STT + TTS) must be loaded before starting a voice session:

```kotlin theme={null}
RunAnywhere.loadLLMModel("smollm2-360m-instruct-q8_0")
RunAnywhere.loadSTTModel("sherpa-onnx-whisper-tiny.en")
RunAnywhere.loadTTSVoice("vits-piper-en_US-lessac-medium")

// Verify readiness
val ready = RunAnywhere.isVoiceAgentReady()
```

## VoiceSessionConfig

```kotlin theme={null}
import com.runanywhere.sdk.public.extensions.VoiceAgent.VoiceSessionConfig

val config = VoiceSessionConfig(
    silenceDuration = 1.5,       // Seconds of silence before processing
    speechThreshold = 0.1f,      // Audio level threshold for speech detection
    autoPlayTTS = false,         // If true, SDK handles TTS playback
    continuousMode = true        // Auto-resume listening after each turn
)
```

## Stream Voice Session

The voice session takes a `Flow<ByteArray>` of audio data and returns a `Flow<VoiceSessionEvent>`:

```kotlin theme={null}
import com.runanywhere.sdk.public.extensions.VoiceAgent.VoiceSessionEvent
import com.runanywhere.sdk.public.extensions.streamVoiceSession

lifecycleScope.launch {
    RunAnywhere.streamVoiceSession(audioFlow, config)
        .collect { event ->
            when (event) {
                is VoiceSessionEvent.Started -> {
                    updateUI("Session started")
                }
                is VoiceSessionEvent.Listening -> {
                    updateAudioLevel(event.audioLevel)
                }
                is VoiceSessionEvent.SpeechStarted -> {
                    updateUI("Speech detected...")
                }
                is VoiceSessionEvent.Processing -> {
                    updateUI("Processing...")
                }
                is VoiceSessionEvent.Transcribed -> {
                    updateUI("You: ${event.text}")
                }
                is VoiceSessionEvent.Responded -> {
                    updateUI("AI: ${event.text}")
                }
                is VoiceSessionEvent.Speaking -> {
                    updateUI("Speaking...")
                }
                is VoiceSessionEvent.TurnCompleted -> {
                    event.audio?.let { playAudio(it) }
                }
                is VoiceSessionEvent.Stopped -> {
                    updateUI("Session ended")
                }
                is VoiceSessionEvent.Error -> {
                    showError(event.message)
                }
            }
        }
}
```

## VoiceSessionEvent

```kotlin theme={null}
sealed class VoiceSessionEvent {
    object Started : VoiceSessionEvent()
    data class Listening(val audioLevel: Float) : VoiceSessionEvent()
    object SpeechStarted : VoiceSessionEvent()
    object Processing : VoiceSessionEvent()
    data class Transcribed(val text: String) : VoiceSessionEvent()
    data class Responded(val text: String) : VoiceSessionEvent()
    object Speaking : VoiceSessionEvent()
    data class TurnCompleted(val audio: ByteArray?) : VoiceSessionEvent()
    object Stopped : VoiceSessionEvent()
    data class Error(val message: String) : VoiceSessionEvent()
}
```

## Providing Audio Input

The voice session expects a `Flow<ByteArray>` of 16kHz mono PCM 16-bit audio in \~100ms chunks. Use Kotlin's `callbackFlow` with Android's `AudioRecord`:

```kotlin theme={null}
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

val audioFlow = callbackFlow<ByteArray> {
    val bufferSize = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    val recorder = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize)
    recorder.startRecording()

    val buffer = ByteArray(1600) // 100ms at 16kHz
    while (isActive) {
        val read = recorder.read(buffer, 0, buffer.size)
        if (read > 0) trySend(buffer.copyOf(read))
    }

    awaitClose { recorder.stop(); recorder.release() }
}
```

## Example: Complete Voice Assistant

```kotlin theme={null}
class VoiceAssistantActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_voice_assistant)

        lifecycleScope.launch {
            // Configure voice agent
            RunAnywhere.configureVoiceAgent(VoiceAgentConfiguration(
                sttModelId = "whisper-tiny",
                llmModelId = "qwen-0.5b",
                ttsVoiceId = "en-us-default",
                systemPrompt = """
                    You are a helpful voice assistant.
                    Keep responses under 2 sentences.
                    Be friendly and conversational.
                """.trimIndent()
            ))

            // Check if ready
            if (!RunAnywhere.isVoiceAgentReady()) {
                showMessage("Loading models...")
                RunAnywhere.initializeVoiceAgentWithLoadedModels()
            }
        }

        startButton.setOnClickListener {
            startVoiceSession()
        }

        stopButton.setOnClickListener {
            lifecycleScope.launch {
                RunAnywhere.stopVoiceSession()
            }
        }
    }

    private fun startVoiceSession() {
        lifecycleScope.launch {
            RunAnywhere.startVoiceSession()
                .collect { event ->
                    runOnUiThread {
                        when (event) {
                            is VoiceSessionEvent.Listening -> {
                                statusText.text = "🎤 Listening..."
                                micButton.setColorFilter(Color.RED)
                            }
                            is VoiceSessionEvent.Transcribed -> {
                                transcriptionText.text = event.text
                            }
                            is VoiceSessionEvent.Thinking -> {
                                statusText.text = "🤔 Thinking..."
                            }
                            is VoiceSessionEvent.Responded -> {
                                responseText.text = event.text
                            }
                            is VoiceSessionEvent.Speaking -> {
                                statusText.text = "🔊 Speaking..."
                            }
                            is VoiceSessionEvent.Idle -> {
                                statusText.text = "Ready"
                                micButton.clearColorFilter()
                            }
                            is VoiceSessionEvent.Error -> {
                                Toast.makeText(this@VoiceAssistantActivity,
                                    event.message, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
        }
    }
}
```

## Component States

Check individual component readiness:

```kotlin theme={null}
val states = RunAnywhere.voiceAgentComponentStates()
println("STT ready: ${states.sttReady}")
println("LLM ready: ${states.llmReady}")
println("TTS ready: ${states.ttsReady}")
println("VAD ready: ${states.vadReady}")
```

## Performance Optimization

<Tip>
  **Minimize total latency:** Use smaller models (whisper-tiny, 0.5B LLM), enable streaming for both
  LLM and TTS, and preload all models at app startup.
</Tip>

### Typical Latencies (Pixel 7)

| Stage                | Latency                       |
| -------------------- | ----------------------------- |
| STT                  | 200-400ms for 5s audio        |
| LLM                  | 150-300ms for 50 tokens       |
| TTS                  | 100-200ms for short responses |
| **Total round-trip** | **500-900ms**                 |

## Related

<CardGroup>
  <Card title="VAD" icon="waveform-lines" href="/kotlin/vad">
    Voice Activity Detection
  </Card>

  <Card title="STT" icon="microphone" href="/kotlin/stt/transcribe">
    Speech-to-Text
  </Card>

  <Card title="TTS" icon="volume-high" href="/kotlin/tts/synthesize">
    Text-to-Speech
  </Card>

  <Card title="LLM" icon="brain" href="/kotlin/llm/chat">
    Text Generation
  </Card>
</CardGroup>


