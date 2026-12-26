package cl.frabarz.hacam.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cl.frabarz.hacam.camera.CameraSetting
import cl.frabarz.hacam.camera.SettingsOptions
import cl.frabarz.hacam.camera.value

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onSettingChange: (CameraSetting, Int) -> Unit,
    onSyncTime: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Camera settings") },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.testTag("settings_back")) {
                        Text("Back")
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when {
                uiState.isLoading -> CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).testTag("settings_loading"),
                )
                else -> Column(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        item {
                            Text(
                                text = uiState.error ?: uiState.message ?: "",
                                color = if (uiState.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                        items(CameraSetting.entries.size) { index ->
                            val setting = CameraSetting.entries[index]
                            SettingRow(
                                setting = setting,
                                current = uiState.settings.value(setting),
                                onSelect = { value -> onSettingChange(setting, value) },
                            )
                        }
                    }
                    Button(
                        onClick = onSyncTime,
                        modifier = Modifier.fillMaxWidth().padding(12.dp).testTag("settings_sync_time"),
                    ) {
                        Text("Sync camera clock")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingRow(
    setting: CameraSetting,
    current: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val options = SettingsOptions.forSetting(setting)
    val currentLabel = options.firstOrNull { it.value == current }?.label ?: current.toString()
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text(text = setting.title(), style = MaterialTheme.typography.labelLarge)
        Box {
            Button(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth().testTag("settings_${setting.name.lowercase()}"),
            ) {
                Text(currentLabel)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            expanded = false
                            onSelect(option.value)
                        },
                    )
                }
            }
        }
    }
}

private fun CameraSetting.title(): String = when (this) {
    CameraSetting.PHOTO_RESOLUTION -> "Photo resolution"
    CameraSetting.VIDEO_RESOLUTION -> "Video resolution"
    CameraSetting.EV -> "Exposure compensation"
    CameraSetting.WHITE_BALANCE -> "White balance"
    CameraSetting.FILTER -> "Filter"
    CameraSetting.BITRATE -> "Bitrate"
    CameraSetting.LOGO -> "Logo"
}
