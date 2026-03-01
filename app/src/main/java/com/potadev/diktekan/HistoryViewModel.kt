package com.potadev.diktekan

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HistoryItem(
    val timestamp: Long,
    val formattedDate: String,
    val transcript: String,
    val wavFile: File
)

data class HistoryUiState(
    val items: List<HistoryItem> = emptyList(),
    val isLoading: Boolean = true
)

class HistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(HistoryUiState())
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    fun loadHistory() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            
            val items = withContext(Dispatchers.IO) {
                val context = getApplication<Application>()
                val historyDir = File(context.filesDir, "history")
                
                if (!historyDir.exists()) return@withContext emptyList<HistoryItem>()
                
                val txtFiles = historyDir.listFiles { _, name -> name.endsWith(".txt") } ?: emptyArray()
                
                val formatter = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
                
                txtFiles.mapNotNull { txtFile ->
                    try {
                        val timestampStr = txtFile.nameWithoutExtension
                        val timestamp = timestampStr.toLong()
                        val wavFile = File(historyDir, "$timestampStr.wav")
                        
                        // we only add to list if we have both transcript and audio
                        if (wavFile.exists()) {
                            val text = txtFile.readText()
                            HistoryItem(
                                timestamp = timestamp,
                                formattedDate = formatter.format(Date(timestamp)),
                                transcript = text,
                                wavFile = wavFile
                            )
                        } else null
                    } catch (e: Exception) {
                        null
                    }
                }.sortedByDescending { it.timestamp }
            }
            
            _uiState.update { it.copy(items = items, isLoading = false) }
        }
    }

    fun deleteRecording(timestamp: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            val historyDir = File(context.filesDir, "history")
            val txtFile = File(historyDir, "$timestamp.txt")
            val wavFile = File(historyDir, "$timestamp.wav")
            
            if (txtFile.exists()) txtFile.delete()
            if (wavFile.exists()) wavFile.delete()
            
            loadHistory()
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            val historyDir = File(context.filesDir, "history")
            if (historyDir.exists()) {
                historyDir.listFiles()?.forEach { it.delete() }
            }
            loadHistory()
        }
    }
}
