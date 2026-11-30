package com.example.core.astronomy

import com.example.core.math.CosmicConstants
import com.example.core.math.CosmicCoord
import com.example.core.math.Vec3d
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Deterministic procedural universe generator for regions beyond detailed real catalogs.
 * All generated entities are explicitly marked [DataQuality.PROCEDURAL] and [isProcedural = true].
 */
object ProceduralUniverseGenerator {

    private fun splitMix64(seed: Long): Long {
        var z = seed + -7046029254386353131L
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = (z xor (z ushr 27)) * -7723592293110705685L
        return z xor (z ushr 31)
    }

    private fun hashCoords(ix: Long, iy: Long, iz: Long, salt: Long = 0L): Long {
        var h = ix * 73856093L xor iy * 19349663L xor iz * 83492791L xor salt
        return splitMix64(h)
    }

    private fun rand01(seed: Long): Double {
        val bits = (splitMix64(seed) ushr 11)
        return bits.toDouble() / (1L shl 53).toDouble()
    }

    private fun spectralProfile(u: Double): Triple<String, Double, Long> {
        return when {
            u < 0.03 -> Triple("B5V", 15200.0, 0xFFAACBFF)
            u < 0.10 -> Triple("A2V", 8900.0, 0xFFDCEBFF)
            u < 0.22 -> Triple("F5V", 6500.0, 0xFFFFF4DC)
            u < 0.42 -> Triple("G2V", 5750.0, 0xFFFFE599)
            u < 0.68 -> Triple("K3V", 4700.0, 0xFFFFBA6E)
            else -> Triple("M2V", 3500.0, 0xFFFF784E)
        }
    }

    /**
     * Generates deterministic procedural star systems inside the 20-parsec sector cells surrounding [centerPc].
     */
    fun generateStarsAround(centerPc: Vec3d, cellSizePc: Double = 18.0, radiusCells: Int = 1): List<AstronomicalObject> {
        val cx = floor(centerPc.x / cellSizePc).toLong()
        val cy = floor(centerPc.y / cellSizePc).toLong()
        val cz = floor(centerPc.z / cellSizePc).toLong()
        val results = ArrayList<AstronomicalObject>(48)

        for (dx in -radiusCells..radiusCells) {
            for (dy in -radiusCells..radiusCells) {
                for (dz in -radiusCells..radiusCells) {
                    val ix = cx + dx
                    val iy = cy + dy
                    val iz = cz + dz
                    // Avoid crowding inside the inner 2 pc solar neighborhood where real Hipparcos stars live
                    val cellCenter = Vec3d((ix + 0.5) * cellSizePc, (iy + 0.5) * cellSizePc, (iz + 0.5) * cellSizePc)
                    val distFromSol = cellCenter.length()
                    if (distFromSol > 15000.0 && abs(cellCenter.y) > 4500.0) continue // Galactic disk falloff

                    val baseSeed = hashCoords(ix, iy, iz, 4242L)
                    val count = 2 + (abs(baseSeed) % 3).toInt()
                    for (i in 0 until count) {
                        val s = splitMix64(baseSeed + i * 9973L)
                        val px = (ix + rand01(s + 1)) * cellSizePc
                        val py = (iy + rand01(s + 2)) * cellSizePc
                        val pz = (iz + rand01(s + 3)) * cellSizePc
                        val posPc = Vec3d(px, py, pz)
                        if (posPc.length() < 4.5) continue

                        val (spec, tempK, colorHex) = spectralProfile(rand01(s + 4))
                        val massSolar = (0.18 + rand01(s + 5) * 2.4)
                        val radiusSolar = massSolar.pow(0.8)
                        val idHex = (s and 0xFFFFFFL).toString(16).uppercase().padStart(6, '0')
                        val starName = "AST-$idHex"

                        results.add(
                            AstronomicalObject(
                                id = "proc_star_$idHex",
                                name = starName,
                                catalogId = "PROC-STAR-$idHex",
                                type = ObjectType.STAR,
                                subType = "$spec Procedural Star",
                                baseCoord = CosmicCoord(sectorPc = posPc, localKm = Vec3d.ZERO),
                                radiusKm = radiusSolar * CosmicConstants.SUN_RADIUS_KM,
                                massKg = massSolar * 1.98847e30,
                                meanTempK = tempK,
                                spectralClass = spec,
                                luminositySolar = massSolar.pow(3.5),
                                atmosphereDesc = "Procedural stellar photosphere ($spec)",
                                atmosphereColorHex = colorHex,
                                atmosphereDensity = 0.55f,
                                surfaceDesc = "Procedural convective plasma surface",
                                discoveryInfo = "Procedural Sector (${ix},${iy},${iz})",
                                dataSource = "Astralis Procedural Engine",
                                dataQuality = DataQuality.PROCEDURAL,
                                isProcedural = true,
                                proceduralSeed = s,
                                visualStyle = VisualStyle.STAR_PLASMA,
                                primaryColorHex = colorHex,
                                secondaryColorHex = colorHex,
                                distanceFromEarthLy = posPc.length() * CosmicConstants.LY_PER_PC,
                                description = "Deterministic procedural star generated for deep-space exploration outside the real catalog.",
                                uncertaintyNote = "Procedurally extrapolated star generated beyond cataloged stellar neighborhoods.",
                                visualizationType = VisualizationType.PROCEDURAL_SIMULATION
                            )
                        )
                    }
                }
            }
        }
        return results
    }

