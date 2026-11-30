package com.example.ui

import android.app.Application
import java.util.Locale
import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.astronomy.AstronomicalObject
import com.example.core.astronomy.DeepSpaceCatalog
import com.example.core.astronomy.ObjectType
import com.example.core.astronomy.OrbitalMechanics
import com.example.core.astronomy.VisualStyle
import com.example.core.math.CosmicConstants
import com.example.core.math.CosmicCoord
import com.example.core.math.Quatd
import com.example.core.math.Vec3d
import com.example.data.AppSettings
import com.example.data.BookmarkEntity
import com.example.data.ControlSettings
import com.example.data.DeviceCapabilityAssessor
import com.example.data.DeviceHardwareProfile
import com.example.data.GraphicsSettings
import com.example.data.OverlaySettings
import com.example.data.QualityPreset
import com.example.data.SettingsDataStore
import com.example.data.UniverseDatabase
import com.example.data.UniverseRepository
import com.example.renderer.FrameTelemetry
import com.example.renderer.UniverseRenderer
import com.example.simulation.CameraMode
import com.example.simulation.FastTravelController
import com.example.simulation.SimulationClock
import com.example.simulation.SpeedUnitPreset
import com.example.simulation.TimeSpeedPreset
import com.example.simulation.UniverseCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ActivePanel {
    NONE,
    INSPECTOR,
    SEARCH,
    BOOKMARKS,
    SETTINGS,
    TIME
}

