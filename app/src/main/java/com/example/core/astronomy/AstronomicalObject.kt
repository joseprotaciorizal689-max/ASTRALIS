package com.example.core.astronomy

import com.example.core.math.CosmicCoord

enum class ObjectType(val displayName: String) {
    STAR("Star"),
    PLANET("Planet"),
    DWARF_PLANET("Dwarf Planet"),
    MOON("Moon"),
    ASTEROID("Asteroid"),
    COMET("Comet"),
    EXOPLANET("Exoplanet"),
    BLACK_HOLE("Black Hole"),
    NEUTRON_STAR("Neutron Star"),
    NEBULA("Nebula"),
    STAR_CLUSTER("Star Cluster"),
    GALAXY("Galaxy"),
    GALAXY_CLUSTER("Galaxy Cluster"),
    COSMIC_STRUCTURE("Cosmic Structure")
}

enum class DataQuality(val label: String) {
    CONFIRMED("Confirmed Observation"),
    ESTIMATED("Scientific Estimate"),
    PROCEDURAL("Procedural Extrapolation")
}

enum class VisualStyle {
    EARTH,
    MERCURY_ROCKY,
    VENUS_HAZE,
    MARS_RUST,
    JUPITER_BANDED,
    SATURN_BANDED,
    URANUS_ICE,
    NEPTUNE_STORM,
    MOON_CRATERED,
    ICE_DWARF,
    EXO_OCEAN,
    EXO_LAVA,
    EXO_DESERT,
    STAR_PLASMA,
    BLACK_HOLE,
    NEBULA_EMISSION,
    NEBULA_REFLECTION,
    NEBULA_PLANETARY,
    NEBULA_SUPERNOVA,
    NEBULA_DARK,
    GALAXY_SPIRAL,
    GALAXY_BARRED,
    GALAXY_ELLIPTICAL,
    GALAXY_IRREGULAR,
    STAR_CLUSTER,
    COSMIC_FILAMENT,
    COSMIC_VOID
}

/**
 * Core astronomical object model separated from GPU rendering objects and UI state.
 * Unmeasured physical values remain nullable and are displayed as "Unknown" rather than fabricated.
 */
data class AstronomicalObject(
    val id: String,
    val name: String,
    val alternateNames: String = "",
    val catalogId: String = "",
    val type: ObjectType,
    val subType: String,
    val parentId: String? = null,
    val baseCoord: CosmicCoord,
    val radiusKm: Double,
    val massKg: Double? = null,
    val gravityMs2: Double? = null,
    val meanTempK: Double? = null,
    val rotationPeriodHours: Double? = null,
    val axialTiltDeg: Double = 0.0,
    val orbitalPeriodDays: Double? = null,
    val semiMajorAxisKm: Double? = null,
    val eccentricity: Double? = null,
    val inclinationDeg: Double? = null,
    val longitudeAscendingNodeDeg: Double = 0.0,
    val argumentPeriapsisDeg: Double = 0.0,
    val meanAnomalyJ2000Deg: Double = 0.0,
    val atmosphereDesc: String = "None",
    val atmosphereColorHex: Long = 0xFF38BDF8,
    val atmosphereDensity: Float = 0f,
    val surfaceDesc: String = "Unknown",
    val hasRings: Boolean = false,
    val ringInnerRadiusFactor: Float = 1.3f,
    val ringOuterRadiusFactor: Float = 2.2f,
    val ringColorHex: Long = 0xFFD6C7A9,
    val spectralClass: String? = null,
    val luminositySolar: Double? = null,
    val absoluteMagnitude: Double? = null,
    val apparentMagnitude: Double? = null,
    val discoveryInfo: String = "Known since antiquity",
    val dataSource: String,
    val dataQuality: DataQuality,
    val isProcedural: Boolean = false,
    val proceduralSeed: Long = 0L,
    val visualStyle: VisualStyle,
    val primaryColorHex: Long = 0xFF60A5FA,
    val secondaryColorHex: Long = 0xFF1E3A8A,
    val raDeg: Double = 0.0,
    val decDeg: Double = 0.0,
    val distanceFromEarthLy: Double = 0.0,
    val description: String = ""
) {
    val hasKeplerOrbit: Boolean
        get() = parentId != null && semiMajorAxisKm != null && orbitalPeriodDays != null && orbitalPeriodDays > 0.0
}

data class ConstellationSegment(
    val constellationName: String,
    val iauCode: String,
    val startStarId: String,
    val endStarId: String
)
