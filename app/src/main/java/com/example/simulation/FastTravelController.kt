package com.example.simulation

import com.example.core.astronomy.AstronomicalObject
import com.example.core.math.CosmicConstants
import com.example.core.math.CosmicCoord
import com.example.core.math.CosmicFormatter
import com.example.core.math.Quatd
import com.example.core.math.Vec3d
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

data class FastTravelState(
    val isActive: Boolean = false,
    val isPaused: Boolean = false,
    val destinationName: String = "",
    val destinationType: String = "",
    val remainingDistanceText: String = "",
    val currentSpeedText: String = "",
    val scaleLabel: String = "",
    val progress: Float = 0f,
    val speedMultiplier: Float = 1f
)

/**
 * Distance-adaptive cinematic fast travel across planetary, interstellar, and cosmological distances.
 * Uses logarithmic distance interpolation for vast cosmic voyages so acceleration & deceleration feel natural.
 */
class FastTravelController {
    var targetObject: AstronomicalObject? = null
        private set

    var isActive: Boolean = false
        private set

    var isPaused: Boolean = false
    var speedMultiplier: Float = 1f

    private var startCoord: CosmicCoord = CosmicCoord.ORIGIN
    private var startOrientation: Quatd = Quatd.IDENTITY
    private var totalDurationSec: Double = 2.5
    private var elapsedSec: Double = 0.0
    private var totalDistanceKm: Double = 1.0
    private var arrivalDistanceKm: Double = 1000.0
    private var lastFrameCoord: CosmicCoord = CosmicCoord.ORIGIN
    private var currentSpeedKmPerSec: Double = 0.0
    @Volatile
    var currentVelocityVecKmPerSec: Vec3d = Vec3d.ZERO
        private set

    fun beginTravel(
        camera: UniverseCamera,
        destination: AstronomicalObject,
        destinationWorldCoord: CosmicCoord
    ) {
        targetObject = destination
        isActive = true
        isPaused = false
        camera.mode = CameraMode.FAST_TRAVEL
        camera.stopMovement()

        startCoord = camera.coord
        startOrientation = camera.orientation
        lastFrameCoord = camera.coord

        val distKm = startCoord.distanceKmTo(destinationWorldCoord).coerceAtLeast(1.0)
        totalDistanceKm = distKm
        arrivalDistanceKm = max(destination.radiusKm * 3.1, 1.0)

        // Duration adapts logarithmically from 1.6s (lunar hop) up to 4.2s (intergalactic)
        val logDist = ln(max(distKm / 1000.0, 2.0))
        totalDurationSec = (1.3 + logDist * 0.065).coerceIn(1.6, 4.4)
        elapsedSec = 0.0
        currentSpeedKmPerSec = 0.0
        currentVelocityVecKmPerSec = Vec3d.ZERO
    }

    fun cancel(camera: UniverseCamera) {
        if (!isActive) return
        isActive = false
        camera.mode = CameraMode.FREE_FLIGHT
        targetObject = null
        currentSpeedKmPerSec = 0.0
        currentVelocityVecKmPerSec = Vec3d.ZERO
    }

    fun skipToDestination(camera: UniverseCamera, liveDestinationCoord: CosmicCoord) {
        val dest = targetObject ?: return
        isActive = false
        camera.focusOnObject(dest, liveDestinationCoord, enterOrbit = true)
        targetObject = null
        currentSpeedKmPerSec = 0.0
        currentVelocityVecKmPerSec = Vec3d.ZERO
    }

    fun update(
        dtSeconds: Double,
        camera: UniverseCamera,
        liveDestinationCoord: CosmicCoord
    ): FastTravelState {
        val dest = targetObject ?: return FastTravelState(isActive = false)
        if (!isActive) return FastTravelState(isActive = false)

        if (!isPaused) {
            elapsedSec += dtSeconds.coerceIn(0.001, 0.05) * speedMultiplier
        }

        val rawT = (elapsedSec / totalDurationSec).coerceIn(0.0, 1.0)

        // Smooth quintic easing for buttery acceleration and arrival
        val easeT = rawT * rawT * rawT * (rawT * (rawT * 6.0 - 15.0) + 10.0)

        val dirFromTarget = startCoord.deltaKmFrom(liveDestinationCoord)
        val dirNorm = if (dirFromTarget.lengthSquared() > 1e-9) {
            dirFromTarget.normalized()
        } else {
            Vec3d(0.4, 0.2, 0.85).normalized()
        }
        val finalLandingCoord = liveDestinationCoord.offsetByKm(dirNorm * arrivalDistanceKm)

        // Log-space radial interpolation when traversing astronomical orders of magnitude
        val startDist = totalDistanceKm.coerceAtLeast(arrivalDistanceKm)
        val ratio = startDist / arrivalDistanceKm.coerceAtLeast(1.0)
        val newCoord = if (ratio > 20.0) {
            // Distance at step t decays exponentially from startDist -> arrivalDistanceKm
            val currentRadius = startDist * (arrivalDistanceKm / startDist).pow(easeT)
            // Subtle curved approach arc in mid-flight
            val arcLateral = kotlin.math.sin(rawT * Math.PI) * currentRadius * 0.08
            val side = dirNorm.cross(Vec3d.UNIT_Y).let {
                if (it.lengthSquared() > 1e-6) it.normalized() else Vec3d.UNIT_X
            }
            liveDestinationCoord.offsetByKm(dirNorm * currentRadius + side * arcLateral)
        } else {
            startCoord.lerp(finalLandingCoord, easeT)
        }

        val stepDeltaKm = newCoord.deltaKmFrom(lastFrameCoord)
        val stepDistKm = stepDeltaKm.length()
        if (!isPaused && dtSeconds > 0.0005) {
            currentSpeedKmPerSec = stepDistKm / dtSeconds
            currentVelocityVecKmPerSec = stepDeltaKm / dtSeconds
        } else if (isPaused) {
            currentVelocityVecKmPerSec = Vec3d.ZERO
        }
        lastFrameCoord = newCoord
        camera.coord = newCoord

        // Smoothly rotate camera toward destination
        val lookDir = liveDestinationCoord.deltaKmFrom(newCoord).normalized()
        if (lookDir.lengthSquared() > 1e-9) {
            val targetRot = Quatd.lookAt(lookDir, Vec3d.UNIT_Y)
            val rotT = (rawT * 2.2).coerceIn(0.0, 1.0)
            camera.orientation = Quatd.slerp(startOrientation, targetRot, rotT)
        }

        val remainingKm = newCoord.distanceKmTo(liveDestinationCoord) - dest.radiusKm

        if (rawT >= 1.0) {
            isActive = false
            camera.focusOnObject(dest, liveDestinationCoord, enterOrbit = true)
            targetObject = null
            currentSpeedKmPerSec = 0.0
            currentVelocityVecKmPerSec = Vec3d.ZERO
            return FastTravelState(isActive = false)
        }

        return FastTravelState(
            isActive = true,
            isPaused = isPaused,
            destinationName = dest.name,
            destinationType = dest.subType,
            remainingDistanceText = CosmicFormatter.formatDistanceKm(remainingKm.coerceAtLeast(0.0)),
            currentSpeedText = CosmicFormatter.formatSpeedKmPerSec(currentSpeedKmPerSec),
            scaleLabel = CosmicFormatter.formatScaleLabel(remainingKm.coerceAtLeast(1.0)),
            progress = rawT.toFloat(),
            speedMultiplier = speedMultiplier
        )
    }
}