data class UniverseUiState(
    val telemetry: FrameTelemetry = FrameTelemetry(),
    val selectedObject: AstronomicalObject? = null,
    val selectedChildren: List<AstronomicalObject> = emptyList(),
    val activePanel: ActivePanel = ActivePanel.NONE,
    val cameraMode: CameraMode = CameraMode.ORBIT,
    val autoScaleSpeed: Boolean = true,
    val currentMaxSpeedKmPerSec: Double = 2500.0,
    val timePreset: TimeSpeedPreset = TimeSpeedPreset.REALTIME,
    val isTimePaused: Boolean = false,
    val searchQuery: String = "",
    val searchCategory: ObjectType? = null,
    val searchResults: List<AstronomicalObject> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val hardwareProfile: DeviceHardwareProfile? = null,
    val hideAllHud: Boolean = false,
    val cruiseDirection: Int = 0, // 0 = idle, 1 = forward cruise, -1 = reverse cruise
    val screenshotStatusMessage: String? = null,
    val lastCapturedBitmap: Bitmap? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val db = UniverseDatabase.getInstance(application)
    private val repository = UniverseRepository(db, application)
    private val initialProfile = DeviceCapabilityAssessor.assess(application)
    private val settingsStore = SettingsDataStore(application, initialProfile.recommendedPreset)

    val clock = SimulationClock()
    val camera = UniverseCamera()
    val fastTravel = FastTravelController()

    private val _uiState = MutableStateFlow(
        UniverseUiState(
            hardwareProfile = initialProfile,
            settings = AppSettings(
                graphics = GraphicsSettings.forPreset(QualityPreset.AUTO, initialProfile.recommendedPreset)
            )
        )
    )
    val uiState: StateFlow<UniverseUiState> = _uiState.asStateFlow()

    private var catalogCache: List<AstronomicalObject> = DeepSpaceCatalog.allObjects
    private var catalogLookup: Map<String, AstronomicalObject> = catalogCache.associateBy { it.id }
    private var lastProceduralSectorKey: Triple<Long, Long, Long>? = null

    val renderer: UniverseRenderer = UniverseRenderer(
        context = application,
        camera = camera,
        clock = clock,
        fastTravel = fastTravel,
        onTelemetry = { telemetry ->
            handleFrameTelemetry(telemetry)
        },
        onGpuDetected = { gpuName ->
            val updatedProfile = DeviceCapabilityAssessor.assess(getApplication(), gpuName)
            _uiState.update { it.copy(hardwareProfile = updatedProfile) }
        }
    )

    init {
        // Initialize scene immediately at Earth
        renderer.updateCatalog(catalogCache)
        val earth = catalogLookup["sol_earth"] ?: catalogCache.first()
        val sun = catalogLookup["sol_sun"] ?: catalogCache.first()
        val j2000 = clock.j2000Days
        val earthCoord = OrbitalMechanics.resolveWorldCoord(earth, catalogLookup, j2000)
        val sunCoord = OrbitalMechanics.resolveWorldCoord(sun, catalogLookup, j2000)
        camera.initializeAtEarth(earthCoord, sunCoord)
        selectObject(earth, openPanel = false)

        viewModelScope.launch {
            runCatching {
                repository.ensureSeeded()
                val fullCatalog = repository.getAllCatalogSnapshot()
                if (fullCatalog.isNotEmpty()) {
                    catalogCache = fullCatalog
                    catalogLookup = fullCatalog.associateBy { it.id }
                    renderer.updateCatalog(fullCatalog)
                    refreshSearch()
                }
            }.onFailure { err ->
                Log.e("AstralisVM", "Catalog DB seeding/load failed, continuing with in-memory catalog", err)
            }
        }

        viewModelScope.launch {
            settingsStore.settings
                .catch { err -> Log.e("AstralisVM", "Failed reading settings DataStore", err) }
                .collect { appSettings ->
                    renderer.graphicsSettings = appSettings.graphics
                    renderer.overlaySettings = appSettings.overlays
                    _uiState.update {
                        it.copy(
                            settings = appSettings,
                            hideAllHud = appSettings.overlays.hideAllHud
                        )
                    }
                }
        }

        viewModelScope.launch {
            repository.bookmarks
                .catch { err -> Log.e("AstralisVM", "Failed observing bookmarks", err) }
                .collect { bmList ->
                    _uiState.update { it.copy(bookmarks = bmList) }
                }
        }
    }

    private fun handleFrameTelemetry(telemetry: FrameTelemetry) {
        // Dynamically stream procedural sector stars when exploring outside the Solar System
        val pc = telemetry.cameraCoord.sectorPc
        if (pc.length() > 1.5) {
            val cellSize = 18.0
            val key = Triple(
                kotlin.math.floor(pc.x / cellSize).toLong(),
                kotlin.math.floor(pc.y / cellSize).toLong(),
                kotlin.math.floor(pc.z / cellSize).toLong()
            )
            if (key != lastProceduralSectorKey) {
                lastProceduralSectorKey = key
                renderer.proceduralStars = repository.getNearbyProceduralStars(telemetry.cameraCoord)
            }
        } else if (lastProceduralSectorKey != null) {
            lastProceduralSectorKey = null
            renderer.proceduralStars = emptyList()
        }

        _uiState.update {
            it.copy(
                telemetry = telemetry,
                cameraMode = camera.mode,
                autoScaleSpeed = camera.autoScaleSpeed,
                currentMaxSpeedKmPerSec = camera.maxCruiseSpeedKmPerSec,
                isTimePaused = clock.isPaused
            )
        }
    }

    fun findObjectById(id: String): AstronomicalObject? {
        return catalogLookup[id] ?: repository.findProceduralById(id)
    }

    fun selectObject(obj: AstronomicalObject, openPanel: Boolean = true) {
        renderer.selectedObjectId = obj.id
        _uiState.update {
            it.copy(
                selectedObject = obj,
                activePanel = if (openPanel) ActivePanel.INSPECTOR else it.activePanel
            )
        }
        viewModelScope.launch {
            val children = repository.getChildrenOf(obj)
            _uiState.update { state ->
                if (state.selectedObject?.id == obj.id) {
                    state.copy(selectedChildren = children)
                } else state
            }
        }
    }

    fun onViewportTap(normX: Float, normY: Float) {
        val hit = renderer.findObjectAtScreenPos(normX, normY, _uiState.value.telemetry.markers)
        if (hit != null) {
            findObjectById(hit.objectId)?.let { obj ->
                selectObject(obj, openPanel = true)
            }
        } else if (_uiState.value.activePanel == ActivePanel.INSPECTOR) {
            setActivePanel(ActivePanel.NONE)
        }
    }

    fun onViewportDoubleTap(normX: Float, normY: Float) {
        val hit = renderer.findObjectAtScreenPos(normX, normY, _uiState.value.telemetry.markers) ?: return
        val obj = findObjectById(hit.objectId) ?: return
        flyToObject(obj)
    }

    fun focusAndOrbitObject(obj: AstronomicalObject) {
        fastTravel.cancel(camera)
        selectObject(obj, openPanel = false)
        val wCoord = OrbitalMechanics.resolveWorldCoord(obj, catalogLookup, clock.j2000Days)
        camera.focusOnObject(obj, wCoord, enterOrbit = true)
        _uiState.update { it.copy(cameraMode = camera.mode, cruiseDirection = 0, activePanel = ActivePanel.NONE) }
    }

    fun landOnObject(obj: AstronomicalObject) {
        fastTravel.cancel(camera)
        selectObject(obj, openPanel = false)
        val objCoord = OrbitalMechanics.resolveWorldCoord(obj, catalogLookup, clock.j2000Days)
        val sunObj = catalogLookup["sol_sun"]
        val sunCoord = sunObj?.let { OrbitalMechanics.resolveWorldCoord(it, catalogLookup, clock.j2000Days) }
            ?: CosmicCoord.ORIGIN
        camera.landOnObject(obj, objCoord, sunCoord)
        _uiState.update {
            it.copy(
                cameraMode = CameraMode.FREE_FLIGHT,
                cruiseDirection = 0,
                activePanel = ActivePanel.NONE
            )
        }
    }

    fun flyToObject(obj: AstronomicalObject) {
        selectObject(obj, openPanel = false)
        val wCoord = OrbitalMechanics.resolveWorldCoord(obj, catalogLookup, clock.j2000Days)
        fastTravel.beginTravel(camera, obj, wCoord)
        _uiState.update { it.copy(activePanel = ActivePanel.NONE, cameraMode = CameraMode.FAST_TRAVEL) }
    }

    fun flyToObjectById(id: String) {
        val obj = findObjectById(id) ?: return
        flyToObject(obj)
    }

    fun jumpToCoordinates(raDeg: Double, decDeg: Double, distanceLy: Double) {
        fastTravel.cancel(camera)
        val targetCoord = CosmicCoord.fromEquatorialLy(raDeg, decDeg, distanceLy)
        val syntheticTarget = AstronomicalObject(
            id = "custom_coord_${raDeg.toInt()}_${decDeg.toInt()}",
            name = "Custom Coordinate",
            catalogId = String.format(Locale.US, "RA %.1f° Dec %.1f°", raDeg, decDeg),
            type = ObjectType.COSMIC_STRUCTURE,
            subType = "User Waypoint",
            baseCoord = targetCoord,
            radiusKm = CosmicConstants.KM_PER_AU,
            dataSource = "Manual Navigation",
            dataQuality = com.example.core.astronomy.DataQuality.CONFIRMED,
            visualStyle = VisualStyle.COSMIC_FILAMENT,
            distanceFromEarthLy = distanceLy
        )
        fastTravel.beginTravel(camera, syntheticTarget, targetCoord)
        _uiState.update { it.copy(activePanel = ActivePanel.NONE, cameraMode = CameraMode.FAST_TRAVEL) }
    }

    fun toggleCameraMode() {
        if (fastTravel.isActive) {
            fastTravel.cancel(camera)
        }
        val next = if (camera.mode == CameraMode.ORBIT) CameraMode.FREE_FLIGHT else CameraMode.ORBIT
        val focusObj = _uiState.value.selectedObject ?: findObjectById(camera.focusObjectId)
        val focusCoord = focusObj?.let { OrbitalMechanics.resolveWorldCoord(it, catalogLookup, clock.j2000Days) }
        if (next == CameraMode.ORBIT && focusObj != null) {
            camera.focusObjectId = focusObj.id
        }
        camera.stopMovement()
        camera.switchMode(next, focusCoord, focusObj)
        _uiState.update { it.copy(cameraMode = camera.mode, cruiseDirection = 0) }
    }

    fun setFlightThrottle(forward: Double, strafe: Double, vertical: Double = 0.0) {
        if (camera.mode == CameraMode.ORBIT && (forward != 0.0 || strafe != 0.0 || vertical != 0.0)) {
            camera.switchMode(CameraMode.FREE_FLIGHT, null)
        }
        val sens = _uiState.value.settings.controls.movementSensitivity.toDouble()
        camera.throttleForward = forward * sens
        camera.throttleStrafe = strafe * sens
        camera.throttleVertical = vertical * sens
        if (forward != 0.0 || strafe != 0.0 || vertical != 0.0) {
            _uiState.update { it.copy(cruiseDirection = 0, cameraMode = camera.mode) }
        }
    }

    fun toggleCruise(direction: Int) {
        val nextDir = if (_uiState.value.cruiseDirection == direction) 0 else direction
        if (nextDir != 0 && camera.mode != CameraMode.FREE_FLIGHT) {
            camera.switchMode(CameraMode.FREE_FLIGHT, null)
        }
        val sens = _uiState.value.settings.controls.movementSensitivity.toDouble()
        camera.throttleForward = nextDir * 0.85 * sens
        camera.throttleStrafe = 0.0
        camera.throttleVertical = 0.0
        _uiState.update { it.copy(cruiseDirection = nextDir, cameraMode = camera.mode) }
    }

    fun multiplyFlightSpeed(factor: Double) {
        camera.multiplySpeed(factor)
        _uiState.update {
            it.copy(
                autoScaleSpeed = camera.autoScaleSpeed,
                currentMaxSpeedKmPerSec = camera.maxCruiseSpeedKmPerSec
            )
        }
    }

    fun setSpeedPreset(preset: SpeedUnitPreset) {
        camera.setSpeedPreset(preset)
        _uiState.update {
            it.copy(
                autoScaleSpeed = false,
                currentMaxSpeedKmPerSec = camera.maxCruiseSpeedKmPerSec
            )
        }
    }

    fun toggleAutoScaleSpeed() {
        camera.autoScaleSpeed = !camera.autoScaleSpeed
        _uiState.update { it.copy(autoScaleSpeed = camera.autoScaleSpeed) }
    }

    fun stopFlight() {
        camera.stopMovement()
        _uiState.update { it.copy(cruiseDirection = 0) }
    }

    fun cancelFastTravel() {
        fastTravel.cancel(camera)
        _uiState.update { it.copy(cameraMode = camera.mode) }
    }

    fun skipFastTravel() {
        val dest = fastTravel.targetObject
        val destCoord = dest?.let { OrbitalMechanics.resolveWorldCoord(it, catalogLookup, clock.j2000Days) } ?: CosmicCoord.ORIGIN
        fastTravel.skipToDestination(camera, destCoord)
        _uiState.update { it.copy(cameraMode = camera.mode) }
    }

    fun toggleFastTravelPause() {
        fastTravel.isPaused = !fastTravel.isPaused
    }

    fun cycleFastTravelSpeed() {
        fastTravel.speedMultiplier = when (fastTravel.speedMultiplier) {
            1f -> 2f
            2f -> 4f
            else -> 1f
        }
    }

    fun setTimePreset(preset: TimeSpeedPreset) {
        clock.setPreset(preset)
        _uiState.update { it.copy(timePreset = preset, isTimePaused = clock.isPaused) }
    }

    fun toggleTimePause() {
        val paused = clock.togglePause()
        _uiState.update { it.copy(isTimePaused = paused) }
    }

    fun resetTimeToPresent() {
        clock.resetToPresent()
    }

    fun jumpTimeDays(days: Double) {
        clock.jumpByDays(days)
    }

    fun setActivePanel(panel: ActivePanel) {
        _uiState.update {
            it.copy(activePanel = if (it.activePanel == panel) ActivePanel.NONE else panel)
        }
        if (panel == ActivePanel.SEARCH) {
            refreshSearch()
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        refreshSearch()
    }

    fun updateSearchCategory(cat: ObjectType?) {
        _uiState.update { it.copy(searchCategory = cat) }
        refreshSearch()
    }

    private fun refreshSearch() {
        val q = _uiState.value.searchQuery
        val cat = _uiState.value.searchCategory
        viewModelScope.launch {
            val res = repository.search(q, cat)
            _uiState.update { it.copy(searchResults = res) }
        }
    }

    fun saveCurrentBookmark(customTitle: String? = null) {
        val sel = _uiState.value.selectedObject
        val title = customTitle?.takeIf { it.isNotBlank() }
            ?: sel?.name
            ?: "Deep Space Sector"
        val subtitle = "${_uiState.value.telemetry.scaleLabel} · ${_uiState.value.telemetry.focusDistanceText}"
        viewModelScope.launch {
            repository.saveBookmark(
                title = title,
                subtitle = subtitle,
                targetObjectId = sel?.id,
                coord = camera.coord,
                orientation = camera.orientation,
                orbitDistanceKm = camera.orbitDistanceKm,
                isOrbitMode = camera.mode == CameraMode.ORBIT
            )
        }
    }

    fun openBookmark(bm: BookmarkEntity) {
        fastTravel.cancel(camera)
        val targetObj = bm.targetObjectId?.let { findObjectById(it) }
        if (targetObj != null && bm.isOrbitMode) {
            flyToObject(targetObj)
        } else {
            val savedCoord = CosmicCoord(
                sectorPc = Vec3d(bm.sectorPcX, bm.sectorPcY, bm.sectorPcZ),
                localKm = Vec3d(bm.localKmX, bm.localKmY, bm.localKmZ)
            )
            camera.coord = savedCoord
            camera.orientation = Quatd(bm.quatW, bm.quatX, bm.quatY, bm.quatZ).normalized()
            camera.mode = CameraMode.FREE_FLIGHT
            _uiState.update { it.copy(activePanel = ActivePanel.NONE, cameraMode = CameraMode.FREE_FLIGHT) }
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { repository.deleteBookmark(id) }
    }

    fun selectGraphicsPreset(preset: QualityPreset) {
        val rec = _uiState.value.hardwareProfile?.recommendedPreset ?: QualityPreset.MEDIUM
        val currentGfx = _uiState.value.settings.graphics
        val gfx = GraphicsSettings.forPreset(preset, rec).copy(
            autoExposureEnabled = currentGfx.autoExposureEnabled,
            manualExposureEv = currentGfx.manualExposureEv
        )
        updateGraphicsSettings(gfx)
    }

    fun toggleAutoExposure() {
        val current = _uiState.value.settings.graphics
        val next = current.copy(autoExposureEnabled = !current.autoExposureEnabled)
        renderer.graphicsSettings = next
        _uiState.update { it.copy(settings = it.settings.copy(graphics = next)) }
        updateGraphicsSettings(next)
    }

    fun setManualExposureEv(ev: Float) {
        val current = _uiState.value.settings.graphics
        val next = current.copy(
            autoExposureEnabled = false,
            manualExposureEv = ev.coerceIn(-2.0f, 2.0f)
        )
        renderer.graphicsSettings = next
        _uiState.update { it.copy(settings = it.settings.copy(graphics = next)) }
        updateGraphicsSettings(next)
    }

    fun updateGraphicsSettings(gfx: GraphicsSettings) {
        viewModelScope.launch { settingsStore.updateGraphics(gfx) }
    }

    fun updateControlSettings(ctrl: ControlSettings) {
        viewModelScope.launch { settingsStore.updateControls(ctrl) }
    }

    fun updateOverlaySettings(ov: OverlaySettings) {
        viewModelScope.launch { settingsStore.updateOverlays(ov) }
    }

    fun toggleHideAllHud() {
        _uiState.update { it.copy(hideAllHud = !it.hideAllHud, activePanel = ActivePanel.NONE) }
    }

    fun captureScreenshot() {
        renderer.requestScreenshot { bitmap ->
            viewModelScope.launch {
                val savedUri = saveBitmapToGallery(bitmap)
                _uiState.update {
                    it.copy(
                        lastCapturedBitmap = bitmap,
                        screenshotStatusMessage = if (savedUri != null) {
                            "Saved high-res frame to Pictures/Astralis"
                        } else {
                            "Captured frame in preview"
                        }
                    )
                }
            }
        }
    }

    fun dismissScreenshotPreview() {
        _uiState.update { it.copy(lastCapturedBitmap = null, screenshotStatusMessage = null) }
    }

    private suspend fun saveBitmapToGallery(bitmap: Bitmap): String? = withContext(Dispatchers.IO) {
        return@withContext runCatching {
            val resolver = getApplication<Application>().contentResolver
            val filename = "Astralis_${System.currentTimeMillis()}.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Astralis")
                }
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching null
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            uri.toString()
        }.getOrNull()
    }
}