    /**
     * Deterministically generates a planetary system around any star (real or procedural without cataloged planets).
     */
    fun generatePlanetarySystem(star: AstronomicalObject): List<AstronomicalObject> {
        val seed = if (star.proceduralSeed != 0L) star.proceduralSeed else star.id.hashCode().toLong()
        val planetCount = 2 + (abs(splitMix64(seed + 101L)) % 5).toInt()
        val planets = ArrayList<AstronomicalObject>(planetCount)
        var semiMajorAu = 0.25 + rand01(seed + 102L) * 0.35

        val roman = listOf("b", "c", "d", "e", "f", "g", "h")
        val starMassSolar = (star.massKg ?: 1.98847e30) / 1.98847e30
        val lumSolar = star.luminositySolar ?: starMassSolar.pow(3.5)

        for (i in 0 until planetCount) {
            val ps = splitMix64(seed + (i + 1) * 7919L)
            val eqTemp = (278.0 * lumSolar.pow(0.25) / sqrt(semiMajorAu)).coerceIn(35.0, 2200.0)
            val isGasGiant = semiMajorAu > 2.2 * sqrt(lumSolar) && rand01(ps + 1) > 0.35
            val isOcean = !isGasGiant && eqTemp in 240.0..340.0 && rand01(ps + 2) > 0.45
            val isLava = !isGasGiant && eqTemp > 850.0

            val style = when {
                isGasGiant && rand01(ps + 3) > 0.5 -> VisualStyle.JUPITER_BANDED
                isGasGiant -> VisualStyle.NEPTUNE_STORM
                isOcean -> VisualStyle.EXO_OCEAN
                isLava -> VisualStyle.EXO_LAVA
                eqTemp < 160.0 -> VisualStyle.ICE_DWARF
                else -> VisualStyle.EXO_DESERT
            }

            val radiusKm = if (isGasGiant) {
                32_000.0 + rand01(ps + 4) * 45_000.0
            } else {
                3_200.0 + rand01(ps + 4) * 6_500.0
            }
            val periodDays = 365.25 * sqrt(semiMajorAu.pow(3.0) / starMassSolar.coerceAtLeast(0.1))
            val hasRings = isGasGiant && rand01(ps + 5) > 0.55

            planets.add(
                AstronomicalObject(
                    id = "${star.id}_proc_${roman.getOrElse(i) { "$i" }}",
                    name = "${star.name} ${roman.getOrElse(i) { "$i" }}",
                    catalogId = "${star.name} ${roman.getOrElse(i) { "$i" }}",
                    type = ObjectType.EXOPLANET,
                    subType = when (style) {
                        VisualStyle.JUPITER_BANDED, VisualStyle.NEPTUNE_STORM -> "Procedural Gas Giant"
                        VisualStyle.EXO_OCEAN -> "Procedural Oceanic World"
                        VisualStyle.EXO_LAVA -> "Procedural Molten World"
                        VisualStyle.ICE_DWARF -> "Procedural Cryogenic World"
                        else -> "Procedural Arid Terrestrial"
                    },
                    parentId = star.id,
                    baseCoord = star.baseCoord,
                    radiusKm = radiusKm,
                    massKg = if (isGasGiant) 5.0e26 * (0.3 + rand01(ps + 6)) else 5.97e24 * (radiusKm / 6371.0).pow(3.0),
                    gravityMs2 = if (isGasGiant) 14.5 else 9.8 * (radiusKm / 6371.0),
                    meanTempK = eqTemp,
                    rotationPeriodHours = 12.0 + rand01(ps + 7) * 48.0,
                    axialTiltDeg = rand01(ps + 8) * 35.0,
                    orbitalPeriodDays = periodDays,
                    semiMajorAxisKm = semiMajorAu * CosmicConstants.KM_PER_AU,
                    eccentricity = rand01(ps + 9) * 0.08,
                    inclinationDeg = rand01(ps + 10) * 5.0,
                    meanAnomalyJ2000Deg = rand01(ps + 11) * 360.0,
                    atmosphereDesc = if (isGasGiant) "Procedural H₂/He envelope" else "Procedural N₂/CO₂/H₂O atmosphere",
                    atmosphereColorHex = when (style) {
                        VisualStyle.EXO_OCEAN -> 0xFF38BDF8
                        VisualStyle.EXO_LAVA -> 0xFFF97316
                        VisualStyle.NEPTUNE_STORM -> 0xFF3B82F6
                        else -> 0xFFF59E0B
                    },
                    atmosphereDensity = if (isGasGiant) 0.9f else if (isOcean) 1.0f else 0.45f,
                    surfaceDesc = "Procedurally synthesized planetary terrain",
                    hasRings = hasRings,
                    ringInnerRadiusFactor = 1.32f,
                    ringOuterRadiusFactor = 2.15f,
                    dataSource = "Astralis Procedural Engine",
                    dataQuality = DataQuality.PROCEDURAL,
                    isProcedural = true,
                    proceduralSeed = ps,
                    visualStyle = style,
                    primaryColorHex = when (style) {
                        VisualStyle.EXO_OCEAN -> 0xFF1E5D8C
                        VisualStyle.EXO_LAVA -> 0xFFEA580C
                        VisualStyle.JUPITER_BANDED -> 0xFFD9A066
                        VisualStyle.NEPTUNE_STORM -> 0xFF2563EB
                        VisualStyle.ICE_DWARF -> 0xFFCBD5E1
                        else -> 0xFFB46945
                    },
                    secondaryColorHex = 0xFF334155,
                    distanceFromEarthLy = star.distanceFromEarthLy,
                    description = "Procedural world generated from deterministic stellar luminosity and orbital mechanics.",
                    uncertaintyNote = "Procedurally simulated planetary system (not an observed exoplanet detection).",
                    visualizationType = VisualizationType.PROCEDURAL_SIMULATION
                )
            )
            semiMajorAu *= (1.55 + rand01(ps + 12) * 0.55)
        }
        return planets
    }

