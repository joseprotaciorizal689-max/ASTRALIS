package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.astralisDataStore by preferencesDataStore(name = "astralis_settings")

enum class JoystickSide { LEFT, RIGHT }

data class ControlSettings(
    val cameraSensitivity: Float = 1.0f,
    val movementSensitivity: Float = 1.0f,
    val zoomSensitivity: Float = 1.0f,
    val invertY: Boolean = false,
    val showVirtualJoystick: Boolean = true,
    val showRollControls: Boolean = true,
    val joystickSide: JoystickSide = JoystickSide.LEFT
)

data class OverlaySettings(
    val showOrbitPaths: Boolean = true,
    val showConstellationLines: Boolean = true,
    val showConstellationLabels: Boolean = true,
    val showCelestialGrid: Boolean = false,
    val showGalacticPlane: Boolean = false,
    val showEclipticPlane: Boolean = false,
    val showObjectLabels: Boolean = true,
    val showDistanceIndicators: Boolean = true,
    val showScaleIndicator: Boolean = true,
    val hideAllHud: Boolean = false
)

data class AppSettings(
    val graphics: GraphicsSettings = GraphicsSettings(),
    val controls: ControlSettings = ControlSettings(),
    val overlays: OverlaySettings = OverlaySettings()
)

class SettingsDataStore(
    private val context: Context,
    private val recommendedPreset: QualityPreset
) {
    private object Keys {
        val PRESET = stringPreferencesKey("gfx_preset")
        val RES_SCALE = floatPreferencesKey("gfx_res_scale")
        val STAR_LIMIT = intPreferencesKey("gfx_star_limit")
        val STAR_BRIGHTNESS = floatPreferencesKey("gfx_star_brightness")
        val STAR_STREAKS = floatPreferencesKey("gfx_star_streaks")
        val SURFACE_DETAIL = intPreferencesKey("gfx_surface_detail")
        val ATMO_QUALITY = intPreferencesKey("gfx_atmo_quality")
        val CLOUDS = booleanPreferencesKey("gfx_clouds")
        val BLOOM = booleanPreferencesKey("gfx_bloom")
        val AUTO_EXPOSURE = booleanPreferencesKey("gfx_auto_exposure")
        val MANUAL_EXPOSURE_EV = floatPreferencesKey("gfx_manual_exposure_ev")
        val NEBULA_DETAIL = intPreferencesKey("gfx_nebula_detail")
        val GALAXY_DETAIL = intPreferencesKey("gfx_galaxy_detail")
        val BH_QUALITY = intPreferencesKey("gfx_bh_quality")
        val TARGET_FPS = intPreferencesKey("gfx_target_fps")
        val ADAPTIVE_GFX = booleanPreferencesKey("gfx_adaptive")

        val CAM_SENS = floatPreferencesKey("ctrl_cam_sens")
        val MOVE_SENS = floatPreferencesKey("ctrl_move_sens")
        val ZOOM_SENS = floatPreferencesKey("ctrl_zoom_sens")
        val INVERT_Y = booleanPreferencesKey("ctrl_invert_y")
        val SHOW_JOYSTICK = booleanPreferencesKey("ctrl_show_joystick")
        val SHOW_ROLL = booleanPreferencesKey("ctrl_show_roll")
        val JOYSTICK_SIDE = stringPreferencesKey("ctrl_joystick_side")

        val OVERLAY_ORBITS = booleanPreferencesKey("ov_orbits")
        val OVERLAY_CONST_LINES = booleanPreferencesKey("ov_const_lines")
        val OVERLAY_CONST_LABELS = booleanPreferencesKey("ov_const_labels")
        val OVERLAY_GRID = booleanPreferencesKey("ov_grid")
        val OVERLAY_GALACTIC = booleanPreferencesKey("ov_galactic")
        val OVERLAY_ECLIPTIC = booleanPreferencesKey("ov_ecliptic")
        val OVERLAY_LABELS = booleanPreferencesKey("ov_labels")
        val OVERLAY_DIST = booleanPreferencesKey("ov_dist")
        val OVERLAY_SCALE = booleanPreferencesKey("ov_scale")
    }

    val settings: Flow<AppSettings> = context.astralisDataStore.data.map { prefs ->
        val presetName = prefs[Keys.PRESET] ?: QualityPreset.AUTO.name
        val preset = runCatching { QualityPreset.valueOf(presetName) }.getOrDefault(QualityPreset.AUTO)
        val defaults = GraphicsSettings.forPreset(preset, recommendedPreset)

        val gfx = if (preset == QualityPreset.CUSTOM) {
            GraphicsSettings(
                preset = QualityPreset.CUSTOM,
                resolutionScale = prefs[Keys.RES_SCALE] ?: defaults.resolutionScale,
                starCountLimit = prefs[Keys.STAR_LIMIT] ?: defaults.starCountLimit,
                starBrightness = prefs[Keys.STAR_BRIGHTNESS] ?: defaults.starBrightness,
                starStreakIntensity = prefs[Keys.STAR_STREAKS] ?: defaults.starStreakIntensity,
                surfaceDetailQuality = prefs[Keys.SURFACE_DETAIL] ?: defaults.surfaceDetailQuality,
                atmosphereQuality = prefs[Keys.ATMO_QUALITY] ?: defaults.atmosphereQuality,
                cloudLayerEnabled = prefs[Keys.CLOUDS] ?: defaults.cloudLayerEnabled,
                hdrBloomEnabled = prefs[Keys.BLOOM] ?: defaults.hdrBloomEnabled,
                autoExposureEnabled = prefs[Keys.AUTO_EXPOSURE] ?: defaults.autoExposureEnabled,
                manualExposureEv = prefs[Keys.MANUAL_EXPOSURE_EV] ?: defaults.manualExposureEv,
                volumetricNebulaDetail = prefs[Keys.NEBULA_DETAIL] ?: defaults.volumetricNebulaDetail,
                galaxyDetailQuality = prefs[Keys.GALAXY_DETAIL] ?: defaults.galaxyDetailQuality,
                blackHoleLensingQuality = prefs[Keys.BH_QUALITY] ?: defaults.blackHoleLensingQuality,
                targetFps = prefs[Keys.TARGET_FPS] ?: defaults.targetFps,
                adaptiveQualityEnabled = prefs[Keys.ADAPTIVE_GFX] ?: true
            )
        } else {
            defaults.copy(
                autoExposureEnabled = prefs[Keys.AUTO_EXPOSURE] ?: defaults.autoExposureEnabled,
                manualExposureEv = prefs[Keys.MANUAL_EXPOSURE_EV] ?: defaults.manualExposureEv,
                adaptiveQualityEnabled = prefs[Keys.ADAPTIVE_GFX] ?: true
            )
        }

        val controls = ControlSettings(
            cameraSensitivity = prefs[Keys.CAM_SENS] ?: 1.0f,
            movementSensitivity = prefs[Keys.MOVE_SENS] ?: 1.0f,
            zoomSensitivity = prefs[Keys.ZOOM_SENS] ?: 1.0f,
            invertY = prefs[Keys.INVERT_Y] ?: false,
            showVirtualJoystick = prefs[Keys.SHOW_JOYSTICK] ?: true,
            showRollControls = prefs[Keys.SHOW_ROLL] ?: true,
            joystickSide = runCatching {
                JoystickSide.valueOf(prefs[Keys.JOYSTICK_SIDE] ?: JoystickSide.LEFT.name)
            }.getOrDefault(JoystickSide.LEFT)
        )

        val overlays = OverlaySettings(
            showOrbitPaths = prefs[Keys.OVERLAY_ORBITS] ?: true,
            showConstellationLines = prefs[Keys.OVERLAY_CONST_LINES] ?: true,
            showConstellationLabels = prefs[Keys.OVERLAY_CONST_LABELS] ?: true,
            showCelestialGrid = prefs[Keys.OVERLAY_GRID] ?: false,
            showGalacticPlane = prefs[Keys.OVERLAY_GALACTIC] ?: false,
            showEclipticPlane = prefs[Keys.OVERLAY_ECLIPTIC] ?: false,
            showObjectLabels = prefs[Keys.OVERLAY_LABELS] ?: true,
            showDistanceIndicators = prefs[Keys.OVERLAY_DIST] ?: true,
            showScaleIndicator = prefs[Keys.OVERLAY_SCALE] ?: true
        )

        AppSettings(gfx, controls, overlays)
    }

    suspend fun updateGraphics(gfx: GraphicsSettings) {
        context.astralisDataStore.edit { prefs ->
            prefs[Keys.PRESET] = gfx.preset.name
            prefs[Keys.RES_SCALE] = gfx.resolutionScale
            prefs[Keys.STAR_LIMIT] = gfx.starCountLimit
            prefs[Keys.STAR_BRIGHTNESS] = gfx.starBrightness
            prefs[Keys.STAR_STREAKS] = gfx.starStreakIntensity
            prefs[Keys.SURFACE_DETAIL] = gfx.surfaceDetailQuality
            prefs[Keys.ATMO_QUALITY] = gfx.atmosphereQuality
            prefs[Keys.CLOUDS] = gfx.cloudLayerEnabled
            prefs[Keys.BLOOM] = gfx.hdrBloomEnabled
            prefs[Keys.AUTO_EXPOSURE] = gfx.autoExposureEnabled
            prefs[Keys.MANUAL_EXPOSURE_EV] = gfx.manualExposureEv
            prefs[Keys.NEBULA_DETAIL] = gfx.volumetricNebulaDetail
            prefs[Keys.GALAXY_DETAIL] = gfx.galaxyDetailQuality
            prefs[Keys.BH_QUALITY] = gfx.blackHoleLensingQuality
            prefs[Keys.TARGET_FPS] = gfx.targetFps
            prefs[Keys.ADAPTIVE_GFX] = gfx.adaptiveQualityEnabled
        }
    }

    suspend fun updateControls(ctrl: ControlSettings) {
        context.astralisDataStore.edit { prefs ->
            prefs[Keys.CAM_SENS] = ctrl.cameraSensitivity
            prefs[Keys.MOVE_SENS] = ctrl.movementSensitivity
            prefs[Keys.ZOOM_SENS] = ctrl.zoomSensitivity
            prefs[Keys.INVERT_Y] = ctrl.invertY
            prefs[Keys.SHOW_JOYSTICK] = ctrl.showVirtualJoystick
            prefs[Keys.SHOW_ROLL] = ctrl.showRollControls
            prefs[Keys.JOYSTICK_SIDE] = ctrl.joystickSide.name
        }
    }

    suspend fun updateOverlays(ov: OverlaySettings) {
        context.astralisDataStore.edit { prefs ->
            prefs[Keys.OVERLAY_ORBITS] = ov.showOrbitPaths
            prefs[Keys.OVERLAY_CONST_LINES] = ov.showConstellationLines
            prefs[Keys.OVERLAY_CONST_LABELS] = ov.showConstellationLabels
            prefs[Keys.OVERLAY_GRID] = ov.showCelestialGrid
            prefs[Keys.OVERLAY_GALACTIC] = ov.showGalacticPlane
            prefs[Keys.OVERLAY_ECLIPTIC] = ov.showEclipticPlane
            prefs[Keys.OVERLAY_LABELS] = ov.showObjectLabels
            prefs[Keys.OVERLAY_DIST] = ov.showDistanceIndicators
            prefs[Keys.OVERLAY_SCALE] = ov.showScaleIndicator
        }
    }
}
