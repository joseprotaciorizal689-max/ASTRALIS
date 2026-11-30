package com.example.ui

import androidx.activity.compose.BackHandler
import java.util.Locale
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Exposure
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FlightLand
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.core.astronomy.OrbitalMechanics
import com.example.core.math.CosmicFormatter
import com.example.data.JoystickSide
import com.example.renderer.ConstellationLabel
import com.example.renderer.ScreenMarker
import com.example.renderer.UniverseViewport
import com.example.simulation.CameraMode
import com.example.simulation.SpeedUnitPreset
import com.example.ui.theme.AmberStar
import com.example.ui.theme.CosmicBorder
import com.example.ui.theme.CosmicObsidian
import com.example.ui.theme.CosmicPanel
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanTelemetry
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletNebula
import kotlin.math.roundToInt

@Composable
fun AstralisScreen(
    state: UniverseUiState,
    viewModel: MainViewModel
) {
    if (state.activePanel != ActivePanel.NONE) {
        BackHandler {
            viewModel.setActivePanel(ActivePanel.NONE)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 700.dp
        val screenMaxHeight = maxHeight
        val viewportWidthPx = constraints.maxWidth
        val viewportHeightPx = constraints.maxHeight

        // 1. Real-time GPU OpenGL ES 3.0 Universe Viewport
        UniverseViewport(
            renderer = viewModel.renderer,
            getControls = { state.settings.controls },
            getCurrentMinRadiusKm = { state.selectedObject?.radiusKm ?: 100.0 },
            resolutionScale = state.settings.graphics.resolutionScale,
            onTapSelect = { nx, ny -> viewModel.onViewportTap(nx, ny) },
            onDoubleTapFocus = { nx, ny -> viewModel.onViewportDoubleTap(nx, ny) },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Projected Screen-Space Reticles & Labels
        if (!state.hideAllHud) {
            ScreenSpaceMarkersLayer(
                markers = state.telemetry.markers,
                constellationLabels = state.telemetry.constellationLabels,
                showDistance = state.settings.overlays.showDistanceIndicators,
                viewportW = viewportWidthPx,
                viewportH = viewportHeightPx,
                onSelectMarker = { id ->
                    viewModel.findObjectById(id)?.let { viewModel.selectObject(it, openPanel = true) }
                }
            )
        }

        // 3. HUD Chrome (respecting safeDrawing & navigationBars insets)
        if (!state.hideAllHud) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                // TOP TELEMETRY & QUICK TOUR BAR
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TopTelemetryBar(
                        state = state,
                        onOpenInspector = { viewModel.setActivePanel(ActivePanel.INSPECTOR) },
                        onOpenSearch = { viewModel.setActivePanel(ActivePanel.SEARCH) },
                        onOpenBookmarks = { viewModel.setActivePanel(ActivePanel.BOOKMARKS) },
                        onOpenTime = { viewModel.setActivePanel(ActivePanel.TIME) },
                        onOpenSettings = { viewModel.setActivePanel(ActivePanel.SETTINGS) },
                        onCaptureScreenshot = { viewModel.captureScreenshot() },
                        onHideHud = { viewModel.toggleHideAllHud() }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AutoExposureHudButton(
                            enabled = state.settings.graphics.autoExposureEnabled,
                            exposureEv = state.telemetry.exposureEv,
                            onClick = { viewModel.toggleAutoExposure() }
                        )
                        QuickDestinationsStrip(
                            selectedId = state.selectedObject?.id,
                            onFlyToId = { id -> viewModel.flyToObjectById(id) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Active Fast-Travel Banner
                    AnimatedVisibility(
                        visible = state.telemetry.fastTravelState.isActive,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        FastTravelBanner(
                            ft = state.telemetry.fastTravelState,
                            onTogglePause = { viewModel.toggleFastTravelPause() },
                            onCycleSpeed = { viewModel.cycleFastTravelSpeed() },
                            onSkip = { viewModel.skipFastTravel() },
                            onCancel = { viewModel.cancelFastTravel() }
                        )
                    }
                }

                // ACTIVE SCIENTIFIC PANEL (Adaptive side dock on tablet/landscape, overlay sheet on phone)
                if (state.activePanel != ActivePanel.NONE) {
                    val panelModifier = if (isWide) {
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 92.dp, bottom = 76.dp)
                            .width(385.dp)
                            .fillMaxHeight()
                    } else {
                        Modifier
                            .align(Alignment.Center)
                            .padding(top = 86.dp, bottom = 72.dp)
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .heightIn(max = screenMaxHeight * 0.72f)
                    }

                    when (state.activePanel) {
                        ActivePanel.INSPECTOR -> {
                            state.selectedObject?.let { obj ->
                                ObjectInspectorPanel(
                                    obj = obj,
                                    children = state.selectedChildren,
                                    liveDistanceText = state.telemetry.focusDistanceText,
                                    onFlyTo = { viewModel.flyToObject(it) },
                                    onOrbit = { viewModel.focusAndOrbitObject(it) },
                                    onLand = { viewModel.landOnObject(it) },
                                    onBookmark = { viewModel.saveCurrentBookmark() },
                                    onSelectChild = { viewModel.flyToObject(it) },
                                    onClose = { viewModel.setActivePanel(ActivePanel.NONE) },
                                    modifier = panelModifier
                                )
                            }
                        }
                        ActivePanel.SEARCH -> {
                            SearchCatalogOverlay(
                                query = state.searchQuery,
                                selectedCategory = state.searchCategory,
                                results = state.searchResults,
                                onQueryChange = { viewModel.updateSearchQuery(it) },
                                onCategoryChange = { viewModel.updateSearchCategory(it) },
                                onInspectObject = { viewModel.selectObject(it, openPanel = true) },
                                onFlyToObject = { viewModel.flyToObject(it) },
                                onJumpCoordinates = { ra, dec, dist -> viewModel.jumpToCoordinates(ra, dec, dist) },
                                onClose = { viewModel.setActivePanel(ActivePanel.NONE) },
                                modifier = panelModifier
                            )
                        }
                        ActivePanel.SETTINGS -> {
                            SettingsAndOverlaysSheet(
                                settings = state.settings,
                                hardwareProfile = state.hardwareProfile,
                                onSelectPreset = { viewModel.selectGraphicsPreset(it) },
                                onUpdateGraphics = { viewModel.updateGraphicsSettings(it) },
                                onUpdateOverlays = { viewModel.updateOverlaySettings(it) },
                                onUpdateControls = { viewModel.updateControlSettings(it) },
                                onClose = { viewModel.setActivePanel(ActivePanel.NONE) },
                                modifier = panelModifier
                            )
                        }
                        ActivePanel.BOOKMARKS -> {
                            BookmarksSheet(
                                bookmarks = state.bookmarks,
                                onSaveCurrent = { viewModel.saveCurrentBookmark(it) },
                                onOpenBookmark = { viewModel.openBookmark(it) },
                                onDeleteBookmark = { viewModel.deleteBookmark(it) },
                                onClose = { viewModel.setActivePanel(ActivePanel.NONE) },
                                modifier = panelModifier
                            )
                        }
                        ActivePanel.TIME -> {
                            TimeSimulationSheet(
                                j2000Days = state.telemetry.j2000Days,
                                currentPreset = state.timePreset,
                                isPaused = state.isTimePaused,
                                onSelectPreset = { viewModel.setTimePreset(it) },
                                onTogglePause = { viewModel.toggleTimePause() },
                                onJumpDays = { viewModel.jumpTimeDays(it) },
                                onResetPresent = { viewModel.resetTimeToPresent() },
                                onClose = { viewModel.setActivePanel(ActivePanel.NONE) },
                                modifier = panelModifier
                            )
                        }
                        ActivePanel.NONE -> Unit
                    }
                }

                // BOTTOM FLIGHT CONSOLE & VIRTUAL JOYSTICK
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.settings.controls.showVirtualJoystick && state.activePanel == ActivePanel.NONE) {
                        val stickAlign = if (state.settings.controls.joystickSide == JoystickSide.LEFT) {
                            Alignment.Start
                        } else {
                            Alignment.End
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (stickAlign == Alignment.Start) Arrangement.Start else Arrangement.End,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            if (stickAlign == Alignment.Start) {
                                VirtualFlightJoystick(onThrustChange = { f, s -> viewModel.setFlightThrottle(f, s) })
                            }
                            if (state.settings.controls.showRollControls) {
                                Spacer(Modifier.width(10.dp))
                                RollControlsCluster(
                                    cruiseDirection = state.cruiseDirection,
                                    canLand = state.selectedObject?.let { obj ->
                                        obj.type == com.example.core.astronomy.ObjectType.PLANET ||
                                            obj.type == com.example.core.astronomy.ObjectType.DWARF_PLANET ||
                                            obj.type == com.example.core.astronomy.ObjectType.MOON ||
                                            obj.type == com.example.core.astronomy.ObjectType.EXOPLANET ||
                                            obj.type == com.example.core.astronomy.ObjectType.ASTEROID ||
                                            obj.type == com.example.core.astronomy.ObjectType.COMET
                                    } ?: false,
                                    onRollLeft = { viewModel.camera.addLookRotation(0.0, 0.0, -0.05) },
                                    onRollRight = { viewModel.camera.addLookRotation(0.0, 0.0, 0.05) },
                                    onToggleForwardCruise = { viewModel.toggleCruise(1) },
                                    onToggleReverseCruise = { viewModel.toggleCruise(-1) },
                                    onLand = { state.selectedObject?.let { viewModel.landOnObject(it) } },
                                    onStop = { viewModel.stopFlight() }
                                )
                            }
                            if (stickAlign == Alignment.End) {
                                Spacer(Modifier.width(10.dp))
                                VirtualFlightJoystick(onThrustChange = { f, s -> viewModel.setFlightThrottle(f, s) })
                            }
                        }
                    }

                    BottomFlightConsole(
                        state = state,
                        onToggleMode = { viewModel.toggleCameraMode() },
                        onDecreaseSpeed = { viewModel.multiplyFlightSpeed(0.35) },
                        onIncreaseSpeed = { viewModel.multiplyFlightSpeed(2.8) },
                        onToggleAutoSpeed = { viewModel.toggleAutoScaleSpeed() },
                        onSelectSpeedPreset = { viewModel.setSpeedPreset(it) },
                        onStop = { viewModel.stopFlight() },
                        onToggleTimePause = { viewModel.toggleTimePause() },
                        onOpenTimePanel = { viewModel.setActivePanel(ActivePanel.TIME) }
                    )
                }
            }
        } else {
            // Immersive / Screenshot Mode minimal floating controls
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = CosmicPanel,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, CyanTelemetry),
                    modifier = Modifier
                        .clickable { viewModel.captureScreenshot() }
                        .minimumInteractiveComponentSize()
                        .testTag("immersive_capture_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Capture screenshot", tint = CyanTelemetry, modifier = Modifier.size(18.dp))
                        Text("Capture", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                    }
                }
                Surface(
                    color = CosmicPanel,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, CosmicBorder),
                    modifier = Modifier
                        .clickable { viewModel.toggleHideAllHud() }
                        .minimumInteractiveComponentSize()
                        .testTag("restore_hud_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = "Show HUD", tint = TextPrimary, modifier = Modifier.size(18.dp))
                        Text("Show HUD", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                    }
                }
            }
        }

        // Screenshot Preview Dialog
        state.lastCapturedBitmap?.let { bmp ->
            Dialog(onDismissRequest = { viewModel.dismissScreenshotPreview() }) {
                Surface(
                    color = CosmicPanel,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, CyanTelemetry)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("OBSERVATION CAPTURED", style = MaterialTheme.typography.titleMedium, color = CyanTelemetry)
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Captured cosmic observation",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .border(1.dp, CosmicBorder, RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = state.screenshotStatusMessage ?: "Frame captured",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Button(
                            onClick = { viewModel.dismissScreenshotPreview() },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = CyanTelemetry, contentColor = CosmicObsidian)
                        ) {
                            Text("Done")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenSpaceMarkersLayer(
    markers: List<ScreenMarker>,
    constellationLabels: List<ConstellationLabel>,
    showDistance: Boolean,
    viewportW: Int,
    viewportH: Int,
    onSelectMarker: (String) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Draw selection reticle bracket on Canvas
        val selected = markers.firstOrNull {
            it.isSelected && it.screenXNorm.isFinite() && it.screenYNorm.isFinite()
        }
        if (selected != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = selected.screenXNorm * size.width
                val cy = selected.screenYNorm * size.height
                if (cx.isFinite() && cy.isFinite()) {
                    val r = 24.dp.toPx()
                    val arm = 8.dp.toPx()
                    val c = CyanTelemetry
                    // 4 corner scientific target brackets
                    drawLine(c, Offset(cx - r, cy - r), Offset(cx - r + arm, cy - r), 2f)
                    drawLine(c, Offset(cx - r, cy - r), Offset(cx - r, cy - r + arm), 2f)
                    drawLine(c, Offset(cx + r, cy - r), Offset(cx + r - arm, cy - r), 2f)
                    drawLine(c, Offset(cx + r, cy - r), Offset(cx + r, cy - r + arm), 2f)
                    drawLine(c, Offset(cx - r, cy + r), Offset(cx - r + arm, cy + r), 2f)
                    drawLine(c, Offset(cx - r, cy + r), Offset(cx - r, cy + r - arm), 2f)
                    drawLine(c, Offset(cx + r, cy + r), Offset(cx + r - arm, cy + r), 2f)
                    drawLine(c, Offset(cx + r, cy + r), Offset(cx + r, cy + r - arm), 2f)
                }
            }
        }

        constellationLabels.forEach { cl ->
            if (!cl.screenXNorm.isFinite() || !cl.screenYNorm.isFinite()) return@forEach
            val px = (cl.screenXNorm * viewportW)
            val py = (cl.screenYNorm * viewportH)
            if (!px.isFinite() || !py.isFinite()) return@forEach
            Text(
                text = cl.name.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = CyanTelemetry.copy(alpha = 0.45f),
                modifier = Modifier.offset {
                    IntOffset(
                        px.roundToInt() - 30,
                        py.roundToInt() - 10
                    )
                }
            )
        }

        markers.forEach { m ->
            if (!m.screenXNorm.isFinite() || !m.screenYNorm.isFinite()) return@forEach
            val px = (m.screenXNorm * viewportW)
            val py = (m.screenYNorm * viewportH)
            if (!px.isFinite() || !py.isFinite()) return@forEach
            val labelColor = if (m.isSelected) CyanTelemetry else if (m.isProcedural) VioletNebula else TextPrimary
            Row(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            px.roundToInt() + 14,
                            py.roundToInt() - 14
                        )
                    }
                    .clickable { onSelectMarker(m.objectId) }
                    .background(CosmicObsidian.copy(alpha = if (m.isSelected) 0.72f else 0.35f), RoundedCornerShape(3.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = m.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = labelColor
                )
                if (showDistance) {
                    Text(
                        text = m.distanceText,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun TopTelemetryBar(
    state: UniverseUiState,
    onOpenInspector: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenTime: () -> Unit,
    onOpenSettings: () -> Unit,
    onCaptureScreenshot: () -> Unit,
    onHideHud: () -> Unit
) {
    Surface(
        color = CosmicPanel,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, CosmicBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Selected Target Pill
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onOpenInspector() }
                    .padding(end = 6.dp)
                    .testTag("target_summary_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Default.Info, contentDescription = "Inspect target", tint = CyanTelemetry, modifier = Modifier.size(18.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = state.selectedObject?.name ?: "Deep Space",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = state.telemetry.focusDistanceText,
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanTelemetry
                        )
                    }
                    if (state.settings.overlays.showScaleIndicator) {
                        Text(
                            text = "${state.telemetry.scaleLabel} · ${state.telemetry.fps} FPS",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Action Buttons (all >= 48dp touch targets via IconButton)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onOpenSearch, modifier = Modifier.testTag("search_button")) {
                    Icon(Icons.Default.Search, contentDescription = "Search catalog", tint = CyanTelemetry)
                }
                IconButton(onClick = onOpenBookmarks, modifier = Modifier.testTag("bookmarks_button")) {
                    Icon(Icons.Default.Bookmarks, contentDescription = "Bookmarks", tint = AmberStar)
                }
                IconButton(onClick = onOpenTime, modifier = Modifier.testTag("time_button")) {
                    Icon(Icons.Default.Schedule, contentDescription = "Simulation time", tint = TextPrimary)
                }
                IconButton(onClick = onCaptureScreenshot, modifier = Modifier.testTag("screenshot_button")) {
                    Icon(Icons.Default.CameraAlt, contentDescription = "Capture screenshot", tint = TextPrimary)
                }
                IconButton(onClick = onHideHud, modifier = Modifier.testTag("hide_hud_button")) {
                    Icon(Icons.Default.VisibilityOff, contentDescription = "Hide HUD", tint = TextSecondary)
                }
                IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("settings_button")) {
                    Icon(Icons.Default.Tune, contentDescription = "Settings and overlays", tint = TextPrimary)
                }
            }
        }
    }
}

