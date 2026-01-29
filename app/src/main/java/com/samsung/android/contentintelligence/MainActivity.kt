package com.samsung.android.contentintelligence

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.samsung.android.contentintelligence.observer.ChangeType
import com.samsung.android.contentintelligence.observer.DetectionSource
import com.samsung.android.contentintelligence.observer.FileChangeEvent
import com.samsung.android.contentintelligence.observer.FileObserverService
import com.samsung.android.contentintelligence.observer.ObserverState
import com.samsung.android.contentintelligence.settings.AppPreferences
import com.samsung.android.contentintelligence.ui.theme.ContentIntelligenceTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            checkAllFilesAccessAndStart()
        }
    }

    private val allFilesAccessLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Environment.isExternalStorageManager()) {
            startObserverService()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppPreferences.init(this)

        if (hasRequiredPermissions() && Environment.isExternalStorageManager()) {
            startObserverService()
        } else if (!hasRequiredPermissions()) {
            requestPermissions()
        } else {
            requestAllFilesAccess()
        }

        setContent {
            ContentIntelligenceTheme {
                ObserverScreen(
                    onStartClick = {
                        if (!Environment.isExternalStorageManager()) {
                            requestAllFilesAccess()
                        } else {
                            startObserverService()
                        }
                    },
                    onStopClick = { stopObserverService() },
                    onClearClick = { ObserverState.clearEvents() },
                    onSettingsClick = {
                        startActivity(Intent(this, SettingsActivity::class.java))
                    }
                )
            }
        }
    }

    private fun hasRequiredPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun getRequiredPermissions(): List<String> {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return permissions
    }

    private fun requestPermissions() {
        permissionLauncher.launch(getRequiredPermissions().toTypedArray())
    }

    private fun checkAllFilesAccessAndStart() {
        if (Environment.isExternalStorageManager()) {
            startObserverService()
        } else {
            requestAllFilesAccess()
        }
    }

    private fun requestAllFilesAccess() {
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:$packageName")
        )
        allFilesAccessLauncher.launch(intent)
    }

    private fun startObserverService() {
        val intent = Intent(this, FileObserverService::class.java)
        startForegroundService(intent)
    }

    private fun stopObserverService() {
        val intent = Intent(this, FileObserverService::class.java)
        stopService(intent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ObserverScreen(
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    onClearClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val isObserving by ObserverState.isObserving.collectAsState()
    val events by ObserverState.events.collectAsState()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Content Intelligence") },
                actions = {
                    IconButton(onClick = onSettingsClick) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
        ) {
            // Status section
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(if (isObserving) Color(0xFF4CAF50) else Color.Gray)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isObserving) "Observing" else "Stopped",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Button(
                        onClick = if (isObserving) onStopClick else onStartClick
                    ) {
                        Text(if (isObserving) "Stop" else "Start")
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Events header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Events (${events.size})",
                    style = MaterialTheme.typography.titleSmall
                )
                if (events.isNotEmpty()) {
                    Button(onClick = onClearClick) {
                        Text("Clear")
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Events list
            if (events.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No events yet",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(events) { event ->
                        EventCard(event)
                    }
                }
            }
        }
    }
}

@Composable
fun EventCard(event: FileChangeEvent) {
    val changeColor = when (event.changeType) {
        ChangeType.CREATED_NEW -> Color(0xFF4CAF50)
        ChangeType.RENAMED -> Color(0xFF2196F3)
        ChangeType.UPDATED -> Color(0xFFFF9800)
        ChangeType.DELETED -> Color(0xFFF44336)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(changeColor)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.fileName,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row {
                    Text(
                        text = event.changeType.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = changeColor
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatSource(event.detectionSource),
                        style = MaterialTheme.typography.labelSmall,
                        color = sourceColor(event.detectionSource)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatTime(event.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun formatTime(timestamp: Long): String {
    val sdf = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())
    return sdf.format(Date(timestamp))
}

private fun formatSource(source: DetectionSource): String {
    return when (source) {
        DetectionSource.CONTENT_OBSERVER -> "via Observer"
        DetectionSource.POLLING -> "via Polling"
        DetectionSource.BOTH -> "via Both"
    }
}

@Composable
private fun sourceColor(source: DetectionSource): Color {
    return when (source) {
        DetectionSource.CONTENT_OBSERVER -> Color(0xFF9C27B0)
        DetectionSource.POLLING -> Color(0xFF607D8B)
        DetectionSource.BOTH -> Color(0xFF009688)
    }
}
