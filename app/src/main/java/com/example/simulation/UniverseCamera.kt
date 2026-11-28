package com.example.simulation

import com.example.core.astronomy.AstronomicalObject
import com.example.core.astronomy.ObjectType
import com.example.core.math.CosmicConstants
import com.example.core.math.CosmicCoord
import com.example.core.math.Quatd
import com.example.core.math.Vec3d
import kotlin.math.exp
import kotlin.math.max

enum class CameraMode(val label: String) {
    ORBIT("Orbit"),
    FREE_FLIGHT("Free Flight"),
    FAST_TRAVEL("Fast Travel")
}

enum class SpeedUnitPreset(val label: String, val kmPerSec: Double) {
    SURFACE_GLIDE("20 km/s", 20.0),
    ORBITAL("250 km/s", 250.0),
    PLANETARY("10 Mm/s", 10_000.0),
    LIGHT_SPEED("1 c", 299_792.458),
    AU_PER_SEC("1 AU/s", CosmicConstants.KM_PER_AU),
    LY_PER_SEC("1 ly/s", CosmicConstants.KM_PER_LY),
    INTERGALACTIC("100 kly/s", CosmicConstants.KM_PER_LY * 100_000.0),
    COSMIC("10 Mly/s", CosmicConstants.KM_PER_LY * 10_000_000.0)
}

/**
 * 6-DOF + Orbit astronomical camera operating strictly in double-precision hierarchical CosmicCoord.
 * Includes planetary surface collision skimming, smooth exponential damping, and horizon landing alignment.
 */
class UniverseCamera {
    @Volatile var mode: CameraMode = CameraMode.ORBIT
    @Volatile var coord: CosmicCoord = CosmicCoord.ORIGIN
    @Volatile var orientation: Quatd = Quatd.IDENTITY

    @Volatile var focusObjectId: String = "sol_earth"
    @Volatile var orbitDistanceKm: Double = 6_371.0 * 2.85

    private val inputLock = Any()
    private var targetOrbitDistanceKm: Double = orbitDistanceKm
    private var angularVelYaw: Double = 0.0
    private var angularVelPitch: Double = 0.0
    private var angularVelRoll: Double = 0.0

    @Volatile var maxCruiseSpeedKmPerSec: Double = 2500.0
    @Volatile var autoScaleSpeed: Boolean = true
    @Volatile var throttleForward: Double = 0.0
    @Volatile var throttleStrafe: Double = 0.0
    @Volatile var throttleVertical: Double = 0.0
    @Volatile var currentVelocityKmPerSec: Vec3d = Vec3d.ZERO

    private var lastFocusWorldCoord: CosmicCoord? = null