@Composable
internal fun AutoExposureHudButton(
    enabled: Boolean,
    exposureEv: Float,
    onClick: () -> Unit
) {
    val evText = String.format(Locale.US, "%+.1f EV", exposureEv)
    Surface(
        color = if (enabled) CyanTelemetry.copy(alpha = 0.22f) else CosmicPanel,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, if (enabled) CyanTelemetry else CosmicBorder),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag("auto_exposure_button")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (enabled) Icons.Default.BrightnessAuto else Icons.Default.Exposure,
                contentDescription = if (enabled) "Disable Auto Exposure" else "Enable Auto Exposure",
                tint = if (enabled) CyanTelemetry else TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (enabled) "AUTO EXP · $evText" else "MANUAL · $evText",
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled) CyanTelemetry else TextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun QuickDestinationsStrip(
    selectedId: String?,
    onFlyToId: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val destinations = listOf(
        "sol_earth" to "Earth",
        "sol_moon" to "Moon",
        "sol_mars" to "Mars",
        "sol_jupiter" to "Jupiter",
        "sol_saturn" to "Saturn",
        "sol_sun" to "Sun",
        "exo_proxima_b" to "Proxima b",
        "bh_sgra" to "Sgr A*",
        "neb_m42" to "M42 Orion",
        "gal_andromeda" to "Andromeda",
        "bh_m87" to "M87*",
        "struct_laniakea" to "Laniakea"
    )
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        destinations.forEach { (id, label) ->
            val active = selectedId == id
            Surface(
                color = if (active) CyanTelemetry.copy(alpha = 0.22f) else CosmicPanel,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, if (active) CyanTelemetry else CosmicBorder),
                modifier = Modifier
                    .clickable { onFlyToId(id) }
                    .testTag("quick_dest_$id")
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) CyanTelemetry else TextSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun FastTravelBanner(
    ft: com.example.simulation.FastTravelState,
    onTogglePause: () -> Unit,
    onCycleSpeed: () -> Unit,
    onSkip: () -> Unit,
    onCancel: () -> Unit
) {
    Surface(
        color = CosmicPanel,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, CyanTelemetry),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("fast_travel_banner")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("WARP TRANSIT → ${ft.destinationName.uppercase()}", style = MaterialTheme.typography.titleSmall, color = CyanTelemetry)
                    Text(
                        text = "${ft.remainingDistanceText} remaining · ${ft.currentSpeedText} · ${ft.scaleLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Row {
                    IconButton(onClick = onTogglePause, modifier = Modifier.size(38.dp)) {
                        Icon(if (ft.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = "Pause travel", tint = TextPrimary)
                    }
                    IconButton(onClick = onCycleSpeed, modifier = Modifier.size(38.dp)) {
                        Text("${ft.speedMultiplier.toInt()}×", style = MaterialTheme.typography.labelMedium, color = AmberStar)
                    }
                    IconButton(onClick = onSkip, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Skip travel", tint = CyanTelemetry)
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel travel", tint = CrimsonAlert)
                    }
                }
            }
            LinearProgressIndicator(
                progress = { ft.progress },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = CyanTelemetry,
                trackColor = CosmicObsidian
            )
        }
    }
}

