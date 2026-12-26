package cl.frabarz.hacam.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cl.frabarz.hacam.camera.CameraSetting
import cl.frabarz.hacam.camera.EvScale
import cl.frabarz.hacam.camera.SettingsOptions
import cl.frabarz.hacam.camera.value
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onSettingChange: (CameraSetting, Int) -> Unit,
    onPhotosPerShutterChange: (Int) -> Unit,
    onSaveLocationChange: (Boolean) -> Unit,
    onSyncTime: () -> Unit,
    onPowerOff: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPowerConfirm by remember { mutableStateOf(false) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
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
        Box(modifier = Modifier.padding(padding).fillMaxSize().navigationBarsPadding()) {
            when {
                uiState.isLoading -> CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).testTag("settings_loading"),
                )
                else -> Column(modifier = Modifier.fillMaxSize()) {
                    val locationError = uiState.error == LOCATION_PERMISSION_ERROR
                    val topError = uiState.error?.takeUnless { locationError }
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth().testTag("settings_list")) {
                        item {
                            Text(
                                text = topError ?: uiState.message ?: "",
                                color = if (topError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                        val visibleSettings = CameraSetting.entries.filter { setting ->
                            setting == CameraSetting.EV ||
                                SettingsOptions.forSetting(setting).any {
                                    it.value == uiState.settings.value(setting)
                                }
                        }
                        items(visibleSettings.size) { index ->
                            val setting = visibleSettings[index]
                            val current = uiState.settings.value(setting)
                            val options = SettingsOptions.forSetting(setting)
                            when {
                                setting == CameraSetting.EV -> EvSlider(
                                    current = current,
                                    onSelect = { value -> onSettingChange(setting, value) },
                                )
                                options.size <= 3 -> SegmentedSetting(
                                    setting = setting,
                                    current = current,
                                    onSelect = { value -> onSettingChange(setting, value) },
                                )
                                else -> DropdownSetting(
                                    setting = setting,
                                    current = current,
                                    onSelect = { value -> onSettingChange(setting, value) },
                                )
                            }
                        }
                        item {
                            PhotosPerShutterSetting(
                                current = uiState.photosPerShutter,
                                onSelect = onPhotosPerShutterChange,
                            )
                        }
                        item {
                            SaveLocationSetting(
                                current = uiState.saveLocation,
                                error = if (locationError) uiState.error else null,
                                onSelect = onSaveLocationChange,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onSyncTime,
                            modifier = Modifier.fillMaxWidth().testTag("settings_sync_time"),
                        ) {
                            Text("Sync camera clock")
                        }
                        OutlinedButton(
                            onClick = { showPowerConfirm = true },
                            modifier = Modifier.fillMaxWidth().testTag("settings_power_off"),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = .6f)),
                        ) {
                            Text("Power off camera")
                        }
                    }
                }
            }
        }
    }
    if (showPowerConfirm) {
        AlertDialog(
            onDismissRequest = { showPowerConfirm = false },
            title = { Text("Power off camera?") },
            text = { Text("HaCam will disconnect and turn the camera off.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPowerConfirm = false
                        onPowerOff()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Power off") }
            },
            dismissButton = {
                TextButton(onClick = { showPowerConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SegmentedSetting(
    setting: CameraSetting,
    current: Int,
    onSelect: (Int) -> Unit,
) {
    val options = SettingsOptions.forSetting(setting)
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(
            text = setting.title(),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option.value == current,
                    onClick = { onSelect(option.value) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_${setting.name.lowercase()}_${option.value}"),
                ) {
                    Text(text = option.label, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PhotosPerShutterSetting(
    current: Int,
    onSelect: (Int) -> Unit,
) {
    val options = listOf(1, 3)
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(
            text = "Photos per shutter",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = current == option,
                    onClick = { onSelect(option) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_photos_per_shutter_$option"),
                ) {
                    Text(text = option.toString(), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SaveLocationSetting(
    current: Boolean,
    error: String?,
    onSelect: (Boolean) -> Unit,
) {
    val options = listOf(false to "Off", true to "On")
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(
            text = "Save photo location",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (value, label) ->
                SegmentedButton(
                    selected = current == value,
                    onClick = { onSelect(value) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    modifier = Modifier
                        .weight(1f)
                        .testTag(if (value) "settings_save_location_on" else "settings_save_location_off"),
                ) {
                    Text(text = label, maxLines = 1)
                }
            }
        }
        error?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .testTag("settings_location_error"),
            )
        }
    }
}

@Composable
private fun DropdownSetting(
    setting: CameraSetting,
    current: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val options = SettingsOptions.forSetting(setting)
    val currentLabel = options.firstOrNull { it.value == current }?.label ?: current.toString()
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(
            text = setting.title(),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(bottom = 4.dp),
        )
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

@Composable
private fun EvSlider(
    current: Int,
    onSelect: (Int) -> Unit,
) {
    var position by remember(current) { mutableIntStateOf(EvScale.positionOf(current)) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = CameraSetting.EV.title(), style = MaterialTheme.typography.labelLarge)
            Text(text = EvScale.labelAt(position), style = MaterialTheme.typography.bodyLarge)
        }
        Slider(
            value = position.toFloat(),
            onValueChange = { position = it.roundToInt().coerceIn(0, 12) },
            onValueChangeFinished = { onSelect(EvScale.valueAt(position)) },
            valueRange = 0f..12f,
            steps = 11,
            modifier = Modifier.fillMaxWidth().testTag("settings_ev"),
        )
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