    /**
     * Generates deterministic procedural galaxies & cosmic web nodes when exploring > 10 Mly.
     */
    fun generateDeepCosmicWeb(seed: Long = 2026L, count: Int = 64): List<AstronomicalObject> {
        val list = ArrayList<AstronomicalObject>(count)
        for (i in 0 until count) {
            val s = splitMix64(seed + i * 31337L)
            val ra = rand01(s + 1) * 360.0
            val dec = Math.toDegrees(kotlin.math.asin(2.0 * rand01(s + 2) - 1.0))
            // Distribute strictly beyond 1.5 Gly (1.5..8.0 Gly) so real nearby superclusters stay uncluttered
            val distMly = 1500.0 + rand01(s + 3) * 6500.0
            val distLy = distMly * 1_000_000.0
            val styles = listOf(
                VisualStyle.GALAXY_SPIRAL,
                VisualStyle.GALAXY_BARRED,
                VisualStyle.GALAXY_ELLIPTICAL,
                VisualStyle.GALAXY_IRREGULAR
            )
            val style = styles[(abs(s) % styles.size).toInt()]
            val hexId = (s and 0xFFFFFL).toString(16).uppercase().padStart(5, '0')

            list.add(
                AstronomicalObject(
                    id = "proc_gal_$hexId",
                    name = "AST-GAL-$hexId",
                    catalogId = "PROC-COSMIC-$hexId",
                    type = ObjectType.GALAXY,
                    subType = "Procedural ${style.name.removePrefix("GALAXY_")} Galaxy",
                    baseCoord = CosmicCoord.fromEquatorialLy(ra, dec, distLy),
                    radiusKm = (25_000.0 + rand01(s + 4) * 65_000.0) * CosmicConstants.KM_PER_LY,
                    surfaceDesc = "Extrapolated cosmic-web galaxy node",
                    dataSource = "Astralis Procedural Cosmic Web",
                    dataQuality = DataQuality.PROCEDURAL,
                    isProcedural = true,
                    proceduralSeed = s,
                    visualStyle = style,
                    primaryColorHex = if (style == VisualStyle.GALAXY_ELLIPTICAL) 0xFFFDE68A else 0xFF93C5FD,
                    secondaryColorHex = 0xFFF472B6,
                    raDeg = ra,
                    decDeg = dec,
                    distanceFromEarthLy = distLy,
                    description = "Procedural galaxy extending cosmic-web exploration beyond mapped deep-sky catalogs.",
                    uncertaintyNote = "Procedurally generated cosmic-web galaxy node; coordinates and morphology are synthetic.",
                    visualizationType = VisualizationType.PROCEDURAL_SIMULATION
                )
            )
        }
        return list
    }