@Composable
private fun RollControlsCluster(
    cruiseDirection: Int,
    canLand: Boolean,
    onRollLeft: () -> Unit,
    onRollRight: () -> Unit,
    onToggleForwardCruise: () -> Unit,
    onToggleReverseCruise: () -> Unit,
    onLand: () -> Unit,
    onStop: () -> Unit
) {
    Surface(
        color = CosmicPanel,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, CosmicBorder)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(2.dp)) {
            IconButton(onClick = onRollLeft, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.RotateLeft, contentDescription = "Roll left", tint = TextPrimary)
            }
            IconButton(onClick = onRollRight, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.RotateRight, contentDescription = "Roll right", tint = TextPrimary)
            }
            IconButton(
                onClick = onToggleReverseCruise,
                modifier = Modifier.size(44.dp).testTag("reverse_cruise_button")
            ) {
                Icon(
                    Icons.Default.FastRewind,
                    contentDescription = "Reverse cruise",
                    tint = if (cruiseDirection < 0) AmberStar else TextSecondary
                )
            }
            IconButton(
                onClick = onToggleForwardCruise,
                modifier = Modifier.size(44.dp).testTag("forward_cruise_button")
            ) {
                Icon(
                    Icons.Default.FastForward,
                    contentDescription = "Forward cruise",
                    tint = if (cruiseDirection > 0) CyanTelemetry else TextPrimary
                )
            }
            if (canLand) {
                IconButton(
                    onClick = onLand,
                    modifier = Modifier.size(44.dp).testTag("hud_land_button")
                ) {
                    Icon(Icons.Default.FlightLand, contentDescription = "Land on surface", tint = CyanTelemetry)
                }
            }
            IconButton(onClick = onStop, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.Stop, contentDescription = "All stop", tint = CrimsonAlert)
            }
        }
    }
}

