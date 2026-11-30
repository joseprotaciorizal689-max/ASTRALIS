package com.example.ui

import androidx.compose.foundation.BorderStroke
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.AppSettings
import com.example.data.ControlSettings
import com.example.data.DeviceHardwareProfile
import com.example.data.GraphicsSettings
import com.example.data.JoystickSide
import com.example.data.OverlaySettings
import com.example.data.QualityPreset
import com.example.ui.theme.AmberStar
import com.example.ui.theme.CosmicBorder
import com.example.ui.theme.CosmicObsidian
import com.example.ui.theme.CosmicPanel
import com.example.ui.theme.CyanTelemetry
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SettingsAndOverlaysSheet(
    settings: AppSettings,
    hardwareProfile: DeviceHardwareProfile?,
    onSelectPreset: (QualityPreset) -> Unit,
    onUpdateGraphics: (GraphicsSettings) -> Unit,
    onUpdateOverlays: (OverlaySettings) -> Unit,
    onUpdateControls: (ControlSettings) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var tabIndex by remember { mutableIntStateOf(0) }

    Surface(
        modifier = modifier
            .border(1.dp, CosmicBorder, RoundedCornerShape(8.dp))
            .testTag("settings_overlays_panel"),
        color = CosmicPanel,
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Tune, contentDescription = null, tint = CyanTelemetry)
                    Text("SIMULATION & ENGINE", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                IconButton(onClick = onClose, modifier = Modifier.testTag("close_settings_button")) {
                    Icon(Icons.Default.Close, contentDescription = "Close settings", tint = TextSecondary)
                }
            }

            TabRow(
                selectedTabIndex = tabIndex,
                containerColor = Color.Transparent,
                contentColor = CyanTelemetry
            ) {
                Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Graphics") })
                Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Overlays") })
                Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("Controls") })
            }

            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (tabIndex) {
                    0 -> GraphicsTab(settings.graphics, hardwareProfile, onSelectPreset, onUpdateGraphics)
                    1 -> OverlaysTab(settings.overlays, onUpdateOverlays)
                    2 -> ControlsTab(settings.controls, onUpdateControls)
                }
            }
        }
    }
}

