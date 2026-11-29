package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build

enum class QualityPreset(val label: String) {
    AUTO("Auto (Recommended)"),
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
    ULTRA("Ultra"),
    CUSTOM("Custom")
}

data class DeviceHardwareProfile(
    val totalRamMb: Long,
    val cpuCores: Int,
    val isLowRamDevice: Boolean,
    val recommendedPreset: QualityPreset,
    val gpuRenderer: String = "OpenGL ES 3.0",
    val summary: String
)

data class GraphicsSettings(
    val preset: QualityPreset = QualityPreset.AUTO,
    val resolutionScale: Float = 0.90f,
    val starCountLimit: Int = 3500,
    val starBrightness: Float = 1.0f,
    val starStreakIntensity: Float = 1.0f,
    val surfaceDetailQuality: Int = 2, // 1=Fast, 2=Standard, 3=High
    val atmosphereQuality: Int = 2, // 0=Off, 1=Simple, 2=Rayleigh+Mie
    val cloudLayerEnabled: Boolean = true,
    val hdrBloomEnabled: Boolean = true,
    val autoExposureEnabled: Boolean = true,
    val manualExposureEv: Float = 0.0f,
    val volumetricNebulaDetail: Int = 2, // 1=Low, 2=Medium, 3=High
    val galaxyDetailQuality: Int = 2, // 1=Fast, 2=Balanced, 3=High/Instanced
    val blackHoleLensingQuality: Int = 2, // 1=Fast, 2=Relativistic Doppler
    val targetFps: Int = 60,
    val adaptiveQualityEnabled: Boolean = true
) {
    companion object {
        fun forPreset(preset: QualityPreset, deviceRecommended: QualityPreset): GraphicsSettings {
            val effective = if (preset == QualityPreset.AUTO) deviceRecommended else preset
            return when (effective) {
                QualityPreset.LOW -> GraphicsSettings(
                    preset = preset,
                    resolutionScale = 0.70f,
                    starCountLimit = 1800,
                    starBrightness = 0.95f,
                    starStreakIntensity = 0.75f,
                    surfaceDetailQuality = 1,
                    atmosphereQuality = 1,
                    cloudLayerEnabled = false,
                    hdrBloomEnabled = false,
                    volumetricNebulaDetail = 1,
                    galaxyDetailQuality = 1,
                    blackHoleLensingQuality = 1,
                    targetFps = 30
                )
                QualityPreset.MEDIUM -> GraphicsSettings(
                    preset = preset,
                    resolutionScale = 0.85f,
                    starCountLimit = 3200,
                    starBrightness = 1.0f,
                    starStreakIntensity = 1.0f,
                    surfaceDetailQuality = 2,
                    atmosphereQuality = 2,
                    cloudLayerEnabled = true,
                    hdrBloomEnabled = true,
                    volumetricNebulaDetail = 2,
                    galaxyDetailQuality = 2,
                    blackHoleLensingQuality = 1,
                    targetFps = 60
                )
                QualityPreset.HIGH -> GraphicsSettings(
                    preset = preset,
                    resolutionScale = 1.0f,
                    starCountLimit = 4800,
                    starBrightness = 1.05f,
                    starStreakIntensity = 1.0f,
                    surfaceDetailQuality = 3,
                    atmosphereQuality = 2,
                    cloudLayerEnabled = true,
                    hdrBloomEnabled = true,
                    volumetricNebulaDetail = 2,
                    galaxyDetailQuality = 3,
                    blackHoleLensingQuality = 2,
                    targetFps = 60
                )
                QualityPreset.ULTRA -> GraphicsSettings(
                    preset = preset,
                    resolutionScale = 1.0f,
                    starCountLimit = 6000,
                    starBrightness = 1.15f,
                    starStreakIntensity = 1.15f,
                    surfaceDetailQuality = 3,
                    atmosphereQuality = 2,
                    cloudLayerEnabled = true,
                    hdrBloomEnabled = true,
                    volumetricNebulaDetail = 3,
                    galaxyDetailQuality = 3,
                    blackHoleLensingQuality = 2,
                    targetFps = 90
                )
                QualityPreset.AUTO, QualityPreset.CUSTOM -> forPreset(QualityPreset.HIGH, deviceRecommended)
            }
        }
    }
}

object DeviceCapabilityAssessor {
    fun assess(context: Context, gpuRenderer: String = "Detecting GPU..."): DeviceHardwareProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val isLowRam = am.isLowRamDevice

        val lowerGpu = gpuRenderer.lowercase()
        val isSoftwareOrEmulator = lowerGpu.contains("swiftshader") ||
            lowerGpu.contains("llvmpipe") ||
            lowerGpu.contains("emulator") ||
            Build.FINGERPRINT.contains("generic")

        val recommended = when {
            isLowRam || totalRamMb < 3200 -> QualityPreset.LOW
            isSoftwareOrEmulator -> QualityPreset.MEDIUM
            totalRamMb >= 7500 && cpuCores >= 8 -> QualityPreset.HIGH
            totalRamMb >= 4500 && cpuCores >= 6 -> QualityPreset.MEDIUM
            else -> QualityPreset.LOW
        }

        val summary = "${totalRamMb / 1024.0} GB RAM · $cpuCores Cores · Recommended: ${recommended.label}"
        return DeviceHardwareProfile(
            totalRamMb = totalRamMb,
            cpuCores = cpuCores,
            isLowRamDevice = isLowRam,
            recommendedPreset = recommended,
            gpuRenderer = gpuRenderer,
            summary = summary
        )
    }
}
