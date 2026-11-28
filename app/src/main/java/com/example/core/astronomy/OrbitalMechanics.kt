package com.example.core.astronomy

import com.example.core.math.CosmicCoord
import com.example.core.math.Vec3d
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Keplerian orbital solver computing heliocentric/planetocentric 3D coordinates at any J2000 day offset.
 * Note: Analytical two-body Keplerian elements are accurate within modern centuries; secular perturbations
 * are omitted for distant epochs.
 */
object OrbitalMechanics {
    private const val UNIX_EPOCH_J2000_DAYS = 10957.5 // Days from 1970-01-01T00:00:00Z to 2000-01-01T12:00:00Z

    fun currentJ2000Days(): Double {
        val unixDays = System.currentTimeMillis() / 86_400_000.0
        return unixDays - UNIX_EPOCH_J2000_DAYS
    }

    fun formatJ2000Date(j2000Days: Double): String {
        val unixMs = ((j2000Days + UNIX_EPOCH_J2000_DAYS) * 86_400_000.0).toLong()
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(unixMs))
    }

    /**
     * Computes local orbital offset in kilometers around parent body using Newton-Raphson Kepler solver.
     */
    fun computeLocalOrbitOffsetKm(obj: AstronomicalObject, j2000Days: Double): Vec3d {
        val a = obj.semiMajorAxisKm ?: return Vec3d.ZERO
        val period = obj.orbitalPeriodDays ?: return Vec3d.ZERO
        if (period == 0.0) return Vec3d.ZERO

        val e = (obj.eccentricity ?: 0.0).coerceIn(0.0, 0.99)
        val n = 2.0 * PI / period
        val m0 = Math.toRadians(obj.meanAnomalyJ2000Deg)
        val meanAnomaly = (m0 + n * j2000Days) % (2.0 * PI)

        // Solve M = E - e * sin(E) via Newton-Raphson
        var eccentricAnomaly = if (e < 0.8) meanAnomaly else PI
        for (i in 0 until 6) {
            val f = eccentricAnomaly - e * sin(eccentricAnomaly) - meanAnomaly
            val fp = 1.0 - e * cos(eccentricAnomaly)
            if (abs(fp) < 1e-12) break
            eccentricAnomaly -= f / fp
        }

        val cosE = cos(eccentricAnomaly)
        val sinE = sin(eccentricAnomaly)
        val xv = a * (cosE - e)
        val yv = a * sqrt(1.0 - e * e) * sinE

        val v = atan2(yv, xv)
        val r = sqrt(xv * xv + yv * yv)

        val omega = Math.toRadians(obj.argumentPeriapsisDeg)
        val bigOmega = Math.toRadians(obj.longitudeAscendingNodeDeg)
        val inc = Math.toRadians(obj.inclinationDeg ?: 0.0)

        val u = v + omega
        val cosO = cos(bigOmega)
        val sinO = sin(bigOmega)
        val cosU = cos(u)
        val sinU = sin(u)
        val cosI = cos(inc)
        val sinI = sin(inc)

        // Transform from ecliptic (X, Y, Z) to OpenGL Y-up space (X, Z_ecl -> Y, -Y_ecl -> Z)
        val xEcl = r * (cosO * cosU - sinO * sinU * cosI)
        val yEcl = r * (sinO * cosU + cosO * sinU * cosI)
        val zEcl = r * (sinU * sinI)

        return Vec3d(xEcl, zEcl, -yEcl)
    }

    /**
     * Resolves full world [CosmicCoord] recursively through parent hierarchy (Moon -> Planet -> Star).
     */
    fun resolveWorldCoord(
        obj: AstronomicalObject,
        lookup: Map<String, AstronomicalObject>,
        j2000Days: Double,
        depth: Int = 0
    ): CosmicCoord {
        if (depth > 5) return obj.baseCoord
        val parentId = obj.parentId
        if (parentId == null || !obj.hasKeplerOrbit) {
            return obj.baseCoord
        }
        val parent = lookup[parentId] ?: return obj.baseCoord
        val parentCoord = resolveWorldCoord(parent, lookup, j2000Days, depth + 1)
        val localOffsetKm = computeLocalOrbitOffsetKm(obj, j2000Days)
        return parentCoord.offsetByKm(localOffsetKm)
    }

    /**
     * Samples [segments] points along the closed Keplerian orbital ellipse around the parent body.
     */
    fun sampleOrbitPathKm(obj: AstronomicalObject, segments: Int = 96): List<Vec3d> {
        val period = obj.orbitalPeriodDays ?: return emptyList()
        if (!obj.hasKeplerOrbit) return emptyList()
        val pts = ArrayList<Vec3d>(segments + 1)
        for (i in 0..segments) {
            val day = (i.toDouble() / segments.toDouble()) * period
            pts.add(computeLocalOrbitOffsetKm(obj, day))
        }
        return pts
    }
}