    fun initializeAtEarth(earthWorldCoord: CosmicCoord, sunWorldCoord: CosmicCoord) {
        focusObjectId = "sol_earth"
        mode = CameraMode.ORBIT
        orbitDistanceKm = 6_371.0 * 2.75
        targetOrbitDistanceKm = orbitDistanceKm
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
        val minOrbit = minSurfaceRadiusKm(obj)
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

    /**
     * Descends smoothly onto the sunlit hemisphere of [obj] at low atmospheric / surface hover altitude
     * looking across the horizon, ready for surface flight exploration.
     */
    fun landOnObject(
        obj: AstronomicalObject,
        objWorldCoord: CosmicCoord,
        sunWorldCoord: CosmicCoord
    ) {
        focusObjectId = obj.id
        mode = CameraMode.FREE_FLIGHT
        stopMovement()
        angularVelYaw = 0.0
        angularVelPitch = 0.0
        angularVelRoll = 0.0

        val currentDir = coord.deltaKmFrom(objWorldCoord)
        val sunDir = sunWorldCoord.deltaKmFrom(objWorldCoord).let {
            if (it.lengthSquared() > 1e-6) it.normalized() else Vec3d(0.6, 0.4, 0.6).normalized()
        }
        // Choose sunlit landing spot near current side if illuminated, else sunlit terminator region
        val upNormal = if (currentDir.lengthSquared() > 1e-6 && currentDir.normalized().dot(sunDir) > 0.15) {
            currentDir.normalized()
        } else {
            (sunDir * 0.8 + Vec3d(0.2, 0.45, 0.2)).normalized()
        }

        val hoverAltitudeKm = when (obj.visualStyle) {
            com.example.core.astronomy.VisualStyle.JUPITER_BANDED,
            com.example.core.astronomy.VisualStyle.SATURN_BANDED,
            com.example.core.astronomy.VisualStyle.URANUS_ICE,
            com.example.core.astronomy.VisualStyle.NEPTUNE_STORM -> max(obj.radiusKm * 0.008, 120.0)
            else -> max(obj.radiusKm * 0.0022, 2.5)
        }
        val landingRadiusKm = obj.radiusKm + hoverAltitudeKm
        coord = objWorldCoord.offsetByKm(upNormal * landingRadiusKm)

        // Look slightly downward toward the horizon along surface tangent
        val tangent = Vec3d.UNIT_Y.cross(upNormal).let {
            if (it.lengthSquared() > 1e-6) it.normalized() else Vec3d.UNIT_X.cross(upNormal).normalized()
        }
        val horizonLook = (tangent * 0.96 - upNormal * 0.22).normalized()
        orientation = Quatd.lookAt(horizonLook, upNormal)
        lastFocusWorldCoord = objWorldCoord
    }

    fun switchMode(newMode: CameraMode, focusWorldCoord: CosmicCoord?, focusObj: AstronomicalObject? = null) {
        if (mode == newMode) return
        mode = newMode
        if (newMode == CameraMode.ORBIT && focusWorldCoord != null) {
            val minAllowed = focusObj?.let { minSurfaceRadiusKm(it) } ?: 1.0
            val dKm = coord.deltaKmFrom(focusWorldCoord).length().coerceAtLeast(minAllowed)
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
        synchronized(inputLock) {
            angularVelYaw += deltaYawRad * 14.0
            angularVelPitch += deltaPitchRad * 14.0
            angularVelRoll += deltaRollRad * 12.0
        }
    }

    fun applyZoom(zoomFactor: Double, minRadiusKm: Double) {
        if (mode == CameraMode.ORBIT) {
            val minAllowed = minRadiusKm + max(minRadiusKm * 0.0012, 0.5)
            synchronized(inputLock) {
                targetOrbitDistanceKm = (targetOrbitDistanceKm * zoomFactor).coerceIn(
                    minAllowed,
                    CosmicConstants.KM_PER_LY * 50_000_000_000.0
                )
            }
        } else if (mode == CameraMode.FREE_FLIGHT) {
            val stepKm = maxCruiseSpeedKmPerSec * 0.25 * (1.0 - zoomFactor)
            coord = coord.offsetByKm(orientation.forward() * stepKm)
        }
    }

    fun multiplySpeed(factor: Double) {
        autoScaleSpeed = false
        maxCruiseSpeedKmPerSec = (maxCruiseSpeedKmPerSec * factor).coerceIn(0.05, CosmicConstants.KM_PER_LY * 5.0e8)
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

    private fun minSurfaceRadiusKm(obj: AstronomicalObject): Double {
        return obj.radiusKm + max(obj.radiusKm * 0.0012, 0.8)
    }

    fun update(
        dtSeconds: Double,
        focusObj: AstronomicalObject?,
        focusWorldCoord: CosmicCoord?,
        nearestObj: AstronomicalObject?,
        nearestWorldCoord: CosmicCoord?,
        nearestSurfaceDistKm: Double
    ) {
        val dt = dtSeconds.coerceIn(0.001, 0.05)

        val rotDamping = exp(-10.0 * dt)
        val yawStep: Double
        val pitchStep: Double
        val rollStep: Double
        synchronized(inputLock) {
            yawStep = angularVelYaw * dt
            pitchStep = angularVelPitch * dt
            rollStep = angularVelRoll * dt
            angularVelYaw *= rotDamping
            angularVelPitch *= rotDamping
            angularVelRoll *= rotDamping
        }

        if (mode == CameraMode.ORBIT && focusWorldCoord != null) {
            val prevFocus = lastFocusWorldCoord
            if (prevFocus != null) {
                val focusDeltaKm = focusWorldCoord.deltaKmFrom(prevFocus)
                if (focusDeltaKm.lengthSquared() < 1e24) {
                    coord = coord.offsetByKm(focusDeltaKm)
                }
            }
            lastFocusWorldCoord = focusWorldCoord

            val localUp = orientation.up()
            val localRight = orientation.right()
            val localFwd = orientation.forward()
            val qYaw = Quatd.fromAxisAngle(localUp, -yawStep)
            val qPitch = Quatd.fromAxisAngle(localRight, -pitchStep)
            val qRoll = Quatd.fromAxisAngle(localFwd, rollStep)
            val rotDelta = (qRoll * qYaw * qPitch).normalized()
            orientation = (rotDelta * orientation).normalized()

            val minAllowed = focusObj?.let { minSurfaceRadiusKm(it) } ?: 1.0
            val targetDist = synchronized(inputLock) {
                targetOrbitDistanceKm = targetOrbitDistanceKm.coerceAtLeast(minAllowed)
                targetOrbitDistanceKm
            }
            val zoomLerp = 1.0 - exp(-12.0 * dt)
            orbitDistanceKm += (targetDist - orbitDistanceKm) * zoomLerp

            val camDirFromFocus = -orientation.forward()
            coord = focusWorldCoord.offsetByKm(camDirFromFocus * orbitDistanceKm)
            currentVelocityKmPerSec = Vec3d.ZERO
        } else if (mode == CameraMode.FREE_FLIGHT) {
            val qYaw = Quatd.fromAxisAngle(orientation.up(), -yawStep)
            val qPitch = Quatd.fromAxisAngle(orientation.right(), -pitchStep)
            val qRoll = Quatd.fromAxisAngle(orientation.forward(), rollStep)
            orientation = (qRoll * qYaw * qPitch * orientation).normalized()

            if (autoScaleSpeed) {
                val safeAlt = nearestSurfaceDistKm.coerceAtLeast(1.0)
                val bodyRef = (nearestObj?.radiusKm ?: 100.0) * 0.002
                maxCruiseSpeedKmPerSec = max(safeAlt * 0.85, bodyRef).coerceIn(2.0, CosmicConstants.KM_PER_LY * 2.0e8)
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

            // Enforce solid-body surface clearance so Free Flight skims terrain instead of clipping inside!
            if (nearestObj != null && nearestWorldCoord != null &&
                nearestObj.type != com.example.core.astronomy.ObjectType.GALAXY &&
                nearestObj.type != com.example.core.astronomy.ObjectType.NEBULA &&
                nearestObj.type != com.example.core.astronomy.ObjectType.STAR_CLUSTER &&
                nearestObj.type != com.example.core.astronomy.ObjectType.COSMIC_STRUCTURE &&
                nearestObj.type != com.example.core.astronomy.ObjectType.GALAXY_CLUSTER
            ) {
                val minRadius = minSurfaceRadiusKm(nearestObj)
                val deltaFromBody = coord.deltaKmFrom(nearestWorldCoord)
                val distFromCenter = deltaFromBody.length()
                if (distFromCenter < minRadius) {
                    val radialOut = if (distFromCenter > 1e-6) deltaFromBody / distFromCenter else Vec3d.UNIT_Y
                    coord = nearestWorldCoord.offsetByKm(radialOut * minRadius)
                    val inwardSpeed = currentVelocityKmPerSec.dot(radialOut)
                    if (inwardSpeed < 0.0) {
                        currentVelocityKmPerSec -= radialOut * inwardSpeed
                    }
                }
            }
            lastFocusWorldCoord = focusWorldCoord
        }
    }
}
