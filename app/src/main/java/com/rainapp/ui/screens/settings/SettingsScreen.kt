package com.rainapp.ui.screens.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            // Notifications Section
            SettingsSection(title = "Notifications") {
                SwitchSettingItem(
                    title = "Rain Alerts",
                    subtitle = "Get notified before rain arrives",
                    checked = uiState.notificationsEnabled,
                    onCheckedChange = { viewModel.setNotificationsEnabled(it) },
                    icon = Icons.Default.Notifications
                )

                if (uiState.notificationsEnabled) {
                    SliderSettingItem(
                        title = "Alert Lead Time",
                        value = uiState.alertLeadTimeMinutes,
                        valueRange = 10f..60f,
                        steps = 4,
                        valueLabel = "${uiState.alertLeadTimeMinutes} minutes before",
                        onValueChange = { viewModel.setAlertLeadTime(it.toInt()) },
                        icon = Icons.Default.Timer
                    )
                }
            }

            HorizontalDivider()

            // Location Section
            SettingsSection(title = "Location") {
                SwitchSettingItem(
                    title = "Use Current Location",
                    subtitle = "Automatically detect your location",
                    checked = uiState.useCurrentLocation,
                    onCheckedChange = { viewModel.setUseCurrentLocation(it) },
                    icon = Icons.Default.MyLocation
                )

                if (uiState.nearestRadar != null) {
                    InfoSettingItem(
                        title = "Nearest Radar",
                        value = uiState.nearestRadar!!,
                        icon = Icons.Default.Radar
                    )
                }
            }

            HorizontalDivider()

            // Update Section
            SettingsSection(title = "Background Updates") {
                SliderSettingItem(
                    title = "Update Frequency",
                    value = uiState.updateFrequencyMinutes,
                    valueRange = 5f..30f,
                    steps = 4,
                    valueLabel = "Every ${uiState.updateFrequencyMinutes} minutes",
                    onValueChange = { viewModel.setUpdateFrequency(it.toInt()) },
                    icon = Icons.Default.Update
                )
            }

            HorizontalDivider()

            // Radar Display Section
            SettingsSection(title = "Radar Display") {
                DropdownSettingItem(
                    title = "Default Range",
                    selectedValue = uiState.preferredRadarRange,
                    options = listOf("KM_64" to "64 km", "KM_128" to "128 km", "KM_256" to "256 km", "KM_512" to "512 km"),
                    onValueChange = { viewModel.setPreferredRadarRange(it) },
                    icon = Icons.Default.ZoomOutMap
                )

                SwitchSettingItem(
                    title = "Show Background",
                    subtitle = "Display terrain background on radar",
                    checked = uiState.showBackgroundOnRadar,
                    onCheckedChange = { viewModel.setShowBackground(it) },
                    icon = Icons.Default.Terrain
                )

                SwitchSettingItem(
                    title = "Show Locations",
                    subtitle = "Display city names on radar",
                    checked = uiState.showLocationsOnRadar,
                    onCheckedChange = { viewModel.setShowLocations(it) },
                    icon = Icons.Default.Place
                )

                SliderSettingItem(
                    title = "Animation Speed",
                    value = uiState.animationSpeedMs,
                    valueRange = 100f..500f,
                    steps = 7,
                    valueLabel = "${uiState.animationSpeedMs}ms per frame",
                    onValueChange = { viewModel.setAnimationSpeed(it.toInt()) },
                    icon = Icons.Default.Speed
                )
            }

            HorizontalDivider()

            // Appearance Section
            SettingsSection(title = "Appearance") {
                DropdownSettingItem(
                    title = "Theme",
                    selectedValue = uiState.darkMode,
                    options = listOf("system" to "System default", "light" to "Light", "dark" to "Dark"),
                    onValueChange = { viewModel.setDarkMode(it) },
                    icon = Icons.Default.Palette
                )
            }

            HorizontalDivider()

            // About Section
            SettingsSection(title = "About") {
                InfoSettingItem(
                    title = "Version",
                    value = "1.0.0",
                    icon = Icons.Default.Info
                )
                InfoSettingItem(
                    title = "Data Source",
                    value = "Australian Bureau of Meteorology",
                    icon = Icons.Default.Cloud
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        content()
    }
}

@Composable
private fun SwitchSettingItem(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    )
}

@Composable
private fun SliderSettingItem(
    title: String,
    value: Int,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueLabel: String,
    onValueChange: (Float) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 16.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    valueLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Slider(
            value = value.toFloat(),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.padding(start = 40.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropdownSettingItem(
    title: String,
    selectedValue: String,
    options: List<Pair<String, String>>,
    onValueChange: (String) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.find { it.first == selectedValue }?.second ?: selectedValue

    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(selectedLabel) },
        leadingContent = {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        trailingContent = {
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = it }
            ) {
                IconButton(
                    onClick = { expanded = true },
                    modifier = Modifier.menuAnchor()
                ) {
                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Select")
                }
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    options.forEach { (value, label) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                onValueChange(value)
                                expanded = false
                            },
                            leadingIcon = if (value == selectedValue) {
                                { Icon(Icons.Default.Check, contentDescription = null) }
                            } else null
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun InfoSettingItem(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(value) },
        leadingContent = {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    )
}
