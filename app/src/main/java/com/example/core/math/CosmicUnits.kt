package com.example.core.math

import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

object CosmicConstants {
    const val KM_PER_AU = 149_597_870.7
    const val KM_PER_LY = 9_460_730_472_580.8
    const val LY_PER_PC = 3.261563777167433
    const val KM_PER_PC = 3.0856775814913673e13
    const val PC_PER_MPC = 1_000_000.0
    const val PC_PER_GPC = 1_000_000_000.0
    const val LOCAL_REBASE_THRESHOLD_KM = 1.0e11 // ~0.00324 pc, keeps localKm nanometer-accurate near planets
    const val EARTH_RADIUS_KM = 6_371.0
    const val SUN_RADIUS_KM = 696_340.0
}

/**
 * Hierarchical two-tier astronomical coordinate system.
 * - [sectorPc]: Macro position in Parsecs relative to Solar System Barycenter (J2000 equatorial/ecliptic frame).
 * - [localKm]: Micro offset in Kilometers within the local sector, automatically rebased to preserve sub-meter precision
 *   around planets and moons even in distant galaxies.
 */
data class CosmicCoord(
    val sectorPc: Vec3d = Vec3d.ZERO,
    val localKm: Vec3d = Vec3d.ZERO
) {
    /**
     * Returns an equivalent coordinate with [localKm] bounded within [CosmicConstants.LOCAL_REBASE_THRESHOLD_KM].
     */
    fun rebased(): CosmicCoord {
        if (abs(localKm.x) < CosmicConstants.LOCAL_REBASE_THRESHOLD_KM &&
            abs(localKm.y) < CosmicConstants.LOCAL_REBASE_THRESHOLD_KM &&
            abs(localKm.z) < CosmicConstants.LOCAL_REBASE_THRESHOLD_KM
        ) {
            return this
        }
        val deltaPc = localKm / CosmicConstants.KM_PER_PC
        return CosmicCoord(
            sectorPc = sectorPc + deltaPc,
            localKm = Vec3d.ZERO
        )
    }

    /**
     * Shifts this coordinate by [deltaKm] and rebases if needed.
     */
    fun offsetByKm(deltaKm: Vec3d): CosmicCoord {
        return copy(localKm = localKm + deltaKm).rebased()
    }

    /**
     * Computes (this - origin) in kilometers using 64-bit Double precision.
     * For intergalactic distances (> 1e18 km), callers should prefer [deltaParsecsFrom].
     */
    fun deltaKmFrom(origin: CosmicCoord): Vec3d {
        val dPc = sectorPc - origin.sectorPc
        val dLocal = localKm - origin.localKm
        return Vec3d(
            dPc.x * CosmicConstants.KM_PER_PC + dLocal.x,
            dPc.y * CosmicConstants.KM_PER_PC + dLocal.y,
            dPc.z * CosmicConstants.KM_PER_PC + dLocal.z
        )
    }

    /**
     * Computes (this - origin) in parsecs using 64-bit Double precision.
     */
    fun deltaPcFrom(origin: CosmicCoord): Vec3d {
        val dPc = sectorPc - origin.sectorPc
        val dLocalPc = (localKm - origin.localKm) / CosmicConstants.KM_PER_PC
        return dPc + dLocalPc
    }

    fun distanceKmTo(other: CosmicCoord): Double = deltaKmFrom(other).length()

    fun distancePcTo(other: CosmicCoord): Double = deltaPcFrom(other).length()

    fun lerp(target: CosmicCoord, t: Double): CosmicCoord {
        val dPc = target.deltaPcFrom(this)
        val totalPc = dPc.length()
        return if (totalPc > 0.01) {
            CosmicCoord(
                sectorPc = sectorPc + dPc * t,
                localKm = localKm * (1.0 - t) + target.localKm * t
            ).rebased()
        } else {
            val dKm = target.deltaKmFrom(this)
            offsetByKm(dKm * t)
        }
    }

    companion object {
        val ORIGIN = CosmicCoord(Vec3d.ZERO, Vec3d.ZERO)

        fun fromAu(xAu: Double, yAu: Double, zAu: Double): CosmicCoord = CosmicCoord(
            sectorPc = Vec3d.ZERO,
            localKm = Vec3d(
                xAu * CosmicConstants.KM_PER_AU,
                yAu * CosmicConstants.KM_PER_AU,
                zAu * CosmicConstants.KM_PER_AU
            )
        ).rebased()

        /**
         * Converts J2000 Right Ascension (degrees), Declination (degrees), and distance in Light-Years
         * into our 3D right-handed space (Y = celestial north, X = vernal equinox, Z = -sin(RA)).
         */
        fun fromEquatorialLy(raDeg: Double, decDeg: Double, distanceLy: Double): CosmicCoord {
            val distPc = distanceLy / CosmicConstants.LY_PER_PC
            return fromEquatorialPc(raDeg, decDeg, distPc)
        }

        fun fromEquatorialPc(raDeg: Double, decDeg: Double, distancePc: Double): CosmicCoord {
            val ra = Math.toRadians(raDeg)
            val dec = Math.toRadians(decDeg)
            val cosDec = cos(dec)
            val x = distancePc * cosDec * cos(ra)
            val y = distancePc * sin(dec)
            val z = -distancePc * cosDec * sin(ra)
            return CosmicCoord(sectorPc = Vec3d(x, y, z), localKm = Vec3d.ZERO)
        }
    }
}

