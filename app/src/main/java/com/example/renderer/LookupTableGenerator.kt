package com.example.renderer

import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generates and decodes precomputed scientific lookup tables (LUTs) stored in `assets/luts/`:
 * - `blackhole_lensing.bin` (256x128 RGBA16F): Schwarzschild geodesic deflection, capture & photon-ring amplification
 * - `atmo_optical_depth.bin` (256x128 RGBA16F): Rayleigh + Mie atmospheric optical depth & transmittance
 * - `planet_biome_lut.bin` (256x32 RGBA8): Planetary biome, ocean bathymetry & gas giant zonal palette atlas
 */
object LookupTableGenerator {

    private const val MAGIC = 0x54554C41 // "ALUT" little-endian
    const val FORMAT_RGBA8 = 0
    const val FORMAT_RGBA16F = 1

    data class LutData(
        val width: Int,
        val height: Int,
        val format: Int,
        val rawBytes: ByteArray
    )

    fun floatToHalfBits(value: Float): Short {
        val bits = java.lang.Float.floatToRawIntBits(value)
        val sign = (bits ushr 16) and 0x8000
        var mantissa = bits and 0x007FFFFF
        var exp = (bits ushr 23) and 0xFF
        if (exp == 0xFF) {
            return (sign or 0x7C00 or if (mantissa != 0) 1 else 0).toShort()
        }
        exp -= 112 // 127 - 15
        if (exp >= 31) return (sign or 0x7BFF).toShort()
        if (exp <= 0) {
            if (exp < -10) return sign.toShort()
            mantissa = (mantissa or 0x00800000) shr (1 - exp)
            return (sign or ((mantissa + 0x1000) shr 13)).toShort()
        }
        return (sign or (exp shl 10) or ((mantissa + 0x1000) shr 13)).toShort()
    }

    fun halfBitsToFloat(half: Short): Float {
        val h = half.toInt() and 0xFFFF
        val sign = (h and 0x8000) shl 16
        val exp = (h ushr 10) and 0x1F
        val mant = h and 0x03FF
        val bits = when (exp) {
            0 -> if (mant == 0) sign else {
                var e = 113
                var m = mant shl 13
                while ((m and 0x00800000) == 0) {
                    m = m shl 1
                    e--
                }
                m = m and 0x007FFFFF
                sign or (e shl 23) or m
            }
            31 -> sign or 0x7F800000 or (mant shl 13)
            else -> sign or ((exp + 112) shl 23) or (mant shl 13)
        }
        return java.lang.Float.intBitsToFloat(bits)
    }

    fun writeLut(out: OutputStream, width: Int, height: Int, format: Int, rawBytes: ByteArray) {
        val header = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(MAGIC)
        header.putInt(width)
        header.putInt(height)
        header.putInt(format)
        out.write(header.array())
        out.write(rawBytes)
    }

