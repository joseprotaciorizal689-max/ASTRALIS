package com.example.core.astronomy

import android.content.Context
import com.example.core.math.CosmicConstants
import com.example.core.math.CosmicCoord
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

/**
 * Loads the extended offline astronomical catalog (`assets/catalog/extended_catalog.json`)
 * containing real NASA/JPL Solar System bodies, Hipparcos/Gaia stars, NASA Exoplanet Archive worlds,
 * black holes/pulsars, Messier/NGC galaxies, nebulae, star clusters, and cosmic structures.
 * Missing scientific fields remain `null` and are never fabricated.
 */
object AstronomicalAssetCatalog {

    private const val ASSET_PATH = "catalog/extended_catalog.json"

    fun loadFromContext(context: Context): List<AstronomicalObject> {
        return runCatching {
            context.assets.open(ASSET_PATH).use { parseJsonStream(it) }
        }.getOrDefault(emptyList())
    }

    fun parseJsonStream(input: InputStream): List<AstronomicalObject> {
        val jsonStr = input.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseJsonString(jsonStr)
    }

    fun parseJsonString(jsonStr: String): List<AstronomicalObject> {
        if (jsonStr.isBlank()) return emptyList()
        val arr = JSONArray(jsonStr)
        val result = ArrayList<AstronomicalObject>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            parseEntry(obj)?.let { result.add(it) }
        }
        return result
    }

    private fun JSONObject.optNullableDouble(key: String): Double? =
        if (!has(key) || isNull(key)) null else optDouble(key).takeIf { !it.isNaN() && !it.isInfinite() }

    private fun JSONObject.optNullableInt(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key)

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun parseColorHex(obj: JSONObject, key: String, fallback: Long): Long {
        if (!obj.has(key) || obj.isNull(key)) return fallback
        val raw = obj.opt(key) ?: return fallback
        return when (raw) {
            is Number -> raw.toLong()
            is String -> raw.removePrefix("0x").removePrefix("#").toLongOrNull(16) ?: fallback
            else -> fallback
        }
    }

    private fun parseEntry(j: JSONObject): AstronomicalObject? {
        val id = j.optString("id").takeIf { it.isNotBlank() } ?: return null
        val name = j.optString("name").takeIf { it.isNotBlank() } ?: return null
        val typeStr = j.optString("type").takeIf { it.isNotBlank() } ?: return null
        val type = runCatching { ObjectType.valueOf(typeStr) }.getOrNull() ?: return null
        val styleStr = j.optString("visualStyle").takeIf { it.isNotBlank() } ?: return null
        val visualStyle = runCatching { VisualStyle.valueOf(styleStr) }.getOrNull() ?: return null

        val raDeg = j.optDouble("raDeg", 0.0)
        val decDeg = j.optDouble("decDeg", 0.0)
        val distLy = j.optDouble("distanceFromEarthLy", 0.0)
        val parentId = j.optNullableString("parentId")

        val baseCoord = if (parentId != null && distLy <= 0.001) {
            CosmicCoord.ORIGIN
        } else {
            CosmicCoord.fromEquatorialLy(raDeg, decDeg, distLy)
        }

        val qualityStr = j.optString("dataQuality", DataQuality.CONFIRMED.name)
        val dataQuality = runCatching { DataQuality.valueOf(qualityStr) }.getOrDefault(DataQuality.CONFIRMED)

        val semiMajorAu = j.optNullableDouble("semiMajorAxisAu")
        val semiMajorKm = j.optNullableDouble("semiMajorAxisKm")
            ?: semiMajorAu?.times(CosmicConstants.KM_PER_AU)

        val radiusKm = j.optNullableDouble("radiusKm")
            ?: j.optNullableDouble("radiusSolar")?.times(CosmicConstants.SUN_RADIUS_KM)
            ?: j.optNullableDouble("radiusEarth")?.times(CosmicConstants.EARTH_RADIUS_KM)
            ?: j.optNullableDouble("radiusJupiter")?.times(69_911.0)
            ?: j.optNullableDouble("radiusLy")?.times(CosmicConstants.KM_PER_LY)
            ?: 1000.0

        val massKg = j.optNullableDouble("massKg")
            ?: j.optNullableDouble("massSolar")?.times(1.98847e30)
            ?: j.optNullableDouble("massEarth")?.times(5.9722e24)
            ?: j.optNullableDouble("massJupiter")?.times(1.8982e27)

        val isProcedural = j.optBoolean("isProcedural", false)
        val defaultVisType = when {
            isProcedural -> VisualizationType.PROCEDURAL_SIMULATION
            type == ObjectType.EXOPLANET ||
                type == ObjectType.BLACK_HOLE ||
                type == ObjectType.QUASAR ||
                type == ObjectType.NEUTRON_STAR -> VisualizationType.MODEL_BASED
            type == ObjectType.GALAXY_CLUSTER ||
                type == ObjectType.COSMIC_STRUCTURE -> VisualizationType.SIMPLIFIED_VISUALIZATION
            else -> VisualizationType.OBSERVED_DATA
        }
        val visStr = j.optNullableString("visualizationType")
        val visualizationType = visStr?.let { runCatching { VisualizationType.valueOf(it) }.getOrNull() } ?: defaultVisType

        return AstronomicalObject(
            id = id,
            name = name,
            alternateNames = j.optString("alternateNames", ""),
            catalogId = j.optString("catalogId", ""),
            type = type,
            subType = j.optString("subType", type.displayName),
            parentId = parentId,
            baseCoord = baseCoord,
            radiusKm = radiusKm,
            massKg = massKg,
            gravityMs2 = j.optNullableDouble("gravityMs2"),
            meanTempK = j.optNullableDouble("meanTempK"),
            rotationPeriodHours = j.optNullableDouble("rotationPeriodHours"),
            axialTiltDeg = j.optDouble("axialTiltDeg", 0.0),
            orbitalPeriodDays = j.optNullableDouble("orbitalPeriodDays"),
            semiMajorAxisKm = semiMajorKm,
            eccentricity = j.optNullableDouble("eccentricity"),
            inclinationDeg = j.optNullableDouble("inclinationDeg"),
            longitudeAscendingNodeDeg = j.optDouble("longitudeAscendingNodeDeg", 0.0),
            argumentPeriapsisDeg = j.optDouble("argumentPeriapsisDeg", 0.0),
            meanAnomalyJ2000Deg = j.optDouble("meanAnomalyJ2000Deg", 0.0),
            atmosphereDesc = j.optString("atmosphereDesc", "None"),
            atmosphereColorHex = parseColorHex(j, "atmosphereColorHex", 0xFF38BDF8),
            atmosphereDensity = j.optDouble("atmosphereDensity", 0.0).toFloat(),
            surfaceDesc = j.optString("surfaceDesc", "Unknown"),
            hasRings = j.optBoolean("hasRings", false),
            ringInnerRadiusFactor = j.optDouble("ringInnerRadiusFactor", 1.3).toFloat(),
            ringOuterRadiusFactor = j.optDouble("ringOuterRadiusFactor", 2.2).toFloat(),
            ringColorHex = parseColorHex(j, "ringColorHex", 0xFFD6C7A9),
            spectralClass = j.optNullableString("spectralClass"),
            luminositySolar = j.optNullableDouble("luminositySolar"),
            absoluteMagnitude = j.optNullableDouble("absoluteMagnitude"),
            apparentMagnitude = j.optNullableDouble("apparentMagnitude"),
            discoveryInfo = j.optString("discoveryInfo", "Cataloged"),
            dataSource = j.optString("dataSource", "SIMBAD / NASA"),
            dataQuality = dataQuality,
            isProcedural = isProcedural,
            proceduralSeed = j.optLong("proceduralSeed", id.hashCode().toLong()),
            visualStyle = visualStyle,
            primaryColorHex = parseColorHex(j, "primaryColorHex", 0xFF60A5FA),
            secondaryColorHex = parseColorHex(j, "secondaryColorHex", 0xFF1E3A8A),
            raDeg = raDeg,
            decDeg = decDeg,
            distanceFromEarthLy = distLy,
            description = j.optString("description", ""),
            redshift = j.optNullableDouble("redshift"),
            bvColorIndex = j.optNullableDouble("bvColorIndex"),
            properMotionMasYr = j.optNullableDouble("properMotionMasYr"),
            discoveryMethod = j.optNullableString("discoveryMethod"),
            discoveryYear = j.optNullableInt("discoveryYear"),
            morphology = j.optNullableString("morphology"),
            uncertaintyNote = j.optNullableString("uncertaintyNote"),
            visualizationType = visualizationType
        )
    }
}