object CosmicFormatter {
    fun formatDistanceKm(km: Double): String {
        val absKm = abs(km)
        return when {
            absKm < 1.0 -> String.format(Locale.US, "%.1f m", absKm * 1000.0)
            absKm < 100_000.0 -> String.format(Locale.US, "%,.1f km", absKm)
            absKm < 10_000_000.0 -> String.format(Locale.US, "%.2fM km", absKm / 1e6)
            absKm < CosmicConstants.KM_PER_AU * 0.25 -> String.format(Locale.US, "%.3fM km", absKm / 1e6)
            absKm < CosmicConstants.KM_PER_LY * 0.1 -> {
                val au = absKm / CosmicConstants.KM_PER_AU
                String.format(Locale.US, "%.3f AU", au)
            }
            else -> {
                val ly = absKm / CosmicConstants.KM_PER_LY
                formatLightYears(ly)
            }
        }
    }

    fun formatLightYears(ly: Double): String {
        val absLy = abs(ly)
        return when {
            absLy < 1000.0 -> String.format(Locale.US, "%.2f ly", absLy)
            absLy < 1_000_000.0 -> String.format(Locale.US, "%.2f kly", absLy / 1e3)
            absLy < 1_000_000_000.0 -> String.format(Locale.US, "%.2f Mly", absLy / 1e6)
            else -> String.format(Locale.US, "%.2f Gly", absLy / 1e9)
        }
    }

    fun formatSpeedKmPerSec(kmPerSec: Double): String {
        val v = abs(kmPerSec)
        val sign = if (kmPerSec < -1e-9) "-" else ""
        return when {
            v < 1.0 -> String.format(Locale.US, "%s%.1f m/s", sign, v * 1000.0)
            v < 1000.0 -> String.format(Locale.US, "%s%.1f km/s", sign, v)
            v < CosmicConstants.KM_PER_AU * 0.05 -> String.format(Locale.US, "%s%.2f Mm/s", sign, v / 1000.0)
            v < CosmicConstants.KM_PER_LY * 0.05 -> String.format(Locale.US, "%s%.3f AU/s", sign, v / CosmicConstants.KM_PER_AU)
            else -> {
                val lyPerSec = v / CosmicConstants.KM_PER_LY
                when {
                    lyPerSec < 1000.0 -> String.format(Locale.US, "%s%.2f ly/s", sign, lyPerSec)
                    lyPerSec < 1_000_000.0 -> String.format(Locale.US, "%s%.2f kly/s", sign, lyPerSec / 1e3)
                    lyPerSec < 1_000_000_000.0 -> String.format(Locale.US, "%s%.2f Mly/s", sign, lyPerSec / 1e6)
                    else -> String.format(Locale.US, "%s%.2f Gly/s", sign, lyPerSec / 1e9)
                }
            }
        }
    }

