package cl.frabarz.hacam.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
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
    BackHandler(onBack = onBack)
    var showPowerConfirm by remember { mutableStateOf(false) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when {
                uiState.isLoading -> CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).testTag("settings_loading"),
                )
                else -> {
                    val locationError = uiState.error == LOCATION_PERMISSION_ERROR
                    val topError = uiState.error?.takeUnless { locationError }
                    val topMessage = topError ?: uiState.message
                    val visibleSettings = CameraSetting.entries.filter { setting ->
                        setting == CameraSetting.EV ||
                            SettingsOptions.forSetting(setting).any {
                                it.value == uiState.settings.value(setting)
                            }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("settings_list"),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        if (!topMessage.isNullOrBlank()) {
                            item {
                                Text(
                                    text = topMessage,
                                    color = if (topError != null) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                        .testTag(if (topError != null) "settings_error" else "settings_message"),
                                )
                            }
                        }
                        item { SectionHeader("Camera", "settings_section_camera") }
                        items(visibleSettings.size) { index ->
                            val setting = visibleSettings[index]
                            val current = uiState.settings.value(setting)
                            val options = SettingsOptions.forSetting(setting)
                            when {
                                setting == CameraSetting.EV -> EvSlider(
                                    current = current,
                                    onSelect = { value -> onSettingChange(setting, value) },
                                )
                                setting == CameraSetting.LOGO -> SwitchSettingRow(
                                    title = "Huawei logo",
                                    supporting = "Add the Huawei logo watermark to photos and videos",
                                    checked = current == 1,
                                    tag = "settings_logo",
                                    onCheckedChange = { enabled ->
                                        onSettingChange(setting, if (enabled) 1 else 0)
                                    },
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
                        item { SectionHeader("Solo capture", "settings_section_solo_capture") }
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
                        item { SectionHeader("Camera actions", "settings_section_actions") }
                        item {
                            ActionRow(
                                title = "Sync camera clock",
                                supporting = "Set the camera clock from this phone",
                                tag = "settings_sync_time",
                                onClick = onSyncTime,
                            )
                        }
                        item {
                            ActionRow(
                                title = "Power off camera",
                                supporting = "Disconnect and turn off the camera",
                                tag = "settings_power_off",
                                destructive = true,
                                onClick = { showPowerConfirm = true },
                            )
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
private fun SectionHeader(title: String, tag: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp)
            .testTag(tag),
    )
}

@Composable
private fun SegmentedSetting(
    setting: CameraSetting,
    current: Int,
    onSelect: (Int) -> Unit,
) {
    val options = SettingsOptions.forSetting(setting)
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(
            text = setting.title(),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp),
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
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(
            text = "Photos per shutter",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp),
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
    SwitchSettingRow(
        title = "Save photo location",
        supporting = error ?: "Add GPS location to saved photos",
        checked = current,
        tag = "settings_save_location",
        supportingError = error != null,
        supportingTag = if (error != null) "settings_location_error" else null,
        onCheckedChange = onSelect,
    )
}

@Composable
private fun SwitchSettingRow(
    title: String,
    supporting: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
    supportingError: Boolean = false,
    supportingTag: String? = null,
) {
    ListItem(
        headlineContent = {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
        },
        supportingContent = {
            Text(
                text = supporting,
                color = if (supportingError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = if (supportingTag != null) {
                    Modifier.testTag(supportingTag)
                } else {
                    Modifier
                },
            )
        },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = null)
        },
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .testTag(tag),
    )
}

@Composable
private fun ActionRow(
    title: String,
    supporting: String,
    tag: String,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        },
        supportingContent = {
            Text(text = supporting, style = MaterialTheme.typography.bodyMedium)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropdownSetting(
    setting: CameraSetting,
    current: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val options = SettingsOptions.forSetting(setting)
    val currentLabel = options.firstOrNull { it.value == current }?.label ?: current.toString()
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        OutlinedTextField(
            value = currentLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(setting.title()) },
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .testTag("settings_${setting.name.lowercase()}"),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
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

@Composable
private fun EvSlider(
    current: Int,
    onSelect: (Int) -> Unit,
) {
    var position by remember(current) { mutableIntStateOf(EvScale.positionOf(current)) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = CameraSetting.EV.title(), style = MaterialTheme.typography.titleMedium)
            Text(text = EvScale.labelAt(position), style = MaterialTheme.typography.bodyMedium)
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
