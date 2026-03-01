package com.potadev.diktekan

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.runanywhere.sdk.public.extensions.availableModels
import kotlin.math.max

@Composable
fun AudioVisualizer(
    audioLevel: Float,
    modifier: Modifier = Modifier,
    barCount: Int = 40,
    maxHeight: Float = 60f
) {
    // The visualizer in the reference image is a dense collection of thin vertical bars.
    // They are centered vertically.
    
    // Scale the RMS audio level for visual effect
    val normalizedLevel = (audioLevel * 3f).coerceIn(0.0f, 1f)
    
    // Create an animated target level so changes feel smooth
    val animatedLevel by animateFloatAsState(
        targetValue = normalizedLevel,
        animationSpec = tween(durationMillis = 150),
        label = "AudioLevelAnimation"
    )

    Row(
        modifier = modifier.height(maxHeight.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until barCount) {
            // Give each bar a slightly different max height based on a sine wave pattern 
            // mixed with random variation to create the "sound wave" look.
            // Center bars are generally taller, outer bars are shorter.
            val center = barCount / 2f
            val distanceToCenter = Math.abs(i - center)
            val normalizedDistance = distanceToCenter / center // 0 at center, 1 at edge
            
            // Base shape factor (taller in middle, shorter on edges)
            val shapeFactor = Math.cos(normalizedDistance * Math.PI / 2).toFloat()
            
            // Add some high frequency variation so it looks chaotic like real audio
            val randomFactor = (Math.sin(i * 3.14).toFloat() * 0.4f + 0.6f)
            
            // Combine them to get the target bar height reacting to current audio level
            // Keep a minimum height of 4f so dots still appear when silent
            val targetHeight = max(4f, (animatedLevel * maxHeight * shapeFactor * randomFactor))
            
            // Secondary animation per bar based on its unique target height
            val animatedHeight by animateFloatAsState(
                targetValue = targetHeight,
                animationSpec = tween(durationMillis = 100),
                label = "BarHeightAnimation_$i"
            )

            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(animatedHeight.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(Color.Black)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeechToTextScreen(
    onOpenDrawer: () -> Unit = {},
    viewModel: SpeechToTextViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.initialize(context)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.toggleRecording()
        }
    }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.Default.Menu,
                            contentDescription = "Menu",
                            tint = Color.Black
                        )
                    }
                },
                title = { 
                    Text(
                        text = "DIKTEKAN", 
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                        color = Color.Black
                    ) 
                },
                actions = {
                    var expanded by remember { mutableStateOf(false) }
                    
                    Box {
                        IconButton(onClick = { expanded = true }) {
                            Icon(
                                imageVector = androidx.compose.material.icons.Icons.Default.MoreVert,
                                contentDescription = "Model Selection",
                                tint = Color.Black
                            )
                        }
                        
                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                            modifier = Modifier.background(Color.White)
                        ) {
                            val models = uiState.availableModels
                            
                            if (models.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("No models found", color = Color.Black) },
                                    onClick = { expanded = false }
                                )
                            }
                            
                            models.forEach { modelPair ->
                                DropdownMenuItem(
                                    text = { 
                                        Text(
                                            text = modelPair.second,
                                            color = Color.Black,
                                            fontWeight = if (uiState.selectedModelId == modelPair.first) FontWeight.Bold else FontWeight.Normal
                                        ) 
                                    },
                                    onClick = {
                                        expanded = false
                                        if (uiState.recordingState != RecordingState.RECORDING) {
                                            viewModel.loadModel(modelPair.first, modelPair.second)
                                        }
                                    }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White,
                    titleContentColor = Color.Black
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!uiState.isModelLoaded) {
                Spacer(modifier = Modifier.weight(1f))
                
                if (uiState.isProcessing) {
                    Text(
                        text = uiState.downloadStatus.ifEmpty { "Loading..." }.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 1.sp,
                        color = Color.Gray
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    LinearProgressIndicator(
                        progress = { uiState.downloadProgress },
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .height(2.dp),
                        color = Color.Black,
                        trackColor = Color.LightGray,
                    )
                } else {
                    OutlinedButton(
                        onClick = { viewModel.loadModel() },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Black),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text("INITIALIZE WHISPER".uppercase(), letterSpacing = 1.sp)
                    }
                }
                
                Spacer(modifier = Modifier.weight(1f))
            } else {
                Text(
                    text = uiState.selectedModelName?.let { "READY - $it" } ?: "READY",
                    color = Color.Gray,
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 2.sp,
                    textAlign = TextAlign.Center
                )
                
                Spacer(modifier = Modifier.height(24.dp))

                val scrollState = rememberScrollState()
                
                LaunchedEffect(uiState.transcription) {
                    if (uiState.transcription.isNotBlank()) {
                        scrollState.animateScrollTo(scrollState.maxValue)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color(0xFFF5F5F5), RoundedCornerShape(12.dp))
                        .padding(16.dp)
                ) {
                    Text(
                        text = uiState.transcription.ifEmpty { "Start speaking..." },
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            color = if (uiState.transcription.isEmpty()) Color.Gray else Color.Black,
                            lineHeight = 28.sp
                        )
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
                
                Box(modifier = Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                    if (uiState.recordingState == RecordingState.RECORDING) {
                        AudioVisualizer(audioLevel = uiState.audioLevel)
                    }
                }
                
                Spacer(modifier = Modifier.height(16.dp))

                FloatingActionButton(
                    onClick = {
                        val hasPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED

                        if (hasPermission) {
                            viewModel.toggleRecording()
                        } else {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    shape = CircleShape,
                    containerColor = if (uiState.recordingState == RecordingState.RECORDING) Color.Black else Color.White,
                    contentColor = if (uiState.recordingState == RecordingState.RECORDING) Color.White else Color.Black,
                    elevation = FloatingActionButtonDefaults.elevation(
                        defaultElevation = if (uiState.recordingState == RecordingState.RECORDING) 8.dp else 2.dp
                    ),
                    modifier = Modifier.size(64.dp)
                ) {
                    androidx.compose.material3.Icon(
                        imageVector = if (uiState.recordingState == RecordingState.RECORDING) Icons.Filled.Stop else Icons.Rounded.Mic,
                        contentDescription = if (uiState.recordingState == RecordingState.RECORDING) "Stop Recording" else "Start Recording",
                        modifier = Modifier.size(32.dp)
                    )
                }
                
                Spacer(modifier = Modifier.height(16.dp))
            }

            uiState.errorMessage?.let {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = it, 
                    color = Color(0xFFD32F2F), 
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
