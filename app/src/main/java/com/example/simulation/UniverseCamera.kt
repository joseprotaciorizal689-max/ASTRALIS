package com.example.simulation

import com.example.core.astronomy.AstronomicalObject
import com.example.core.math.CosmicConstants
import com.example.core.math.CosmicCoord
import com.example.core.math.Quatd
import com.example.core.math.Vec3d
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow

enum class CameraMode(val label: String) {
    ORBIT("Orbit"),
    FREE_FLIGHT("Free Flight"),
    FAST_TRAVEL("Fast Travel")
}

enum class SpeedUnitPreset(val label: String, val kmPerSec: Double) {
    WALK_DRONE("1 km/s", 1.0),
    ORBITAL("100 km/s", 100.0),
    PLANETARY("10 Mm/s", 10_000.0),
    LIGHT_SPEED("1 c", 299_792.458),
    AU_PER_SEC("1 AU/s", CosmicConstants.KM_PER_AU),
    LY_PER_SEC("1 ly/s", CosmicConstants.KM_PER_LY),
    INTERGALACTIC("100 kly/s", CosmicConstants.KM_PER_LY * 100_000.0),
    COSMIC("10 Mly/s", CosmicConstants.KM_PER_LY * 10_000_000.0)
}

/**
 * 6-DOF + Orbit astronomical camera operating strictly in double-precision hierarchical CosmicCoord.
 * Provides exponential damping, inertia, adaptive velocity scaling, and seamless mode transitions.
 */
class UniverseCamera {
    var mode: CameraMode = CameraMode.ORBIT
    var coord: CosmicCoord = CosmicCoord.ORIGIN
    var orientation: Quatd = Quatd.IDENTITY

    var focusObjectId: String = "sol_earth"
    var orbitDistanceKm: Double = 6_371.0 * 2.85

    // Target values for smooth interpolation / damping
    private var targetOrbitDistanceKm: Double = orbitDistanceKm
    private var angularVelYaw: Double = 0.0
    private var angularVelPitch: Double = 0.0
    private var angularVelRoll: Double = 0.0

    // Free flight velocity and throttle
    var maxCruiseSpeedKmPerSec: Double = 2500.0
    var autoScaleSpeed: Boolean = true
    var throttleForward: Double = 0.0 // -1..1
    var throttleStrafe: Double = 0.0  // -1..1
    var throttleVertical: Double = 0.0 // -1..1
    var currentVelocityKmPerSec: Vec3d = Vec3d.ZERO

    // Track previous focus world position so orbiting follows moving planets smoothly
    private var lastFocusWorldCoord: CosmicCoord? = null

    fun initializeAtEarth(earthWorldCoord: CosmicCoord, sunWorldCoord: CosmicCoord) {
        focusObjectId = "sol_earth"
        mode = CameraMode.ORBIT
        orbitDistanceKm = 6_371.0 * 2.75
        targetOrbitDistanceKm = orbitDistanceKm
        // Position camera at ~35 deg phase angle from Sun to show sunlit oceans + night city lights terminator
        val toSun = (sunWorldCoord.deltaKmFrom(earthWorldCoord)).normalized()
        val side = Vec3d.UNIT_Y.cross(toSun).normalized()
        val camOffsetDir = (toSun * 0.58 + side * 0.78 + Vec3d(0.0, 0.24, 0.0)).normalized()
        coord = earthWorldCoord.offsetByKm(camOffsetDir * orbitDistanceKm)
        orientation = Quatd.lookAt(-camOffsetDir, Vec3d.UNIT_Y)
        lastFocusWorldCoord = earthWorldCoord
    }

    fun focusOnObject(obj: AstronomicalObject, objWorldCoord: CosmicCoord, enterOrbit: Boolean = true) {
        focusObjectId = obj.id
        if (enterOrbit) {
            mode = CameraMode.ORBIT
        }
        val minOrbit = max(obj.radiusKm * 1.005, 0.05)
        val idealOrbit = (obj.radiusKm * 3.1).coerceAtLeast(minOrbit)
        orbitDistanceKm = idealOrbit
        targetOrbitDistanceKm = idealOrbit

        val currentDirFromObj = coord.deltaKmFrom(objWorldCoord)
        val dir = if (currentDirFromObj.lengthSquared() > 1e-6) {
            currentDirFromObj.normalized()
        } else {
            Vec3d(0.45, 0.25, 0.85).normalized()
        }
        coord = objWorldCoord.offsetByKm(dir * orbitDistanceKm)
        orientation = Quatd.lookAt(-dir, orientation.up())
        lastFocusWorldCoord = objWorldCoord
        currentVelocityKmPerSec = Vec3d.ZERO
    }

    fun switchMode(newMode: CameraMode, focusWorldCoord: CosmicCoord?) {
        if (mode == newMode) return
        mode = newMode
        if (newMode == CameraMode.ORBIT && focusWorldCoord != null) {
            val dKm = coord.deltaKmFrom(focusWorldCoord).length().coerceAtLeast(1.0)
            orbitDistanceKm = dKm
            targetOrbitDistanceKm = dKm
            lastFocusWorldCoord = focusWorldCoord
            val lookDir = focusWorldCoord.deltaKmFrom(coord).normalized()
            if (lookDir.lengthSquared() > 1e-6) {
                orientation = Quatd.lookAt(lookDir, orientation.up())
            }
        }
    }