    /**
     * Generates deterministic background starfield points (RA/Dec + Kelvin temp + magnitude) for GPU VBO.
     * Uses an astronomical power-law magnitude curve and realistic Galactic plane / bulge concentration.
     */
    fun generateProceduralSkyStars(count: Int = 6000, seed: Long = 9001L): List<ProceduralSkyStar> {
        val list = ArrayList<ProceduralSkyStar>(count)
        for (i in 0 until count) {
            val s = splitMix64(seed + i * 104729L)
            val u = rand01(s + 1)
            val v = rand01(s + 2)
            val bandRoll = rand01(s + 3)

            // 46% concentrated along Milky Way plane with Gaussian-like latitude falloff & Galactic Center bulge
            val inBand = bandRoll < 0.46
            val ra: Double
            val dec: Double
            if (inBand) {
                val bulgeBias = rand01(s + 7)
                // Galactic longitude biased subtly toward Galactic Center (~266 deg RA, -29 deg Dec)
                val galLon = if (bulgeBias < 0.30) {
                    (rand01(s + 8) - 0.5) * 1.15 + 4.65
                } else {
                    u * 2.0 * Math.PI
                }
                // Triangular/Gaussian-like concentration around galactic equator with subtle rift modulation
                val g1 = rand01(s + 9) - 0.5
                val g2 = rand01(s + 10) - 0.5
                val galLat = (g1 + g2) * 0.24
                val sinDec = cos(Math.toRadians(62.87)) * sin(galLat) + sin(Math.toRadians(62.87)) * cos(galLat) * sin(galLon)
                val x = cos(galLat) * cos(galLon)
                val y = -sin(galLat) * sin(Math.toRadians(62.87)) + cos(galLat) * sin(galLon) * cos(Math.toRadians(62.87))
                val raRad = kotlin.math.atan2(y, x).let { if (it < 0.0) it + 2.0 * Math.PI else it }
                ra = Math.toDegrees(raRad)
                dec = Math.toDegrees(kotlin.math.asin(sinDec.coerceIn(-1.0, 1.0)))
            } else {
                ra = u * 360.0
                dec = Math.toDegrees(kotlin.math.asin((2.0 * v - 1.0).coerceIn(-1.0, 1.0)))
            }

            val distPc = 12.0 + rand01(s + 4).pow(1.4) * 5500.0
            val specRoll = rand01(s + 5)
            // Realistic stellar color temperatures (subtle blue-white, pure white, warm yellow, pale orange, faint red)
            val tempK = when {
                specRoll < 0.05 -> 16500.0 + rand01(s + 11) * 5000.0 // B-type blue-white
                specRoll < 0.16 -> 9200.0 + rand01(s + 11) * 1800.0  // A-type white-blue
                specRoll < 0.34 -> 6600.0 + rand01(s + 11) * 900.0   // F-type warm white
                specRoll < 0.58 -> 5500.0 + rand01(s + 11) * 700.0   // G-type solar yellow-white
                specRoll < 0.84 -> 4200.0 + rand01(s + 11) * 800.0   // K-type warm orange
                else -> 3100.0 + rand01(s + 11) * 600.0              // M-type pale reddish
            }

            // Realistic astronomical luminosity function: many faint stars (mag 4.5..7.4), rare bright stars (mag 0.4..2.5)
            val mU = rand01(s + 6)
            val mag = (0.45 + mU.pow(0.42) * 6.95).toFloat()
            list.add(ProceduralSkyStar(ra, dec, distPc, tempK, mag))
        }
        return list
    }

    data class ProceduralSkyStar(
        val raDeg: Double,
        val decDeg: Double,
        val distPc: Double,
        val tempK: Double,
        val magnitude: Float
    )
}
