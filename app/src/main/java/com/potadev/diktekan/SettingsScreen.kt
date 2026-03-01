package com.potadev.diktekan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenDrawer: () -> Unit,
    viewModel: SettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = Color.White,
        topBar = {
            TopAppBar(
                title = { 
                    Text("PENGATURAN MODEL", fontWeight = FontWeight.Bold, letterSpacing = 2.sp, color = Color.Black) 
                },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(imageVector = Icons.Default.Menu, contentDescription = "Menu", tint = Color.Black)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White,
                    titleContentColor = Color.Black
                )
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize().background(Color.White)) {
            if (uiState.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.Black)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(uiState.models) { model ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFFF5F5F5), RoundedCornerShape(12.dp))
                                .padding(16.dp)
                        ) {
                            Column {
                                Text(
                                    text = model.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = Color.Black,
                                    letterSpacing = 1.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "ID: ${model.id}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.DarkGray
                                )
                                if (model.sizeBytes > 0) {
                                    val sizeMb = model.sizeBytes / (1024 * 1024)
                                    Text(
                                        text = "Size: $sizeMb MB",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.DarkGray
                                    )
                                }
                                
                                Spacer(modifier = Modifier.height(16.dp))
                                
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (model.isDownloading) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                                            Text(
                                                text = "${model.statusText} ${(model.downloadProgress * 100).toInt()}%",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color.Black
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            LinearProgressIndicator(
                                                progress = { model.downloadProgress },
                                                modifier = Modifier.fillMaxWidth().height(2.dp),
                                                color = Color.Black,
                                                trackColor = Color.LightGray
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = if (model.isDownloaded) "DOWNLOADED" else "NOT DOWNLOADED",
                                            style = MaterialTheme.typography.labelMedium,
                                            letterSpacing = 1.sp,
                                            color = if (model.isDownloaded) Color.Black else Color.Gray
                                        )
                                    }
                                    
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (!model.isDownloading) {
                                            if (model.isDownloaded) {
                                                // Redownload
                                                IconButton(onClick = { viewModel.downloadModel(model.id) }) {
                                                    Icon(imageVector = Icons.Default.Download, contentDescription = "Redownload", tint = Color.Black)
                                                }
                                                // Delete
                                                IconButton(onClick = { viewModel.deleteModel(model.id) }) {
                                                    Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete", tint = Color.DarkGray)
                                                }
                                            } else {
                                                OutlinedButton(
                                                    onClick = { viewModel.downloadModel(model.id) },
                                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Black),
                                                    shape = RoundedCornerShape(4.dp)
                                                ) {
                                                    Text("DOWNLOAD", letterSpacing = 1.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