@Composable
private fun GraphicsTab(
    gfx: GraphicsSettings,
    hardware: DeviceHardwareProfile?,
    onSelectPreset: (QualityPreset) -> Unit,
    onUpdateGraphics: (GraphicsSettings) -> Unit
) {
    hardware?.let { hw ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CosmicObsidian, RoundedCornerShape(6.dp))
                .border(0.5.dp, CosmicBorder, RoundedCornerShape(6.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("DEVICE CAPABILITY ASSESSMENT", style = MaterialTheme.typography.labelSmall, color = AmberStar)
            Text(hw.gpuRenderer, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
            Text(hw.summary, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
    }

    Text("QUALITY PRESET", style = MaterialTheme.typography.labelMedium, color = CyanTelemetry)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(QualityPreset.AUTO, QualityPreset.LOW, QualityPreset.MEDIUM).forEach { preset ->
            val selected = gfx.preset == preset
            FilterChip(
                selected = selected,
                onClick = { onSelectPreset(preset) },
                label = { Text(if (preset == QualityPreset.AUTO) "Auto" else preset.label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.weight(1f),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CyanTelemetry.copy(alpha = 0.22f),
                    selectedLabelColor = CyanTelemetry,
                    containerColor = CosmicObsidian,
                    labelColor = TextSecondary
                ),
                border = BorderStroke(1.dp, if (selected) CyanTelemetry else CosmicBorder)
            )
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(QualityPreset.HIGH, QualityPreset.ULTRA, QualityPreset.CUSTOM).forEach { preset ->
            val selected = gfx.preset == preset
            FilterChip(
                selected = selected,
                onClick = {
                    if (preset == QualityPreset.CUSTOM) {
                        onUpdateGraphics(gfx.copy(preset = QualityPreset.CUSTOM))
                    } else onSelectPreset(preset)
                },
                label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.weight(1f),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CyanTelemetry.copy(alpha = 0.22f),
                    selectedLabelColor = CyanTelemetry,
                    containerColor = CosmicObsidian,
                    labelColor = TextSecondary
                ),
                border = BorderStroke(1.dp, if (selected) CyanTelemetry else CosmicBorder)
            )
        }
    }

    HorizontalDivider(color = CosmicBorder)

    SettingSliderRow(
        label = "Star Catalog Density (${gfx.starCountLimit} stars)",
        value = gfx.starCountLimit.toFloat(),
        range = 1000f..6000f,
        onChange = { onUpdateGraphics(gfx.copy(preset = QualityPreset.CUSTOM, starCountLimit = it.toInt())) }
    )
    SettingSliderRow(
        label = "Starfield Brightness (${String.format(Locale.US, "%.0f%%", gfx.starBrightness * 100f)})",
        value = gfx.starBrightness,
        range = 0.5f..1.6f,
        onChange = { onUpdateGraphics(gfx.copy(preset = QualityPreset.CUSTOM, starBrightness = it)) }
    )
    SettingSliderRow(
        label = "Warp & Flight Star Streaks (${String.format(Locale.US, "%.0f%%", gfx.starStreakIntensity * 100f)})",
        value = gfx.starStreakIntensity,
        range = 0.0f..1.5f,
        onChange = { onUpdateGraphics(gfx.copy(preset = QualityPreset.CUSTOM, starStreakIntensity = it)) }
    )
    SettingSliderRow(
        label = "Render Resolution Scale (${String.format(Locale.US, "%.0f%%", gfx.resolutionScale * 100f)})",
        value = gfx.resolutionScale,
        range = 0.60f..1.0f,
        onChange = { onUpdateGraphics(gfx.copy(preset = QualityPreset.CUSTOM, resolutionScale = it)) }
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Surface & Cloud Detail", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1 to "Fast", 2 to "Std", 3 to "High").forEach { (level, label) ->
                val sel = gfx.surfaceDetailQuality == level
                FilterChip(
                    selected = sel,
                    onClick = { onUpdateGraphics(gfx.copy(preset = QualityPreset.CUSTOM, surfaceDetailQuality = level)) },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanTelemetry.copy(alpha = 0.22f),
                        selectedLabelColor = CyanTelemetry,
                        containerColor = CosmicObsidian,
                        labelColor = TextSecondary
                    ),
                    border = BorderStroke(1.dp, if (sel) CyanTelemetry else CosmicBorder)
                )
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Galaxy Structure Detail", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1 to "Fast", 2 to "Std", 3 to "Inst").forEach { (level, label) ->
                val sel = gfx.galaxyDetailQuality == level
                FilterChip(
                    selected = sel,
                    onClick = {
                        onUpdateGraphics(
                            gfx.copy(
                                preset = QualityPreset.CUSTOM,
                                galaxyDetailQuality = level,
                                volumetricNebulaDetail = level
                            )
                        )
                    },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanTelemetry.copy(alpha = 0.22f),
                        selectedLabelColor = CyanTelemetry,
                        containerColor = CosmicObsidian,
                        labelColor = TextSecondary
                    ),
                    border = BorderStroke(1.dp, if (sel) CyanTelemetry else CosmicBorder)
                )
            }
        }
    }
    SettingSwitchRow(
        label = "Atmospheric Scattering (Rayleigh & Mie)",
        checked = gfx.atmosphereQuality > 0,
        onCheckedChange = {
            onUpdateGraphics(gfx.copy(preset = QualityPreset.CUSTOM, atmosphereQuality = if (it) 2 else 0))
        }
    )
    SettingSwitchRow(
        label = "Floating Planetary Cloud Layer",
        checked = gfx.cloudLayerEnabled,
        onCheckedChange = { onUpdateGraphics(gfx.copy(preset = QualityPreset.CUSTOM, cloudLayerEnabled = it)) }
    )
    SettingSwitchRow(
        label = "HDR Star Glow & Diffraction",
        checked = gfx.hdrBloomEnabled,
        onCheckedChange = { onUpdateGraphics(gfx.copy(preset = QualityPreset.CUSTOM, hdrBloomEnabled = it)) }
    )
    SettingSwitchRow(
        label = "Cinematic Auto Exposure",
        checked = gfx.autoExposureEnabled,
        onCheckedChange = { onUpdateGraphics(gfx.copy(autoExposureEnabled = it)) }
    )
    if (!gfx.autoExposureEnabled) {
        SettingSliderRow(
            label = "Manual Exposure (${String.format(Locale.US, "%+.1f EV", gfx.manualExposureEv)})",
            value = gfx.manualExposureEv,
            range = -2.0f..2.0f,
            onChange = { onUpdateGraphics(gfx.copy(autoExposureEnabled = false, manualExposureEv = it)) }
        )
    }
    SettingSwitchRow(
        label = "Relativistic Black Hole Doppler Lensing",
        checked = gfx.blackHoleLensingQuality >= 2,
        onCheckedChange = {
            onUpdateGraphics(gfx.copy(preset = QualityPreset.CUSTOM, blackHoleLensingQuality = if (it) 2 else 1))
        }
    )
    SettingSwitchRow(
        label = "Adaptive Frame Stability",
        checked = gfx.adaptiveQualityEnabled,
        onCheckedChange = { onUpdateGraphics(gfx.copy(adaptiveQualityEnabled = it)) }
    )
}