@Composable
private fun BottomFlightConsole(
    state: UniverseUiState,
    onToggleMode: () -> Unit,
    onDecreaseSpeed: () -> Unit,
    onIncreaseSpeed: () -> Unit,
    onToggleAutoSpeed: () -> Unit,
    onSelectSpeedPreset: (SpeedUnitPreset) -> Unit,
    onStop: () -> Unit,
    onToggleTimePause: () -> Unit,
    onOpenTimePanel: () -> Unit
) {
    var showSpeedPresets by remember { mutableStateOf(false) }

    Surface(
        color = CosmicPanel,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, CosmicBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Camera Mode Toggle
            OutlinedButton(
                onClick = onToggleMode,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, CyanTelemetry),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("camera_mode_toggle")
            ) {
                Text(
                    text = state.cameraMode.label.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanTelemetry
                )
            }

            // Velocity & Speed Stepper
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = onDecreaseSpeed, modifier = Modifier.size(40.dp).testTag("speed_decrease_button")) {
                    Icon(Icons.Default.Remove, contentDescription = "Decrease speed", tint = TextPrimary)
                }
                Box {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable { showSpeedPresets = true }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .testTag("speed_display_button")
                    ) {
                        val activeSpeed = if (state.telemetry.speedKmPerSec > 0.01) {
                            CosmicFormatter.formatSpeedKmPerSec(state.telemetry.speedKmPerSec)
                        } else {
                            CosmicFormatter.formatSpeedKmPerSec(state.currentMaxSpeedKmPerSec)
                        }
                        Text(activeSpeed, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                        Text(
                            text = if (state.autoScaleSpeed) "AUTO CRUISE" else "MANUAL LIMIT",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.autoScaleSpeed) CyanTelemetry else AmberStar
                        )
                    }
                    DropdownMenu(
                        expanded = showSpeedPresets,
                        onDismissRequest = { showSpeedPresets = false },
                        modifier = Modifier.background(CosmicObsidian)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Auto Scale-Adaptive Speed", color = CyanTelemetry) },
                            onClick = {
                                if (!state.autoScaleSpeed) onToggleAutoSpeed()
                                showSpeedPresets = false
                            }
                        )
                        SpeedUnitPreset.entries.forEach { preset ->
                            DropdownMenuItem(
                                text = { Text(preset.label, color = TextPrimary) },
                                onClick = {
                                    onSelectSpeedPreset(preset)
                                    showSpeedPresets = false
                                }
                            )
                        }
                    }
                }
                IconButton(onClick = onIncreaseSpeed, modifier = Modifier.size(40.dp).testTag("speed_increase_button")) {
                    Icon(Icons.Default.Add, contentDescription = "Increase speed", tint = TextPrimary)
                }
                IconButton(onClick = onStop, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.Stop, contentDescription = "Stop", tint = CrimsonAlert)
                }
            }

            // Simulation Epoch Pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clickable { onOpenTimePanel() }
                    .padding(horizontal = 4.dp)
            ) {
                IconButton(onClick = onToggleTimePause, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = if (state.isTimePaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = "Pause/Resume time",
                        tint = if (state.isTimePaused) AmberStar else CyanTelemetry
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = OrbitalMechanics.formatJ2000Date(state.telemetry.j2000Days).substringBefore(" UTC"),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = if (state.isTimePaused) "PAUSED" else state.timePreset.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.isTimePaused) AmberStar else TextSecondary
                    )
                }
            }
        }
    }
}