    fun addLookRotation(deltaYawRad: Double, deltaPitchRad: Double, deltaRollRad: Double = 0.0) {
        angularVelYaw += deltaYawRad * 14.0
        angularVelPitch += deltaPitchRad * 14.0
        angularVelRoll += deltaRollRad * 12.0
    }

    fun applyZoom(zoomFactor: Double, minRadiusKm: Double) {
        if (mode == CameraMode.ORBIT) {
            val minAllowed = max(minRadiusKm * 1.0015, 0.02) // Allows descending deeply into atmosphere!
            targetOrbitDistanceKm = (targetOrbitDistanceKm * zoomFactor).coerceIn(minAllowed, CosmicConstants.KM_PER_LY * 50_000_000_000.0)
        } else if (mode == CameraMode.FREE_FLIGHT) {
            // In free flight, pinch-zoom nudges forward/backward along view axis scaled to speed
            val stepKm = maxCruiseSpeedKmPerSec * 0.25 * (1.0 - zoomFactor)
            coord = coord.offsetByKm(orientation.forward() * stepKm)
        }
    }

    fun multiplySpeed(factor: Double) {
        autoScaleSpeed = false
        maxCruiseSpeedKmPerSec = (maxCruiseSpeedKmPerSec * factor).coerceIn(0.01, CosmicConstants.KM_PER_LY * 5.0e8)
    }

    fun setSpeedPreset(preset: SpeedUnitPreset) {
        autoScaleSpeed = false
        maxCruiseSpeedKmPerSec = preset.kmPerSec
    }

    fun stopMovement() {
        throttleForward = 0.0
        throttleStrafe = 0.0
        throttleVertical = 0.0
        currentVelocityKmPerSec = Vec3d.ZERO
    }

    fun update(
        dtSeconds: Double,
        focusObj: AstronomicalObject?,
        focusWorldCoord: CosmicCoord?,
        nearestDistanceKm: Double
    ) {
        val dt = dtSeconds.coerceIn(0.001, 0.05)

        // Apply angular inertia and damping
        val rotDamping = exp(-10.0 * dt)
        val yawStep = angularVelYaw * dt
        val pitchStep = angularVelPitch * dt
        val rollStep = angularVelRoll * dt
        angularVelYaw *= rotDamping
        angularVelPitch *= rotDamping
        angularVelRoll *= rotDamping

        if (mode == CameraMode.ORBIT && focusWorldCoord != null) {
            // Follow moving planet/moon smoothly
            val prevFocus = lastFocusWorldCoord
            if (prevFocus != null) {
                val focusDeltaKm = focusWorldCoord.deltaKmFrom(prevFocus)
                if (focusDeltaKm.lengthSquared() < 1e24) {
                    coord = coord.offsetByKm(focusDeltaKm)
                }
            }
            lastFocusWorldCoord = focusWorldCoord

            // Orbit around focus point using camera's local up and right axes
            val localUp = orientation.up()
            val localRight = orientation.right()
            val localFwd = orientation.forward()
            val qYaw = Quatd.fromAxisAngle(localUp, -yawStep)
            val qPitch = Quatd.fromAxisAngle(localRight, -pitchStep)
            val qRoll = Quatd.fromAxisAngle(localFwd, rollStep)
            val rotDelta = (qRoll * qYaw * qPitch).normalized()

            orientation = (rotDelta * orientation).normalized()

            // Smooth exponential zoom interpolation
            val minAllowed = max((focusObj?.radiusKm ?: 100.0) * 1.0015, 0.02)
            targetOrbitDistanceKm = targetOrbitDistanceKm.coerceAtLeast(minAllowed)
            val zoomLerp = 1.0 - exp(-12.0 * dt)
            orbitDistanceKm += (targetOrbitDistanceKm - orbitDistanceKm) * zoomLerp

            // Recompute camera coordinate strictly relative to focus center
            val camDirFromFocus = -orientation.forward()
            coord = focusWorldCoord.offsetByKm(camDirFromFocus * orbitDistanceKm)
            currentVelocityKmPerSec = Vec3d.ZERO
        } else if (mode == CameraMode.FREE_FLIGHT) {
            // 6-DOF local rotation
            val qYaw = Quatd.fromAxisAngle(orientation.up(), -yawStep)
            val qPitch = Quatd.fromAxisAngle(orientation.right(), -pitchStep)
            val qRoll = Quatd.fromAxisAngle(orientation.forward(), rollStep)
            orientation = (qRoll * qYaw * qPitch).normalized()

            if (autoScaleSpeed) {
                // SpaceEngine signature: speed automatically scales with altitude/distance to nearest body!
                val safeDist = nearestDistanceKm.coerceAtLeast(1.0)
                maxCruiseSpeedKmPerSec = (safeDist * 0.45).coerceIn(0.5, CosmicConstants.KM_PER_LY * 2.0e8)
            }

            val desiredDir = orientation.forward() * throttleForward +
                orientation.right() * throttleStrafe +
                orientation.up() * throttleVertical
            val desiredVel = desiredDir * maxCruiseSpeedKmPerSec

            val accelFactor = 1.0 - exp(-6.5 * dt)
            currentVelocityKmPerSec = currentVelocityKmPerSec.lerp(desiredVel, accelFactor)

            if (currentVelocityKmPerSec.lengthSquared() > 1e-12) {
                coord = coord.offsetByKm(currentVelocityKmPerSec * dt)
            }
            lastFocusWorldCoord = focusWorldCoord
        }
    }
}
