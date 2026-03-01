package com.potadev.diktekan

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

class AudioCaptureService(private val context: Context) {
    private var audioRecord: AudioRecord? = null
    private val sampleRate = 16000
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT
    private val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat) * 2

    @SuppressLint("MissingPermission")
    fun startCapture(): Flow<ByteArray> = callbackFlow {
        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            channelConfig,
            audioFormat,
            bufferSize
        )

        val chunkBuffer = ByteArray(4096)
        
        audioRecord?.startRecording()
        
        while (isActive) {
            val readSize = audioRecord?.read(chunkBuffer, 0, chunkBuffer.size) ?: 0
            if (readSize > 0) {
                val data = chunkBuffer.copyOf(readSize)
                trySend(data)
            }
        }
        
        awaitClose {
            stopCapture()
        }
    }.flowOn(Dispatchers.IO)
    
    fun calculateRMS(audioData: ByteArray): Float {
        val shortBuffer = ByteBuffer.wrap(audioData).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        var sum = 0f
        var count = 0
        while (shortBuffer.hasRemaining()) {
            val sample = shortBuffer.get().toFloat()
            sum += sample * sample
            count++
        }
        return if (count > 0) sqrt(sum / count) else 0f
    }

    fun stopCapture() {
        audioRecord?.stop()
        audioRecord?.release()
        audioRecord = null
    }

    fun release() {
        stopCapture()
    }
}
