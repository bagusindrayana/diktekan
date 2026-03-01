package com.potadev.diktekan

import android.app.Application
import com.runanywhere.sdk.core.onnx.ONNX
import com.runanywhere.sdk.core.types.InferenceFramework
import com.runanywhere.sdk.storage.AndroidPlatformContext
import com.runanywhere.sdk.foundation.bridge.extensions.CppBridgeModelPaths
import com.runanywhere.sdk.public.RunAnywhere
import com.runanywhere.sdk.public.SDKEnvironment
import com.runanywhere.sdk.llm.llamacpp.LlamaCPP
import com.runanywhere.sdk.public.extensions.Models.ModelCategory
import com.runanywhere.sdk.public.extensions.availableModels
import com.runanywhere.sdk.public.extensions.registerModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber

class DiktekanApp : Application() {
    private val applicationScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        Timber.plant(Timber.DebugTree())

        AndroidPlatformContext.initialize(this)

        // Set base directory BEFORE RunAnywhere.initialize() agar isModelDownloaded() membaca path yang benar
        val runanywherePath = filesDir.resolve("runanywhere").apply { mkdirs() }
        CppBridgeModelPaths.setBaseDirectory(runanywherePath.absolutePath)

        RunAnywhere.initialize(environment = SDKEnvironment.DEVELOPMENT)

        applicationScope.launch {
            RunAnywhere.availableModels()
        }

        try {
            LlamaCPP.register(priority = 100)
        } catch (e: Exception) {
            Timber.w("VLM registration failed, LLM still works: ${e.message}")
        }
        ONNX.register(priority = 100)

        ModelService.registerDefaultModels()

    }
}

object ModelService {
    fun registerDefaultModels() {
        // English-only model (kecil & cepat)
        RunAnywhere.registerModel(
            id = "sherpa-onnx-whisper-tiny.en",
            name = "Sherpa Whisper Tiny (English Only)",
            url = "https://github.com/RunanywhereAI/sherpa-onnx/releases/download/runanywhere-models-v2/sherpa-onnx-whisper-tiny.en.tar.gz",
            framework = InferenceFramework.ONNX,
            modality = ModelCategory.SPEECH_RECOGNITION,
        )

        RunAnywhere.registerModel(
            id = "sherpa-onnx-whisper-tiny",
            name = "Sherpa Whisper Tiny (Multilanguage)",
            url = "https://github.com/bagusindrayana/sherpa-onnx/releases/download/onnx/sherpa-onnx-whisper-tiny.tar.gz",
            framework = InferenceFramework.ONNX,
            modality = ModelCategory.SPEECH_RECOGNITION
        )

        RunAnywhere.registerModel(
            id = "sherpa-onnx-whisper-base",
            name = "Sherpa Whisper Base (Multilanguage)",
            url = "https://github.com/bagusindrayana/sherpa-onnx/releases/download/onnx/sherpa-onnx-whisper-base.tar.gz",
            framework = InferenceFramework.ONNX,
            modality = ModelCategory.SPEECH_RECOGNITION
        )

        RunAnywhere.registerModel(
            id = "sherpa-onnx-whisper-small",
            name = "Sherpa Whisper Small (Multilanguage)",
            url = "https://github.com/bagusindrayana/sherpa-onnx/releases/download/onnx/sherpa-onnx-whisper-small.tar.gz",
            framework = InferenceFramework.ONNX,
            modality = ModelCategory.SPEECH_RECOGNITION
        )

        // Multilingual model — support Bahasa Indonesia + 99 bahasa lainnya
//        RunAnywhere.registerModel(
//            id = "whisper-small",
//            name = "Sherpa Whisper Small Multilingual (ONNX)",
//            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-small.tar.bz2",
//            framework = InferenceFramework.ONNX,
//            modality = ModelCategory.SPEECH_RECOGNITION
//        )
    }
}