    fun readLut(input: InputStream): LutData? {
        val bytes = input.readBytes()
        if (bytes.size < 16) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.int != MAGIC) return null
        val w = buf.int
        val h = buf.int
        val fmt = buf.int
        val expectedBytes = w * h * (if (fmt == FORMAT_RGBA16F) 8 else 4)
        if (bytes.size < 16 + expectedBytes) return null
        val payload = bytes.copyOfRange(16, 16 + expectedBytes)
        return LutData(w, h, fmt, payload)
    }

    /**
     * Precomputes Schwarzschild weak-to-strong-field deflection lookup (256x128 RGBA16F).
     * X-axis u in [0..1] maps impact parameter b/Rs in [0.95..9.0].
     * Y-axis v in [0..1] encodes camera distance factor r_cam/Rs in [3.0..60.0] (close vs far parallax).
     * Channels:
     * - R: Deflection angle deltaPhi (radians, capped [0..8.5])
     * - G: Event-horizon capture mask (0.0 escaping .. 1.0 captured inside photon sphere b_crit ~ 2.598 Rs)
     * - B: Closest approach r_min / Rs (normalized, >= 1.0)
     * - A: Relativistic gravitational lensing magnification / Einstein ring boost [1.0..4.5]
     */
    fun generateBlackHoleLensingLut(width: Int = 256, height: Int = 128): LutData {
        val raw = ByteBuffer.allocate(width * height * 8).order(ByteOrder.LITTLE_ENDIAN)
        val bCrit = 1.5 * sqrt(3.0) // ~2.598076 Rs

        for (y in 0 until height) {
            val v = y.toDouble() / (height - 1).coerceAtLeast(1)
            val camDistRs = 3.0 + v * v * 57.0

            for (x in 0 until width) {
                val u = x.toDouble() / (width - 1).coerceAtLeast(1)
                // Concentrate precision near the photon sphere (u^1.65)
                val bRs = 0.95 + u.pow(1.65) * 8.05

                // Integrate null geodesic u(phi) = 1 / r(phi) in Schwarzschild coordinates (Rs = 1)
                // Start at r = camDistRs with inward impact parameter bRs
                val sinAlpha = (bRs / camDistRs).coerceIn(0.0, 0.999999)
                var posX = -sqrt(max(camDistRs * camDistRs - bRs * bRs, 0.01))
                var posY = bRs
                var velX = sqrt(max(1.0 - sinAlpha * sinAlpha, 0.0))
                var velY = -sinAlpha * 0.0 // asymptotically parallel incoming ray along +X shifted by b
                // Exact straight incoming ray from -X at height b:
                posX = -camDistRs
                posY = bRs
                velX = 1.0
                velY = 0.0

                var minR = camDistRs
                var captured = false
                val maxSteps = 220
                for (step in 0 until maxSteps) {
                    val r2 = posX * posX + posY * posY
                    val r = sqrt(r2)
                    if (r < minR) minR = r
                    if (r <= 1.01) {
                        captured = true
                        break
                    }
                    if (r > camDistRs * 1.15 && step > 12 && (posX * velX + posY * velY) > 0.0) {
                        break
                    }
                    val dt = (0.085 * r).coerceIn(0.025, 0.45)
                    val h = posX * velY - posY * velX
                    val h2 = h * h
                    val invR5 = 1.0 / max(r2 * r2 * r, 0.02)
                    val accX = -1.5 * h2 * posX * invR5
                    val accY = -1.5 * h2 * posY * invR5

                    velX += accX * dt
                    velY += accY * dt
                    val vLen = sqrt(velX * velX + velY * velY).coerceAtLeast(1e-8)
                    velX /= vLen
                    velY /= vLen
                    posX += velX * dt
                    posY += velY * dt
                }

                val deflectionRad = if (captured) {
                    PI.toFloat()
                } else {
                    abs(kotlin.math.atan2(velY, velX)).toFloat().coerceIn(0f, 8.5f)
                }

                // Soft sub-pixel AA across the photon sphere capture boundary
                val captureSmooth = if (captured) {
                    1f
                } else {
                    val margin = ((bCrit + 0.14 - bRs) / 0.14).coerceIn(0.0, 1.0)
                    (margin * margin * (3.0 - 2.0 * margin)).toFloat() * 0.15f
                }

                val rMinOut = minR.toFloat().coerceIn(1.0f, 12.0f)
                val einsteinBoost = if (captured) {
                    1.0f
                } else {
                    (1.0 + exp(-max(bRs - bCrit, 0.0) * 2.1) * 1.85).toFloat().coerceIn(1.0f, 4.5f)
                }

                raw.putShort(floatToHalfBits(deflectionRad))
                raw.putShort(floatToHalfBits(captureSmooth))
                raw.putShort(floatToHalfBits(rMinOut))
                raw.putShort(floatToHalfBits(einsteinBoost))
            }
        }
        return LutData(width, height, FORMAT_RGBA16F, raw.array())
    }

    /**
     * Precomputes Rayleigh & Mie atmospheric optical depth lookup (256x128 RGBA16F).
     * u in [0..1]: normalized altitude h / H_atmo
     * v in [0..1]: (cosZenith + 1) * 0.5
     * Channels: R=Rayleigh depth, G=Mie depth, B=Transmittance luminance, A=Limb path density
     */
    fun generateAtmosphereOpticalLut(width: Int = 256, height: Int = 128): LutData {
        val raw = ByteBuffer.allocate(width * height * 8).order(ByteOrder.LITTLE_ENDIAN)
        val planetR = 1.0
        val atmoTop = 1.055
        val thickness = atmoTop - planetR
        val hRayleigh = thickness * 0.24
        val hMie = thickness * 0.08

        for (y in 0 until height) {
            val v = y.toDouble() / (height - 1).coerceAtLeast(1)
            val cosZenith = v * 2.0 - 1.0
            val sinZenith = sqrt(max(0.0, 1.0 - cosZenith * cosZenith))

            for (x in 0 until width) {
                val u = x.toDouble() / (width - 1).coerceAtLeast(1)
                val r0 = planetR + u * thickness

                // Ray-sphere exit distance from (0, r0) along (sinZenith, cosZenith)
                val b = r0 * cosZenith
                val c = r0 * r0 - atmoTop * atmoTop
                val disc = max(0.0, b * b - c)
                val pathLen = max(0.0, -b + sqrt(disc))

                // Check ground intersection for steep downward rays
                val cGround = r0 * r0 - planetR * planetR
                val discG = b * b - cGround
                val hitGround = (b < 0.0 && discG > 0.0)
                val marchLen = if (hitGround) max(0.0, -b - sqrt(discG)) else pathLen

                val samples = 24
                val ds = marchLen / samples
                var rayDepth = 0.0
                var mieDepth = 0.0
                for (i in 0 until samples) {
                    val s = (i + 0.5) * ds
                    val rx = s * sinZenith
                    val ry = r0 + s * cosZenith
                    val alt = max(0.0, sqrt(rx * rx + ry * ry) - planetR)
                    rayDepth += exp(-alt / hRayleigh) * ds
                    mieDepth += exp(-alt / hMie) * ds
                }

                // Normalize relative to vertical sea-level zenith column
                val normRay = (rayDepth / (hRayleigh * 1.4)).toFloat().coerceIn(0f, 16f)
                val normMie = (mieDepth / (hMie * 1.4)).toFloat().coerceIn(0f, 16f)
                val transmittance = exp(-(normRay * 0.42 + normMie * 0.28)).toFloat().coerceIn(0f, 1f)
                val limbWeight = (1f - transmittance).coerceIn(0f, 1f)

                raw.putShort(floatToHalfBits(normRay))
                raw.putShort(floatToHalfBits(normMie))
                raw.putShort(floatToHalfBits(transmittance))
                raw.putShort(floatToHalfBits(limbWeight))
            }
        }
        return LutData(width, height, FORMAT_RGBA16F, raw.array())
    }

    /**
     * Generates multi-row planetary & gas-giant biome color palette atlas (256x32 RGBA8).
     * Row indices match shader `sampleBiomeLut(u, rowIndex)`:
     * - 0: Earth oceanic bathymetry (abyssal -> pelagic -> turquoise shelf)
     * - 1: Earth tropical/temperate land (coast sand -> rainforest -> temperate -> alpine -> snow)
     * - 2: Earth arid/boreal land (savanna -> desert -> red sandstone -> rocky peak)
     * - 3: Mars regolith ramp (dark basalt -> dusty ochre -> iron oxide -> frost)
     * - 4: Venus / Titan dense haze ramp
     * - 5: Jupiter zonal bands (cream zones -> cinnamon belts -> rust storm)
     * - 6: Saturn butterscotch bands
     * - 7: Uranus / Neptune ice-giant bands
     * - 8: Ice dwarf / Europa cryo-tholin palette
     * - 9: Exoplanet lava / obsidian palette
     */
    fun generateBiomeAtlasLut(width: Int = 256, height: Int = 32): LutData {
        val raw = ByteArray(width * height * 4)

        fun lerpRgb(a: IntArray, b: IntArray, t: Float): IntArray {
            val k = t.coerceIn(0f, 1f)
            return intArrayOf(
                (a[0] + (b[0] - a[0]) * k).toInt().coerceIn(0, 255),
                (a[1] + (b[1] - a[1]) * k).toInt().coerceIn(0, 255),
                (a[2] + (b[2] - a[2]) * k).toInt().coerceIn(0, 255)
            )
        }

        fun sampleStops(stops: List<Pair<Float, IntArray>>, t: Float): IntArray {
            if (t <= stops.first().first) return stops.first().second
            if (t >= stops.last().first) return stops.last().second
            for (i in 0 until stops.size - 1) {
                val s0 = stops[i]
                val s1 = stops[i + 1]
                if (t in s0.first..s1.first) {
                    val local = (t - s0.first) / max(s1.first - s0.first, 1e-5f)
                    return lerpRgb(s0.second, s1.second, local)
                }
            }
            return stops.last().second
        }

        val palettes: List<List<Pair<Float, IntArray>>> = listOf(
            // 0: Earth Ocean Bathymetry (deep abyss -> pelagic slate-blue -> continental shelf)
            listOf(
                0.00f to intArrayOf(4, 12, 34),
                0.35f to intArrayOf(9, 27, 62),
                0.72f to intArrayOf(16, 52, 92),
                0.92f to intArrayOf(26, 86, 118),
                1.00f to intArrayOf(44, 118, 136)
            ),
            // 1: Earth Humid Land -> Boreal -> Alpine (muted natural satellite albedo)
            listOf(
                0.00f to intArrayOf(128, 122, 98),
                0.08f to intArrayOf(28, 62, 34),
                0.35f to intArrayOf(42, 78, 42),
                0.62f to intArrayOf(76, 86, 54),
                0.80f to intArrayOf(108, 100, 90),
                0.92f to intArrayOf(168, 172, 178),
                1.00f to intArrayOf(232, 238, 244)
            ),
            // 2: Earth Arid/Steppe -> Sahara Ochre -> Highland
            listOf(
                0.00f to intArrayOf(132, 122, 96),
                0.20f to intArrayOf(148, 124, 86),
                0.50f to intArrayOf(158, 114, 74),
                0.76f to intArrayOf(118, 88, 68),
                0.92f to intArrayOf(152, 146, 140),
                1.00f to intArrayOf(224, 230, 238)
            ),
            // 3: Mars Regolith (Syrtis basalt -> ochre highlands -> dusty iron oxide -> frost)
            listOf(
                0.00f to intArrayOf(64, 42, 34),
                0.32f to intArrayOf(112, 66, 46),
                0.66f to intArrayOf(168, 96, 62),
                0.88f to intArrayOf(196, 130, 88),
                1.00f to intArrayOf(228, 222, 214)
            ),
            // 4: Venus / Titan Haze
            listOf(
                0.00f to intArrayOf(144, 102, 52),
                0.45f to intArrayOf(188, 152, 96),
                0.80f to intArrayOf(216, 192, 142),
                1.00f to intArrayOf(234, 218, 182)
            ),
            // 5: Jupiter Zonal Belts (umber belts -> ochre/cream ammonia zones -> brick red GRS)
            listOf(
                0.00f to intArrayOf(118, 78, 54),
                0.24f to intArrayOf(166, 122, 86),
                0.52f to intArrayOf(208, 184, 154),
                0.78f to intArrayOf(226, 212, 192),
                1.00f to intArrayOf(186, 88, 56)
            ),
            // 6: Saturn Butterscotch (subtle creamy gold & pale olive polar bands)
            listOf(
                0.00f to intArrayOf(146, 128, 92),
                0.35f to intArrayOf(182, 162, 120),
                0.70f to intArrayOf(212, 194, 150),
                1.00f to intArrayOf(228, 214, 178)
            ),
            // 7: Ice Giants (Uranus pale cyan <-> Neptune deep cobalt)
            listOf(
                0.00f to intArrayOf(28, 58, 138),
                0.35f to intArrayOf(52, 96, 182),
                0.70f to intArrayOf(128, 186, 196),
                1.00f to intArrayOf(198, 226, 234)
            ),
            // 8: Cryo / Ice Dwarf / Europa
            listOf(
                0.00f to intArrayOf(96, 70, 58),
                0.32f to intArrayOf(150, 134, 120),
                0.68f to intArrayOf(202, 208, 216),
                1.00f to intArrayOf(232, 238, 244)
            ),
            // 9: Lava / Basalt Exoplanet
            listOf(
                0.00f to intArrayOf(20, 18, 20),
                0.45f to intArrayOf(48, 36, 34),
                0.75f to intArrayOf(148, 44, 16),
                1.00f to intArrayOf(255, 166, 38)
            )
        )

        var ptr = 0
        for (y in 0 until height) {
            val rowPalette = palettes[min(y / 3, palettes.lastIndex)]
            for (x in 0 until width) {
                val u = x.toFloat() / (width - 1).coerceAtLeast(1)
                val rgb = sampleStops(rowPalette, u)
                raw[ptr++] = rgb[0].toByte()
                raw[ptr++] = rgb[1].toByte()
                raw[ptr++] = rgb[2].toByte()
                raw[ptr++] = 255.toByte()
            }
        }
        return LutData(width, height, FORMAT_RGBA8, raw)
    }
}