    fun formatScaleLabel(distanceKm: Double): String {
        val ly = distanceKm / CosmicConstants.KM_PER_LY
        val au = distanceKm / CosmicConstants.KM_PER_AU
        return when {
            distanceKm < 50_000.0 -> "Planetary / Atmospheric"
            distanceKm < 5_000_000.0 -> "Orbital / Lunar System"
            au < 120.0 -> "Interplanetary (Solar System)"
            ly < 50.0 -> "Local Interstellar Neighborhood"
            ly < 150_000.0 -> "Galactic Scale (Milky Way)"
            ly < 15_000_000.0 -> "Local Group Intergalactic"
            ly < 500_000_000.0 -> "Supercluster Scale"
            else -> "Cosmic Web / Observable Universe"
        }
    }

    fun formatRaDec(coord: CosmicCoord): String {
        val dir = coord.sectorPc.let {
            if (it.lengthSquared() > 1e-12) it.normalized() else coord.localKm.normalized()
        }
        if (dir.lengthSquared() < 1e-12) return "RA 00h 00m  Dec +00° 00'"
        val decRad = kotlin.math.asin(dir.y.coerceIn(-1.0, 1.0))
        var raRad = atan2(-dir.z, dir.x)
        if (raRad < 0.0) raRad += 2.0 * Math.PI
        val raHoursTotal = Math.toDegrees(raRad) / 15.0
        val raH = floor(raHoursTotal).toInt()
        val raM = floor((raHoursTotal - raH) * 60.0).toInt()
        val decDegTotal = Math.toDegrees(decRad)
        val decSign = if (decDegTotal >= 0) "+" else "-"
        val decAbs = abs(decDegTotal)
        val decD = floor(decAbs).toInt()
        val decM = floor((decAbs - decD) * 60.0).toInt()
        return String.format(Locale.US, "RA %02dh %02dm · Dec %s%02d° %02d'", raH, raM, decSign, decD, decM)
    }

    fun formatMassKg(massKg: Double?): String {
        if (massKg == null) return "Unknown"
        val earthMass = 5.9722e24
        val solarMass = 1.98847e30
        return when {
            massKg >= solarMass * 0.05 -> String.format(Locale.US, "%.3g M☉ (%.2e kg)", massKg / solarMass, massKg)
            massKg >= earthMass * 0.01 -> String.format(Locale.US, "%.3g M⊕ (%.2e kg)", massKg / earthMass, massKg)
            else -> String.format(Locale.US, "%.3e kg", massKg)
        }
    }

    fun formatTemperature(kelvin: Double?): String {
        if (kelvin == null) return "Unknown"
        val celsius = kelvin - 273.15
        return String.format(Locale.US, "%,.0f K (%.0f °C)", kelvin, celsius)
    }

    fun formatPeriodDays(days: Double?): String {
        if (days == null) return "Unknown"
        return when {
            abs(days) < 2.0 -> String.format(Locale.US, "%.2f hours", days * 24.0)
            abs(days) < 730.0 -> String.format(Locale.US, "%.2f days", days)
            else -> String.format(Locale.US, "%.2f years", days / 365.25)
        }
    }

    /**
     * Planck blackbody approximation mapping stellar effective temperature (K) to RGB [0..1].
     */
    fun kelvinToRgb(tempK: Double): FloatArray {
        val t = (tempK.coerceIn(1000.0, 40000.0)) / 100.0
        val r: Double
        val g: Double
        val b: Double
        if (t <= 66.0) {
            r = 255.0
            g = (99.4708025861 * kotlin.math.ln(t) - 161.1195681661).coerceIn(0.0, 255.0)
            b = if (t <= 19.0) 0.0 else (138.5177312231 * kotlin.math.ln(t - 10.0) - 305.0447927307).coerceIn(0.0, 255.0)
        } else {
            r = (329.698727446 * Math.pow(t - 60.0, -0.1332047592)).coerceIn(0.0, 255.0)
            g = (288.1221695283 * Math.pow(t - 60.0, -0.0755148492)).coerceIn(0.0, 255.0)
            b = 255.0
        }
        return floatArrayOf((r / 255.0).toFloat(), (g / 255.0).toFloat(), (b / 255.0).toFloat())
    }
}