@Composable
private fun OverlaysTab(
    ov: OverlaySettings,
    onUpdateOverlays: (OverlaySettings) -> Unit
) {
    SettingSwitchRow("Keplerian Orbital Paths", ov.showOrbitPaths) { onUpdateOverlays(ov.copy(showOrbitPaths = it)) }
    SettingSwitchRow("Constellation Stick Lines", ov.showConstellationLines) { onUpdateOverlays(ov.copy(showConstellationLines = it)) }
    SettingSwitchRow("Constellation Labels", ov.showConstellationLabels) { onUpdateOverlays(ov.copy(showConstellationLabels = it)) }
    SettingSwitchRow("Object Name Labels", ov.showObjectLabels) { onUpdateOverlays(ov.copy(showObjectLabels = it)) }
    SettingSwitchRow("Distance Indicators", ov.showDistanceIndicators) { onUpdateOverlays(ov.copy(showDistanceIndicators = it)) }
    SettingSwitchRow("Cosmic Scale Indicator", ov.showScaleIndicator) { onUpdateOverlays(ov.copy(showScaleIndicator = it)) }
    SettingSwitchRow("Celestial Equatorial Grid", ov.showCelestialGrid) { onUpdateOverlays(ov.copy(showCelestialGrid = it)) }
    SettingSwitchRow("Ecliptic Plane Marker", ov.showEclipticPlane) { onUpdateOverlays(ov.copy(showEclipticPlane = it)) }
    SettingSwitchRow("Galactic Plane Marker", ov.showGalacticPlane) { onUpdateOverlays(ov.copy(showGalacticPlane = it)) }
}

@Composable
private fun ControlsTab(
    ctrl: ControlSettings,
    onUpdateControls: (ControlSettings) -> Unit
) {
    SettingSliderRow(
        label = "Camera Look Sensitivity (${String.format(Locale.US, "%.1fx", ctrl.cameraSensitivity)})",
        value = ctrl.cameraSensitivity,
        range = 0.3f..2.5f,
        onChange = { onUpdateControls(ctrl.copy(cameraSensitivity = it)) }
    )
    SettingSliderRow(
        label = "Flight Thrust Sensitivity (${String.format(Locale.US, "%.1fx", ctrl.movementSensitivity)})",
        value = ctrl.movementSensitivity,
        range = 0.3f..2.5f,
        onChange = { onUpdateControls(ctrl.copy(movementSensitivity = it)) }
    )
    SettingSliderRow(
        label = "Pinch Zoom Sensitivity (${String.format(Locale.US, "%.1fx", ctrl.zoomSensitivity)})",
        value = ctrl.zoomSensitivity,
        range = 0.3f..2.5f,
        onChange = { onUpdateControls(ctrl.copy(zoomSensitivity = it)) }
    )
    SettingSwitchRow("Invert Look Vertical Axis", ctrl.invertY) { onUpdateControls(ctrl.copy(invertY = it)) }
    SettingSwitchRow("Show Virtual Flight Joystick", ctrl.showVirtualJoystick) { onUpdateControls(ctrl.copy(showVirtualJoystick = it)) }
    SettingSwitchRow("Show Camera Roll Buttons", ctrl.showRollControls) { onUpdateControls(ctrl.copy(showRollControls = it)) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Joystick Placement", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            JoystickSide.entries.forEach { side ->
                val sel = ctrl.joystickSide == side
                FilterChip(
                    selected = sel,
                    onClick = { onUpdateControls(ctrl.copy(joystickSide = side)) },
                    label = { Text(side.name, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanTelemetry.copy(alpha = 0.22f),
                        selectedLabelColor = CyanTelemetry
                    )
                )
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = CosmicObsidian,
                checkedTrackColor = CyanTelemetry,
                uncheckedTrackColor = CosmicObsidian
            )
        )
    }
}

@Composable
private fun SettingSliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = CyanTelemetry, activeTrackColor = CyanTelemetry)
        )
    }
}
