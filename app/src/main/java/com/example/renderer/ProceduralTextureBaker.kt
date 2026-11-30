package com.example.renderer

import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generates mipmapped ETC2 KTX textures and binary LUT assets on disk for offline bundling
 * in `app/src/main/assets/`. All noise functions are periodic where tiling is required.
 */
object ProceduralTextureBaker {

    private fun hash2(ix: Int, iy: Int, period: Int, seed: Int): Float {
        val x = ((ix % period) + period) % period
        val y = ((iy % period) + period) % period
        var n = x * 374761393 + y * 668265263 + seed * 1442695041
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return (n and 0x7FFFFFFF).toFloat() / 2147483647.0f
    }

    private fun tileNoise2D(u: Float, v: Float, period: Int, seed: Int): Float {
        val x = u * period
        val y = v * period
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val ux = fx * fx * (3f - 2f * fx)
        val uy = fy * fy * (3f - 2f * fy)

        val a = hash2(ix, iy, period, seed)
        val b = hash2(ix + 1, iy, period, seed)
        val c = hash2(ix, iy + 1, period, seed)
        val d = hash2(ix + 1, iy + 1, period, seed)
        val ab = a + (b - a) * ux
        val cd = c + (d - c) * ux
        return (ab + (cd - ab) * uy) * 2f - 1f
    }

    private fun tileFbm2D(u: Float, v: Float, basePeriod: Int, octaves: Int, seed: Int): Float {
        var sum = 0f
        var amp = 0.5f
        var period = basePeriod
        var s = seed
        for (i in 0 until octaves) {
            sum += amp * tileNoise2D(u, v, period, s)
            period *= 2
            amp *= 0.5f
            s += 97
        }
        return sum
    }

    private fun tileRidged2D(u: Float, v: Float, basePeriod: Int, octaves: Int, seed: Int): Float {
        var sum = 0f
        var amp = 0.5f
        var weight = 1f
        var period = basePeriod
        var s = seed
        for (i in 0 until octaves) {
            var n = 1f - abs(tileNoise2D(u, v, period, s))
            n = n * n * weight
            weight = (n * 1.65f).coerceIn(0f, 1f)
            sum += n * amp
            period *= 2
            amp *= 0.5f
            s += 131
        }
        return sum
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun toByte(v: Float): Byte = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()

    /**
     * Generates a 1024x1024 spiral galaxy disk map:
     * R = spiral arm stellar density
     * G = concave dark dust lane optical depth
     * B = star-forming H-II & OB-association knots
     * A = radial envelope
     */
    fun bakeGalaxySpiralDust(size: Int = 1024): ByteArray {
        val rgba = ByteArray(size * size * 4)
        var ptr = 0
        for (y in 0 until size) {
            val ny = (y + 0.5f) / size * 2f - 1f
            for (x in 0 until size) {
                val nx = (x + 0.5f) / size * 2f - 1f
                val r = sqrt(nx * nx + ny * ny)
                val phi = atan2(ny, nx)
                val u = (x + 0.5f) / size
                val v = (y + 0.5f) / size

                val warp = tileFbm2D(u, v, 6, 4, 17) * 0.85f
                val logSpiral = 3.25f * ln(r + 0.085f)
                val phase = 2f * (phi - logSpiral) + warp
                val armWave = (0.5f + 0.5f * cos(phase)).pow(2.2f)
                val secondaryArm = (0.5f + 0.5f * cos(phase * 2f + 0.7f)).pow(2.6f) * 0.45f

                val clump = 0.52f + 0.48f * tileFbm2D(u, v, 12, 4, 59)
                val fineFil = tileRidged2D(u, v, 10, 4, 103)

                val diskEnv = exp(-r * 2.15f) * (1f - smoothstep(0.68f, 0.99f, r))
                val bulge = exp(-r * 6.8f)

                val stellarArm = ((bulge * 0.95f + diskEnv * (0.20f + (armWave + secondaryArm) * 1.1f) * clump)).coerceIn(0f, 1f)

                // Dust shock lanes sit slightly inward/concave relative to bright arm ridge
                val dustWave = (0.5f + 0.5f * cos(phase + 0.68f)).pow(2.8f)
                val dustSpurs = smoothstep(-0.15f, 0.55f, tileFbm2D(u, v, 16, 4, 211))
                val dustMap = ((dustWave * 0.82f + fineFil * 0.45f) * dustSpurs * diskEnv * 1.65f).coerceIn(0f, 1f)

                // Compact H-II knots concentrated along spiral ridges outside core
                val knotNoise = smoothstep(0.18f, 0.62f, tileFbm2D(u, v, 24, 3, 307))
                val h2Map = (armWave * knotNoise * smoothstep(0.14f, 0.40f, r) * (1f - smoothstep(0.70f, 0.96f, r)) * 1.55f).coerceIn(0f, 1f)

                val alpha = (1f - smoothstep(0.75f, 1.0f, r)).coerceIn(0f, 1f)

                rgba[ptr++] = toByte(stellarArm)
                rgba[ptr++] = toByte(dustMap)
                rgba[ptr++] = toByte(h2Map)
                rgba[ptr++] = toByte(alpha)
            }
        }
        return rgba
    }

    /**
     * Generates a 512x512 elliptical & irregular galaxy map:
     * R = smooth de Vaucouleurs spheroid + subtle clumping
     * G = irregular starburst cloud turbulence
     * B = dust lane / ring extinction
     * A = soft radial mask
     */
    fun bakeGalaxyEllipticalIrregular(size: Int = 512): ByteArray {
        val rgba = ByteArray(size * size * 4)
        var ptr = 0
        for (y in 0 until size) {
            val ny = (y + 0.5f) / size * 2f - 1f
            for (x in 0 until size) {
                val nx = (x + 0.5f) / size * 2f - 1f
                val r = sqrt(nx * nx + ny * ny)
                val u = (x + 0.5f) / size
                val v = (y + 0.5f) / size

                val deVauc = exp(-sqrt(max(r, 0f)) * 4.2f) * (1f - smoothstep(0.70f, 0.99f, r))
                val clump = 0.5f + 0.5f * tileFbm2D(u, v, 8, 4, 419)
                val irreg = smoothstep(-0.12f, 0.52f, clump * 2f - 1f) * (1f - smoothstep(0.55f, 0.96f, r))
                val dust = smoothstep(0.10f, 0.58f, tileRidged2D(u, v, 10, 3, 509)) * (1f - smoothstep(0.60f, 0.95f, r))
                val alpha = (1f - smoothstep(0.78f, 1.0f, r)).coerceIn(0f, 1f)

                rgba[ptr++] = toByte(deVauc)
                rgba[ptr++] = toByte(irreg)
                rgba[ptr++] = toByte(dust)
                rgba[ptr++] = toByte(alpha)
            }
        }
        return rgba
    }

    /**
     * Generates a 1024x1024 seamless volumetric nebula filament map:
     * R = emission plasma clouds
     * G = shock-front supernova/pillar ridges
     * B = dark Bok globule absorption dust
     * A = fine wispy opacity
     */
    fun bakeNebulaFilaments(size: Int = 1024): ByteArray {
        val rgba = ByteArray(size * size * 4)
        var ptr = 0
        for (y in 0 until size) {
            val v = (y + 0.5f) / size
            for (x in 0 until size) {
                val u = (x + 0.5f) / size
                val warpU = u + tileFbm2D(u, v, 4, 3, 601) * 0.09f
                val warpV = v + tileFbm2D(u, v, 4, 3, 617) * 0.09f

                val emission = smoothstep(-0.22f, 0.45f, tileFbm2D(warpU, warpV, 6, 4, 641))
                val shock = tileRidged2D(warpU, warpV, 8, 4, 673).pow(1.35f)
                val darkDust = smoothstep(0.08f, 0.52f, tileFbm2D(u - warpU * 0.15f, v + warpV * 0.15f, 10, 4, 701))
                val wisp = (0.5f + 0.5f * tileFbm2D(warpU, warpV, 16, 3, 733)).coerceIn(0f, 1f)

                rgba[ptr++] = toByte(emission)
                rgba[ptr++] = toByte(shock)
                rgba[ptr++] = toByte(darkDust)
                rgba[ptr++] = toByte(wisp)
            }
        }
        return rgba
    }

    /**
     * Generates a 1024x1024 seamless triplanar planetary surface detail map:
     * R = macro fractal terrain / regolith
     * G = ridged tectonic cordilleras & canyon scarps
     * B = multi-scale impact craters & rims
     * A = fine micro-grain roughness
     */
    fun bakePlanetDetailNoise(size: Int = 1024): ByteArray {
        val rgba = ByteArray(size * size * 4)
        // Pre-seed deterministic crater centers on a torus
        val craterX = FloatArray(64)
        val craterY = FloatArray(64)
        val craterR = FloatArray(64)
        for (i in 0 until 64) {
            craterX[i] = hash2(i, 3, 256, 811)
            craterY[i] = hash2(i, 9, 256, 823)
            craterR[i] = 0.018f + hash2(i, 15, 256, 839).pow(2f) * 0.085f
        }

        var ptr = 0
        for (y in 0 until size) {
            val v = (y + 0.5f) / size
            for (x in 0 until size) {
                val u = (x + 0.5f) / size

                val macro = (0.5f + 0.5f * tileFbm2D(u, v, 6, 4, 853)).coerceIn(0f, 1f)
                val ridges = tileRidged2D(u, v, 8, 4, 881).coerceIn(0f, 1f)
                val micro = (0.5f + 0.5f * tileFbm2D(u, v, 32, 3, 911)).coerceIn(0f, 1f)

                var craterField = 0.45f
                for (c in 0 until 64) {
                    var dx = abs(u - craterX[c])
                    var dy = abs(v - craterY[c])
                    if (dx > 0.5f) dx = 1f - dx
                    if (dy > 0.5f) dy = 1f - dy
                    val dist = sqrt(dx * dx + dy * dy) / craterR[c]
                    if (dist < 1.35f) {
                        val bowl = -0.35f * (1f - smoothstep(0.25f, 0.92f, dist))
                        val rim = 0.34f * exp(-((dist - 0.96f) * 6.5f).let { it * it })
                        craterField += bowl + rim
                    }
                }

                rgba[ptr++] = toByte(macro)
                rgba[ptr++] = toByte(ridges)
                rgba[ptr++] = toByte(craterField.coerceIn(0f, 1f))
                rgba[ptr++] = toByte(micro)
            }
        }
        return rgba
    }

    /**
     * Generates a 1024x1024 seamless planetary cloud deck texture:
     * R = macro cloud cover
     * G = high-altitude cirrus wisps
     * B = storm anvil thickness
     * A = cloud opacity
     */
    fun bakePlanetClouds(size: Int = 1024): ByteArray {
        val rgba = ByteArray(size * size * 4)
        var ptr = 0
        for (y in 0 until size) {
            val v = (y + 0.5f) / size
            for (x in 0 until size) {
                val u = (x + 0.5f) / size
                val wx = u + tileFbm2D(u, v, 4, 3, 947) * 0.08f
                val wy = v + tileFbm2D(u, v, 4, 3, 971) * 0.06f

                val macro = smoothstep(-0.08f, 0.48f, tileFbm2D(wx, wy, 5, 4, 991))
                val cirrus = smoothstep(0.05f, 0.55f, tileFbm2D(wx * 1.5f, wy, 12, 3, 1013))
                val storm = (macro * 0.7f + cirrus * 0.35f).coerceIn(0f, 1f)
                val alpha = smoothstep(0.12f, 0.78f, macro * 0.75f + cirrus * 0.35f)

                rgba[ptr++] = toByte(macro)
                rgba[ptr++] = toByte(cirrus)
                rgba[ptr++] = toByte(storm)
                rgba[ptr++] = toByte(alpha)
            }
        }
        return rgba
    }

    /**
     * Generates a 1024x128 planetary ring texture (X=radial t in [0..1], Y=azimuthal micro-banding):
     * R = multi-scale ringlet density (C-ring, dense B-ring, Cassini Division, A-ring, Encke, F-ring)
     * G = compositional icy warmth vs cool mineral tint
     * B = forward phase-scattering weight
     * A = optical opacity
     */
    fun bakePlanetRings(width: Int = 1024, height: Int = 128): ByteArray {
        val rgba = ByteArray(width * height * 4)
        var ptr = 0
        for (y in 0 until height) {
            val v = (y + 0.5f) / height
            for (x in 0 until width) {
                val t = (x + 0.5f) / width
                val cRing = smoothstep(0.0f, 0.24f, t)
                val macro = (0.26f + 0.74f * cRing) * (0.80f + 0.20f * cos(t * 17.5f))
                val packet = 0.65f + 0.35f * sin(t * 29.0f)
                val ringlets = 0.56f +
                    0.16f * sin(t * 64f) +
                    0.14f * sin(t * 192f + cos(t * 28f) * 1.6f) * packet +
                    0.10f * sin(t * 480f) +
                    0.06f * tileFbm2D(t, v, 8, 2, 1103)

                val cassini = 1f - smoothstep(0f, 0.042f, abs(t - 0.625f))
                val encke = 1f - smoothstep(0f, 0.012f, abs(t - 0.875f))
                val maxwell = 1f - smoothstep(0f, 0.009f, abs(t - 0.185f))
                val fDist = (t - 0.968f) * 68f
                val fRing = exp(-(fDist * fDist)) * 0.52f
                val edgeFade = smoothstep(0f, 0.055f, t) * (1f - smoothstep(0.91f, 0.995f, t))

                val density = ((macro * ringlets * edgeFade + fRing) *
                    (1f - cassini * 0.96f) * (1f - encke * 0.84f) * (1f - maxwell * 0.74f)).coerceIn(0f, 1f)
                val warmth = (0.5f + 0.5f * sin(t * 26f + cos(t * 82f) * 0.6f)).coerceIn(0f, 1f)
                val scatter = (0.35f + 0.65f * (1f - density * 0.55f)).coerceIn(0f, 1f)

                rgba[ptr++] = toByte(density)
                rgba[ptr++] = toByte(warmth)
                rgba[ptr++] = toByte(scatter)
                rgba[ptr++] = toByte(density)
            }
        }
        return rgba
    }

    /**
     * Generates a 512x512 star corona & optical PSF flare texture:
     * R = radial coronal streamers
     * G = smooth Airy-disk glow falloff
     * B = subtle 4-point diffraction spikes
     * A = overall envelope
     */
    fun bakeStarCoronaPsf(size: Int = 512): ByteArray {
        val rgba = ByteArray(size * size * 4)
        var ptr = 0
        for (y in 0 until size) {
            val ny = (y + 0.5f) / size * 2f - 1f
            for (x in 0 until size) {
                val nx = (x + 0.5f) / size * 2f - 1f
                val r = sqrt(nx * nx + ny * ny)
                val angle = atan2(ny, nx)
                val rayNoise = 0.55f + 0.45f * sin(angle * 7f + cos(angle * 13f) * 1.4f)
                val streamers = exp(-r * 3.8f) * rayNoise * (1f - smoothstep(0.75f, 1.0f, r))
                val airy = (exp(-r * r * 14f) * 0.75f + exp(-r * 4.5f) * 0.25f) * (1f - smoothstep(0.82f, 1.0f, r))
                val spike = ((exp(-abs(nx) * 28f) + exp(-abs(ny) * 28f)) * (1f - smoothstep(0.1f, 0.98f, r)) * 0.55f).coerceIn(0f, 1f)
                val env = (1f - smoothstep(0.82f, 1.0f, r)).coerceIn(0f, 1f)

                rgba[ptr++] = toByte(streamers)
                rgba[ptr++] = toByte(airy)
                rgba[ptr++] = toByte(spike)
                rgba[ptr++] = toByte(env)
            }
        }
        return rgba
    }

    private fun hash3(ix: Int, iy: Int, iz: Int, seed: Int): Float {
        var n = ix * 374761393 + iy * 668265263 + iz * 2147483647 + seed * 1442695041
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return (n and 0x7FFFFFFF).toFloat() / 2147483647.0f
    }

    private fun noise3D(x: Float, y: Float, z: Float, seed: Int): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val iz = floor(z).toInt()
        val fx = x - ix
        val fy = y - iy
        val fz = z - iz
        val ux = fx * fx * (3f - 2f * fx)
        val uy = fy * fy * (3f - 2f * fy)
        val uz = fz * fz * (3f - 2f * fz)

        fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
        val n000 = hash3(ix, iy, iz, seed)
        val n100 = hash3(ix + 1, iy, iz, seed)
        val n010 = hash3(ix, iy + 1, iz, seed)
        val n110 = hash3(ix + 1, iy + 1, iz, seed)
        val n001 = hash3(ix, iy, iz + 1, seed)
        val n101 = hash3(ix + 1, iy, iz + 1, seed)
        val n011 = hash3(ix, iy + 1, iz + 1, seed)
        val n111 = hash3(ix + 1, iy + 1, iz + 1, seed)

        val nx00 = lerp(n000, n100, ux)
        val nx10 = lerp(n010, n110, ux)
        val nx01 = lerp(n001, n101, ux)
        val nx11 = lerp(n011, n111, ux)
        return lerp(lerp(nx00, nx10, uy), lerp(nx01, nx11, uy), uz) * 2f - 1f
    }

    private fun fbm3D(x: Float, y: Float, z: Float, octaves: Int, seed: Int): Float {
        var sum = 0f
        var amp = 0.5f
        var freq = 1f
        var s = seed
        for (i in 0 until octaves) {
            sum += amp * noise3D(x * freq, y * freq, z * freq, s)
            freq *= 2.09f
            amp *= 0.5f
            s += 79
        }
        return sum
    }

    private fun ridged3D(x: Float, y: Float, z: Float, octaves: Int, seed: Int): Float {
        var sum = 0f
        var amp = 0.5f
        var weight = 1f
        var freq = 1f
        var s = seed
        for (i in 0 until octaves) {
            var n = 1f - abs(noise3D(x * freq, y * freq, z * freq, s))
            n = n * n * weight
            weight = (n * 1.65f).coerceIn(0f, 1f)
            sum += n * amp
            freq *= 2.13f
            amp *= 0.5f
            s += 113
        }
        return sum
    }

    private fun sphereVecFromLatLon(latDeg: Float, lonDeg: Float): FloatArray {
        val lat = (latDeg * PI / 180.0).toFloat()
        val lon = (lonDeg * PI / 180.0).toFloat()
        val cl = cos(lat)
        return floatArrayOf(cl * cos(lon), sin(lat), -cl * sin(lon))
    }

    private fun sphericalGaussian(
        px: Float,
        py: Float,
        pz: Float,
        latDeg: Float,
        lonDeg: Float,
        radLatDeg: Float,
        radLonDeg: Float,
        rotDeg: Float = 0f,
        weight: Float = 1f
    ): Float {
        val lat0 = (latDeg * PI / 180.0).toFloat()
        val lon0 = (lonDeg * PI / 180.0).toFloat()
        val c = sphereVecFromLatLon(latDeg, lonDeg)
        // Tangent basis at (lat0, lon0)
        val eLonX = -sin(lon0)
        val eLonZ = -cos(lon0)
        val eLatX = -sin(lat0) * cos(lon0)
        val eLatY = cos(lat0)
        val eLatZ = sin(lat0) * sin(lon0)

        val dx = px - c[0]
        val dy = py - c[1]
        val dz = pz - c[2]
        // Discard far hemisphere to prevent antipodal bleed
        val dotCenter = px * c[0] + py * c[1] + pz * c[2]
        if (dotCenter < 0.0f) return 0f

        val u = dx * eLonX + dz * eLonZ
        val v = dx * eLatX + dy * eLatY + dz * eLatZ
        val ang = (rotDeg * PI / 180.0).toFloat()
        val ca = cos(ang)
        val sa = sin(ang)
        val ur = u * ca - v * sa
        val vr = u * sa + v * ca
        val rx = (radLonDeg * PI / 180.0).toFloat().coerceAtLeast(0.01f)
        val ry = (radLatDeg * PI / 180.0).toFloat().coerceAtLeast(0.01f)
        val d2 = (ur / rx) * (ur / rx) + (vr / ry) * (vr / ry)
        if (d2 > 6.5f) return 0f
        return weight * exp(-d2 * 1.15f)
    }

    /**
     * Generates a 2048x1024 equirectangular Earth geophysical & biome map:
     * R = elevation (<0.50 ocean bathymetry, 0.50 sea level, >0.50 continents & orogeny)
     * G = natural biome humidity/vegetation (0=hyper-arid desert, 0.5=temperate, 1=rainforest)
     * B = mountain/plateau relief intensity
     * A = sharp landmask + coastal shelf transition
     */
    fun bakeEarthGeophyMap(width: Int = 2048, height: Int = 1024): ByteArray {
        val rgba = ByteArray(width * height * 4)
        var ptr = 0

        data class GeoBlob(
            val lat: Float,
            val lon: Float,
            val rLat: Float,
            val rLon: Float,
            val rot: Float,
            val w: Float
        )

        val continents = listOf(
            // North America & Caribbean
            GeoBlob(63.5f, -152f, 5.8f, 15.5f, -12f, 0.94f), // Alaska
            GeoBlob(58f, -110f, 13f, 22f, -18f, 1.06f),      // Canada
            GeoBlob(48.5f, -56f, 2.5f, 3.2f, 18f, 0.76f),    // Newfoundland
            GeoBlob(44f, -100f, 13f, 22f, -8f, 1.08f),       // Central US / Rockies
            GeoBlob(38f, -82f, 8f, 10f, 24f, 0.93f),         // US East Coast
            GeoBlob(28f, -81.5f, 4.4f, 1.9f, -8f, 0.74f),    // Florida
            GeoBlob(26.5f, -111.5f, 4.5f, 1.3f, -34f, 0.72f),// Baja California
            GeoBlob(23f, -102f, 7f, 5.8f, -34f, 0.90f),      // Mexico
            GeoBlob(13f, -86f, 4.2f, 5.2f, -38f, 0.74f),     // Central America
            GeoBlob(21.5f, -77f, 2.2f, 6.2f, -14f, 0.72f),   // Cuba / Greater Antilles
            // Greenland & Iceland
            GeoBlob(73f, -42f, 9.5f, 16f, 14f, 1.12f),
            GeoBlob(65f, -18.5f, 2.1f, 3.8f, 0f, 0.78f),
            // South America
            GeoBlob(4f, -68f, 8f, 10f, -20f, 0.98f),         // Colombia/Venezuela
            GeoBlob(-6f, -56f, 12f, 17f, -15f, 1.15f),       // Amazon & Brazil
            GeoBlob(-17f, -43f, 10f, 8f, 20f, 0.96f),        // Eastern Brazil bulge
            GeoBlob(-22f, -65f, 14f, 6.5f, 8f, 1.05f),       // Central Andes / Chaco
            GeoBlob(-41f, -68f, 13f, 4.2f, 14f, 0.92f),      // Patagonia
            // Europe
            GeoBlob(40.5f, -4f, 4.2f, 4.8f, 0f, 0.90f),      // Iberia
            GeoBlob(47.5f, 4f, 5.2f, 6.5f, 12f, 0.92f),      // France / W Europe
            GeoBlob(54f, -2.5f, 3.8f, 2.5f, -10f, 0.80f),    // Great Britain
            GeoBlob(53.3f, -8f, 1.9f, 1.7f, 0f, 0.70f),      // Ireland
            GeoBlob(42.8f, 12.5f, 4.6f, 1.9f, -34f, 0.82f),  // Italy
            GeoBlob(37.5f, 14.2f, 1.2f, 1.6f, 0f, 0.68f),    // Sicily
            GeoBlob(51f, 22f, 7f, 14f, 6f, 0.98f),           // Central/East Europe
            GeoBlob(63f, 17f, 7.5f, 9.5f, 36f, 0.96f),       // Scandinavia
            GeoBlob(40.5f, 22.5f, 4.0f, 3.8f, -10f, 0.84f),  // Balkans / Greece
            // Africa
            GeoBlob(31f, -3f, 5.2f, 8.5f, 12f, 0.94f),       // Morocco/Algeria
            GeoBlob(21f, 6f, 11f, 18f, -4f, 1.16f),          // Sahara / West Africa
            GeoBlob(12f, 24f, 11f, 15f, 0f, 1.12f),          // Sahel / Sudan
            GeoBlob(8.5f, 44f, 6.2f, 7.2f, 25f, 0.94f),      // Horn of Africa
            GeoBlob(-2f, 23f, 11f, 10f, 0f, 1.10f),          // Congo / East Africa
            GeoBlob(-18f, 24f, 11f, 9f, 6f, 1.06f),          // Southern Africa
            GeoBlob(-29f, 24f, 6.5f, 5.5f, 10f, 0.90f),      // South Africa cape
            GeoBlob(-19f, 46.5f, 6.2f, 2.2f, 18f, 0.88f),    // Madagascar
            // Middle East & Asia
            GeoBlob(39f, 35f, 3.2f, 7.0f, 0f, 0.90f),        // Anatolia
            GeoBlob(23.5f, 45f, 7.5f, 8.5f, -32f, 1.02f),    // Arabian Peninsula
            GeoBlob(33f, 54f, 6.5f, 8.5f, -16f, 0.98f),      // Iran / Plateau
            GeoBlob(50f, 68f, 12f, 24f, 4f, 1.14f),          // Kazakhstan / Steppe
            GeoBlob(63f, 98f, 12f, 36f, 2f, 1.16f),          // Siberia
            GeoBlob(66f, 146f, 8f, 26f, -8f, 1.04f),         // Far East Siberia
            GeoBlob(57f, 160f, 5.5f, 2.8f, 22f, 0.82f),      // Kamchatka
            GeoBlob(34f, 86f, 9.5f, 16f, -8f, 1.18f),        // Tibet / Himalayas
            GeoBlob(21f, 78f, 8.5f, 7.2f, 6f, 1.02f),        // India
            GeoBlob(12f, 77.5f, 5.0f, 3.2f, 0f, 0.86f),      // South India
            GeoBlob(7.8f, 80.7f, 1.8f, 1.2f, 0f, 0.72f),     // Sri Lanka
            GeoBlob(34f, 110f, 10.5f, 13f, 8f, 1.12f),       // China
            GeoBlob(23.7f, 121f, 1.8f, 1.1f, 15f, 0.70f),    // Taiwan
            GeoBlob(16f, 102f, 7.5f, 5.0f, -15f, 0.94f),     // Indochina
            GeoBlob(5f, 101.5f, 4.5f, 1.6f, -24f, 0.78f),    // Malay Peninsula
            GeoBlob(37f, 127.5f, 3.0f, 1.8f, -14f, 0.76f),   // Korea
            GeoBlob(36.5f, 138.5f, 5.0f, 2.2f, 38f, 0.84f),  // Japan
            GeoBlob(-1f, 101.5f, 4.8f, 2.0f, -42f, 0.80f),   // Sumatra
            GeoBlob(1f, 114f, 4.0f, 3.6f, 15f, 0.84f),       // Borneo
            GeoBlob(-2f, 120.5f, 2.8f, 2.4f, 20f, 0.74f),    // Sulawesi
            GeoBlob(-7.2f, 110f, 1.5f, 4.8f, -5f, 0.74f),    // Java
            GeoBlob(-5f, 141f, 3.4f, 7.0f, -18f, 0.86f),     // New Guinea
            GeoBlob(13f, 122f, 4.5f, 1.9f, -10f, 0.74f),     // Philippines
            // Australia & New Zealand
            GeoBlob(-25f, 124f, 9.5f, 11f, -6f, 1.04f),      // Western Australia
            GeoBlob(-26f, 142f, 9.0f, 9.5f, 10f, 1.02f),     // Eastern Australia
            GeoBlob(-14f, 143f, 4.0f, 2.4f, -12f, 0.78f),    // Cape York
            GeoBlob(-42f, 146.5f, 2.0f, 2.0f, 0f, 0.74f),    // Tasmania
            GeoBlob(-43.5f, 170.5f, 3.0f, 1.4f, 40f, 0.80f), // NZ South Island
            GeoBlob(-38.5f, 175.8f, 2.4f, 1.4f, 28f, 0.76f)  // NZ North Island
        )

        val seaCutouts = listOf(
            GeoBlob(60f, -84f, 6.0f, 8.5f, 0f, 0.92f),       // Hudson Bay
            GeoBlob(25f, -90f, 5.2f, 7.8f, 0f, 0.95f),       // Gulf of Mexico
            GeoBlob(15f, -75f, 5.0f, 11f, 0f, 0.86f),        // Caribbean
            GeoBlob(36f, 15f, 4.2f, 16f, -6f, 0.98f),        // Western/Central Med
            GeoBlob(34.5f, 29f, 3.4f, 8.5f, 0f, 0.92f),      // Eastern Med
            GeoBlob(43.2f, 34f, 2.4f, 4.8f, 0f, 0.88f),      // Black Sea
            GeoBlob(21f, 38f, 7.0f, 1.5f, -32f, 0.90f),      // Red Sea
            GeoBlob(26.5f, 52f, 2.2f, 3.5f, -30f, 0.84f),    // Persian Gulf
            GeoBlob(42f, 51f, 4.5f, 2.2f, -6f, 0.80f),       // Caspian Sea
            GeoBlob(58f, 19f, 5.0f, 3.5f, 28f, 0.84f),       // Baltic Sea
            GeoBlob(56.5f, 3f, 4.5f, 4.2f, 0f, 0.84f),       // North Sea
            GeoBlob(2f, 2f, 5.5f, 8.5f, 0f, 0.95f),          // Gulf of Guinea
            GeoBlob(15f, 89f, 5.8f, 5.5f, 0f, 0.90f),        // Bay of Bengal
            GeoBlob(15f, 65f, 6.5f, 7.0f, 0f, 0.90f),        // Arabian Sea
            GeoBlob(-34f, 131f, 3.5f, 6.5f, 0f, 0.86f),      // Great Australian Bight
            GeoBlob(-13.5f, 139f, 3.0f, 3.0f, 0f, 0.84f),    // Gulf of Carpentaria
            GeoBlob(40f, 134f, 4.5f, 4.5f, 30f, 0.88f)       // Sea of Japan
        )

        val mountainChains = listOf(
            GeoBlob(33f, 86f, 4.8f, 12f, -14f, 0.96f),       // Himalayas / Tibetan Plateau
            GeoBlob(-16f, -69f, 18f, 3.0f, 12f, 0.90f),      // Andes
            GeoBlob(46f, -114f, 14f, 4.5f, -22f, 0.80f),     // Rockies
            GeoBlob(46.5f, 10f, 2.2f, 4.5f, 12f, 0.68f),     // Alps
            GeoBlob(5f, 36f, 11f, 3.0f, 8f, 0.62f),          // East African Highlands
            GeoBlob(62f, -42f, 10f, 10f, 0f, 0.56f)          // Greenland ice dome
        )

        val deserts = listOf(
            GeoBlob(23f, 12f, 9f, 22f, 0f, 1.05f),           // Sahara
            GeoBlob(23f, 46f, 6.5f, 8f, -20f, 0.95f),        // Arabia
            GeoBlob(41f, 94f, 6f, 13f, 6f, 0.84f),           // Gobi / Taklamakan
            GeoBlob(-24f, 130f, 7f, 11f, 0f, 0.86f),         // Australian Outback
            GeoBlob(-24f, 19f, 5.5f, 5f, 0f, 0.78f),         // Kalahari / Namib
            GeoBlob(33f, -112f, 5.5f, 5.5f, -18f, 0.80f),    // Sonora / Mojave
            GeoBlob(-23f, -69f, 5.5f, 2.2f, 8f, 0.76f)       // Atacama
        )

        val rainforests = listOf(
            GeoBlob(-4f, -61f, 10f, 13f, 0f, 1.06f),         // Amazonia
            GeoBlob(1f, 21f, 7.5f, 9f, 0f, 0.98f),           // Congo Basin
            GeoBlob(-1f, 110f, 8f, 18f, -8f, 0.96f),         // Maritime SE Asia
            GeoBlob(11f, 102f, 6f, 6f, 0f, 0.86f)            // Indochina
        )

        for (y in 0 until height) {
            val latDeg = 90f - ((y + 0.5f) / height) * 180f
            val latRad = (latDeg * PI / 180.0).toFloat()
            val cosLat = cos(latRad)
            val sinLat = sin(latRad)

            for (x in 0 until width) {
                val lonDeg = ((x + 0.5f) / width) * 360f - 180f
                val lonRad = (lonDeg * PI / 180.0).toFloat()
                val px = cosLat * cos(lonRad)
                val py = sinLat
                val pz = -cosLat * sin(lonRad)

                // 3D spherical coastline fractal perturbation (seamless across date-line & poles)
                val warpX = fbm3D(px * 2.5f + 1.3f, py * 2.5f, pz * 2.5f, 3, 1201) * 0.08f
                val warpY = fbm3D(px * 2.5f, py * 2.5f + 2.7f, pz * 2.5f, 3, 1237) * 0.08f
                val warpZ = fbm3D(px * 2.5f, py * 2.5f, pz * 2.5f + 4.1f, 3, 1279) * 0.08f
                val wx = px + warpX
                val wy = py + warpY
                val wz = pz + warpZ
                val wLen = sqrt(wx * wx + wy * wy + wz * wz).coerceAtLeast(1e-5f)
                val nx = wx / wLen
                val ny = wy / wLen
                val nz = wz / wLen

                var landScore = 0f
                for (b in continents) {
                    landScore = max(landScore, sphericalGaussian(nx, ny, nz, b.lat, b.lon, b.rLat, b.rLon, b.rot, b.w))
                }
                // Antarctica
                val antLat = (-78f - latDeg) / 8f
                val antEmbayment =
                    sphericalGaussian(nx, ny, nz, -76f, -172f, 5f, 16f, 0f, 0.65f) + // Ross Sea
                    sphericalGaussian(nx, ny, nz, -74f, -46f, 5f, 14f, 0f, 0.62f)    // Weddell Sea
                val ant = smoothstep(-0.3f, 0.9f, antLat) * 1.05f - antEmbayment
                landScore = max(landScore, ant)

                var seaCut = 0f
                for (c in seaCutouts) {
                    seaCut = max(seaCut, sphericalGaussian(nx, ny, nz, c.lat, c.lon, c.rLat, c.rLon, c.rot, c.w))
                }

                val coastNoise = fbm3D(px * 7.5f, py * 7.5f, pz * 7.5f, 4, 1303) * 0.21f
                val fineCoast = fbm3D(px * 24f, py * 24f, pz * 24f, 3, 1361) * 0.09f
                val microCoast = fbm3D(px * 56f, py * 56f, pz * 56f, 2, 1381) * 0.038f
                val rawHeight = (landScore - seaCut * 0.74f) - 0.42f + coastNoise + fineCoast + microCoast

                var mtnScore = 0f
                for (m in mountainChains) {
                    mtnScore = max(mtnScore, sphericalGaussian(nx, ny, nz, m.lat, m.lon, m.rLat, m.rLon, m.rot, m.w))
                }
                val ridgedMtn = ridged3D(px * 9f, py * 9f, pz * 9f, 4, 1409) * mtnScore

                // Map into [0..1] where 0.50 is exact sea level
                val elev = if (rawHeight >= 0f) {
                    0.50f + (rawHeight * 0.45f + ridgedMtn * 0.34f).coerceIn(0f, 0.495f)
                } else {
                    val abyss = fbm3D(px * 4.5f, py * 4.5f, pz * 4.5f, 3, 1451) * 0.12f
                    (0.50f + rawHeight * 0.62f + abyss).coerceIn(0.01f, 0.498f)
                }

                // Biome humidity: 0 = desert, 0.5 = temperate/savanna, 1 = rainforest
                var arid = 0f
                for (d in deserts) {
                    arid = max(arid, sphericalGaussian(px, py, pz, d.lat, d.lon, d.rLat, d.rLon, d.rot, d.w))
                }
                var lush = 0f
                for (f in rainforests) {
                    lush = max(lush, sphericalGaussian(px, py, pz, f.lat, f.lon, f.rLat, f.rLon, f.rot, f.w))
                }
                val latBandArid = exp(-((abs(latDeg) - 25f) / 10f).let { it * it }) * 0.28f
                val biomeNoise = fbm3D(px * 5.2f, py * 5.2f, pz * 5.2f, 3, 1493) * 0.18f
                val humidity = (0.50f + lush * 0.48f - arid * 0.52f - latBandArid + biomeNoise).coerceIn(0f, 1f)

                val relief = (ridgedMtn * 0.9f + max(0f, rawHeight) * 0.35f).coerceIn(0f, 1f)
                val landMask = smoothstep(0.492f, 0.508f, elev)

                rgba[ptr++] = toByte(elev)
                rgba[ptr++] = toByte(humidity)
                rgba[ptr++] = toByte(relief)
                rgba[ptr++] = toByte(landMask)
            }
        }
        return rgba
    }

    /**
     * Generates a 2048x1024 equirectangular Mars topography & basaltic albedo map:
     * R = Martian elevation (Vastitas Borealis lowlands, Tharsis bulge, Olympus Mons, Valles Marineris, Hellas)
     * G = dark basaltic albedo (0 = dark Syrtis Major / Acidalia, 1 = bright iron-oxide Arabia/Tharsis dust)
     * B = multi-scale canyon/crater rim sharpness
     * A = fine regolith variation
     */
    fun bakeMarsAlbedoTopo(width: Int = 2048, height: Int = 1024): ByteArray {
        val rgba = ByteArray(width * height * 4)
        var ptr = 0

        data class MarsFeature(val lat: Float, val lon: Float, val rLat: Float, val rLon: Float, val rot: Float, val w: Float)

        val darkBasalt = listOf(
            MarsFeature(9f, 69.5f, 16f, 11f, 10f, 0.94f),      // Syrtis Major
            MarsFeature(50f, -21f, 17f, 28f, -8f, 0.88f),      // Acidalia Planitia
            MarsFeature(-18f, -28f, 14f, 24f, 15f, 0.84f),     // Mare Erythraeum / Margaritifer
            MarsFeature(-25f, -85f, 10f, 16f, 0f, 0.74f),      // Solis Lacus
            MarsFeature(-4f, 22f, 8f, 30f, -5f, 0.78f),        // Sinus Sabaeus / Meridiani
            MarsFeature(-28f, 145f, 12f, 34f, -15f, 0.80f),    // Mare Cimmerium
            MarsFeature(-30f, -155f, 10f, 26f, 12f, 0.76f)     // Mare Sirenum
        )

        val mCount = 110
        val mVec = Array(mCount) { idx ->
            val u = hash3(idx, 4, 9, 2501)
            val v = hash3(idx, 7, 13, 2521)
            val lat = (Math.asin((u * 2f - 1f).toDouble()) * 180.0 / PI).toFloat()
            val lon = v * 360f - 180f
            sphereVecFromLatLon(lat, lon)
        }
        val mRad = FloatArray(mCount) { idx -> 0.022f + hash3(idx, 11, 19, 2543).pow(2.2f) * 0.085f }

        for (y in 0 until height) {
            val latDeg = 90f - ((y + 0.5f) / height) * 180f
            val latRad = (latDeg * PI / 180.0).toFloat()
            val cosLat = cos(latRad)
            val sinLat = sin(latRad)

            for (x in 0 until width) {
                val lonDeg = ((x + 0.5f) / width) * 360f - 180f
                val lonRad = (lonDeg * PI / 180.0).toFloat()
                val px = cosLat * cos(lonRad)
                val py = sinLat
                val pz = -cosLat * sin(lonRad)

                // Crustal dichotomy: northern lowlands vs southern highlands
                val dichotomy = smoothstep(22f, -18f, latDeg + fbm3D(px * 2.4f, py * 2.4f, pz * 2.4f, 3, 2101) * 18f) * 0.28f

                // Tharsis volcanic plateau + Olympus Mons + Tharsis Montes + Elysium Mons
                val tharsis = sphericalGaussian(px, py, pz, 2f, -108f, 28f, 34f, 0f, 0.30f)
                val olympus = sphericalGaussian(px, py, pz, 18.6f, -133.8f, 4.8f, 5.2f, 0f, 0.44f) -
                    sphericalGaussian(px, py, pz, 18.6f, -133.8f, 0.9f, 1.0f, 0f, 0.12f)
                val elysium = sphericalGaussian(px, py, pz, 25.0f, 147.2f, 5.2f, 5.8f, 0f, 0.26f)
                val montes =
                    sphericalGaussian(px, py, pz, 11.8f, -104.1f, 3.0f, 3.0f, 0f, 0.24f) +
                    sphericalGaussian(px, py, pz, 1.5f, -112.9f, 3.0f, 3.0f, 0f, 0.24f) +
                    sphericalGaussian(px, py, pz, -8.3f, -120.1f, 3.0f, 3.0f, 0f, 0.24f)

                // Valles Marineris giant east-west chasm + Candor/Coprates branching
                val valles = max(
                    sphericalGaussian(px, py, pz, -13.9f, -62f, 1.9f, 24f, -6f, 0.48f),
                    sphericalGaussian(px, py, pz, -8.5f, -72f, 2.2f, 9f, 14f, 0.32f)
                )

                // Hellas, Argyre & Isidis basins
                val hellas = sphericalGaussian(px, py, pz, -42.4f, 70.5f, 15f, 20f, 0f, 0.38f)
                val argyre = sphericalGaussian(px, py, pz, -49.7f, -43.9f, 8f, 11f, 0f, 0.28f)
                val isidis = sphericalGaussian(px, py, pz, 12.9f, 87.0f, 7.5f, 9.0f, 0f, 0.22f)

                val highlandMask = smoothstep(-0.08f, 0.26f, dichotomy)
                var craterElev = 0f
                for (c in 0 until mCount) {
                    val cv = mVec[c]
                    val dotC = (px * cv[0] + py * cv[1] + pz * cv[2]).coerceIn(-1f, 1f)
                    if (dotC < 0.94f) continue
                    val d = acos(dotC) / mRad[c]
                    if (d < 1.35f) {
                        val bowl = -0.26f * (1f - smoothstep(0.22f, 0.90f, d))
                        val rim = 0.24f * exp(-((d - 0.95f) * 6.8f).let { it * it })
                        craterElev += (bowl + rim) * (0.28f + 0.72f * highlandMask)
                    }
                }

                val terrainNoise = fbm3D(px * 4.5f, py * 4.5f, pz * 4.5f, 4, 2143) * 0.14f
                val ridges = ridged3D(px * 11f, py * 11f, pz * 11f, 3, 2179) * 0.17f

                val elev = (0.34f + dichotomy + tharsis + olympus + elysium + montes - valles - hellas - argyre - isidis + terrainNoise + ridges * 0.5f + craterElev * 0.55f)
                    .coerceIn(0.02f, 0.99f)

                var basalt = 0f
                for (db in darkBasalt) {
                    val warp = fbm3D(px * 5.2f, py * 5.2f, pz * 5.2f, 3, 2203) * 0.08f
                    basalt = max(basalt, sphericalGaussian(px + warp, py, pz - warp, db.lat, db.lon, db.rLat, db.rLon, db.rot, db.w))
                }
                val windStreaks = fbm3D(px * 13f + 2f, py * 20f, pz * 13f, 3, 2243) * 0.14f
                // Bright dust in Arabia/Tharsis, dark exposed basalt in Syrtis/Acidalia/Valles floor
                val albedoBright = (0.76f - basalt * 0.62f - valles * 0.36f + windStreaks).coerceIn(0.05f, 0.98f)
                val scarpDetail = (ridges + valles * 0.8f + olympus * 0.7f + abs(craterElev) * 0.4f).coerceIn(0f, 1f)
                val grain = (0.5f + 0.5f * fbm3D(px * 28f, py * 28f, pz * 28f, 3, 2287)).coerceIn(0f, 1f)

                rgba[ptr++] = toByte(elev)
                rgba[ptr++] = toByte(albedoBright)
                rgba[ptr++] = toByte(scarpDetail)
                rgba[ptr++] = toByte(grain)
            }
        }
        return rgba
    }

    /**
     * Generates a 2048x1024 equirectangular Lunar nearside/farside maria & crater map:
     * R = lunar elevation (low basalt maria basins vs tall cratered highlands)
     * G = maria vs highland albedo (0 = dark basaltic maria, 1 = bright anorthositic highlands & ejecta)
     * B = ray-crater ejecta brightness (Tycho, Copernicus, Kepler, Aristarchus, Proclus)
     * A = fine crater/regolith grain
     */
    fun bakeMoonMariaTopo(width: Int = 2048, height: Int = 1024): ByteArray {
        val rgba = ByteArray(width * height * 4)
        var ptr = 0

        data class LunarMare(val lat: Float, val lon: Float, val rLat: Float, val rLon: Float, val rot: Float, val depth: Float)

        val maria = listOf(
            LunarMare(18f, -54f, 24f, 24f, -15f, 0.90f),     // Oceanus Procellarum
            LunarMare(-6f, -38f, 16f, 18f, 10f, 0.78f),      // Procellarum south / Cognitum
            LunarMare(33f, -16f, 17f, 19f, 0f, 0.95f),       // Mare Imbrium
            LunarMare(28f, 17.5f, 12f, 13f, 0f, 0.90f),      // Mare Serenitatis
            LunarMare(8.5f, 31.4f, 13f, 16f, -8f, 0.92f),    // Mare Tranquillitatis
            LunarMare(17f, 59.1f, 8.5f, 9.5f, 12f, 0.94f),   // Mare Crisium
            LunarMare(-7.8f, 51.3f, 11f, 10f, 0f, 0.84f),    // Mare Fecunditatis
            LunarMare(-15.2f, 35.5f, 7.5f, 8f, 0f, 0.82f),   // Mare Nectaris
            LunarMare(-21.3f, -16.6f, 11f, 12f, 0f, 0.80f),  // Mare Nubium
            LunarMare(-24.4f, -38.6f, 8.5f, 9f, 0f, 0.84f),  // Mare Humorum
            LunarMare(44f, 44f, 12f, 28f, 0f, 0.65f),        // Mare Frigoris
            LunarMare(13.5f, 3.6f, 5.2f, 6.0f, 0f, 0.76f),   // Mare Vaporum
            LunarMare(-19.4f, -92.8f, 8.5f, 8.5f, 0f, 0.88f),// Mare Orientale inner ring
            LunarMare(27.3f, 147.9f, 6.0f, 6.5f, 0f, 0.82f), // Mare Moscoviense
            LunarMare(-53f, -169f, 24f, 32f, 0f, 0.42f)      // South Pole-Aitken Basin
        )

        val rayCraters = listOf(
            Triple(-43.3f, -11.4f, 1.0f), // Tycho
            Triple(9.6f, -20.1f, 0.90f),  // Copernicus
            Triple(8.1f, -38.0f, 0.66f),  // Kepler
            Triple(23.7f, -47.4f, 0.74f), // Aristarchus
            Triple(16.1f, 46.9f, 0.56f)   // Proclus
        )

        // Deterministic multi-scale crater centers on unit sphere
        val cCount = 170
        val cVec = Array(cCount) { idx ->
            val u = hash3(idx, 1, 7, 3001)
            val v = hash3(idx, 2, 11, 3011)
            val lat = (Math.asin((u * 2f - 1f).toDouble()) * 180.0 / PI).toFloat()
            val lon = v * 360f - 180f
            sphereVecFromLatLon(lat, lon)
        }
        val cRad = FloatArray(cCount) { idx -> 0.022f + hash3(idx, 5, 17, 3023).pow(2.2f) * 0.13f }

        for (y in 0 until height) {
            val latDeg = 90f - ((y + 0.5f) / height) * 180f
            val latRad = (latDeg * PI / 180.0).toFloat()
            val cosLat = cos(latRad)
            val sinLat = sin(latRad)

            for (x in 0 until width) {
                val lonDeg = ((x + 0.5f) / width) * 360f - 180f
                val lonRad = (lonDeg * PI / 180.0).toFloat()
                val px = cosLat * cos(lonRad)
                val py = sinLat
                val pz = -cosLat * sin(lonRad)

                val wNoise = fbm3D(px * 4.4f, py * 4.4f, pz * 4.4f, 3, 3109) * 0.07f
                var mareMask = 0f
                for (m in maria) {
                    mareMask = max(mareMask, sphericalGaussian(px + wNoise, py, pz - wNoise, m.lat, m.lon, m.rLat, m.rLon, m.rot, m.depth))
                }
                mareMask = smoothstep(0.24f, 0.62f, mareMask)

                var craterElev = 0f
                for (c in 0 until cCount) {
                    val cv = cVec[c]
                    val dotC = (px * cv[0] + py * cv[1] + pz * cv[2]).coerceIn(-1f, 1f)
                    if (dotC < 0.91f) continue
                    val d = acos(dotC) / cRad[c]
                    if (d < 1.38f) {
                        val bowl = -0.35f * (1f - smoothstep(0.20f, 0.90f, d))
                        val rim = 0.32f * exp(-((d - 0.95f) * 6.8f).let { it * it })
                        val peak = if (cRad[c] > 0.075f) 0.14f * exp(-(d * 9f).let { it * it }) else 0f
                        craterElev += (bowl + rim + peak) * (1f - mareMask * 0.68f)
                    }
                }

                var rays = 0f
                for ((cLat, cLon, strength) in rayCraters) {
                    val cv = sphereVecFromLatLon(cLat, cLon)
                    val dotC = (px * cv[0] + py * cv[1] + pz * cv[2]).coerceIn(-1f, 1f)
                    if (dotC > 0.65f) {
                        val angDist = acos(dotC)
                        val dirX = px - cv[0] * dotC
                        val dirY = py - cv[1] * dotC
                        val dirZ = pz - cv[2] * dotC
                        val dirLen = sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ).coerceAtLeast(1e-5f)
                        val streak = 0.5f + 0.5f * noise3D(dirX / dirLen * 13f, dirY / dirLen * 13f, dirZ / dirLen * 13f, 3203)
                        val centralGlow = exp(-angDist * 28f)
                        val rayReach = exp(-angDist * 5.6f) * smoothstep(0.45f, 0.90f, streak)
                        rays = max(rays, (centralGlow + rayReach * 0.80f) * strength)
                    }
                }

                val highlandMacro = fbm3D(px * 5.2f, py * 5.2f, pz * 5.2f, 4, 3251) * 0.16f
                val elev = (0.58f - mareMask * 0.34f + highlandMacro * (1f - mareMask * 0.6f) + craterElev)
                    .coerceIn(0.02f, 0.99f)
                val albedo = (0.80f - mareMask * 0.54f + rays * 0.34f + highlandMacro * 0.25f)
                    .coerceIn(0.12f, 0.99f)
                val grain = (0.5f + 0.5f * fbm3D(px * 30f, py * 30f, pz * 30f, 3, 3307)).coerceIn(0f, 1f)

                rgba[ptr++] = toByte(elev)
                rgba[ptr++] = toByte(albedo)
                rgba[ptr++] = toByte(rays.coerceIn(0f, 1f))
                rgba[ptr++] = toByte(grain)
            }
        }
        return rgba
    }

    fun writeAllAssetsToDir(assetsRoot: File) {
        val texDir = File(assetsRoot, "textures").apply { mkdirs() }
        val lutDir = File(assetsRoot, "luts").apply { mkdirs() }

        fun saveKtx(name: String, w: Int, h: Int, rgba: ByteArray) {
            FileOutputStream(File(texDir, name)).buffered().use { out ->
                Etc2KtxCodec.writeKtxEtc2Rgba8(out, w, h, rgba, generateMipmaps = true)
            }
        }

        fun saveLut(name: String, lut: LookupTableGenerator.LutData) {
            FileOutputStream(File(lutDir, name)).buffered().use { out ->
                LookupTableGenerator.writeLut(out, lut.width, lut.height, lut.format, lut.rawBytes)
            }
        }

        saveKtx("galaxy_spiral_dust.ktx", 1024, 1024, bakeGalaxySpiralDust(1024))
        saveKtx("galaxy_elliptical_irregular.ktx", 512, 512, bakeGalaxyEllipticalIrregular(512))
        saveKtx("nebula_filaments.ktx", 1024, 1024, bakeNebulaFilaments(1024))
        saveKtx("planet_detail_noise.ktx", 1024, 1024, bakePlanetDetailNoise(1024))
        saveKtx("planet_clouds.ktx", 1024, 1024, bakePlanetClouds(1024))
        saveKtx("planet_rings.ktx", 1024, 128, bakePlanetRings(1024, 128))
        saveKtx("star_corona_psf.ktx", 512, 512, bakeStarCoronaPsf(512))
        saveKtx("earth_geophy_map.ktx", 2048, 1024, bakeEarthGeophyMap(2048, 1024))
        saveKtx("mars_albedo_topo.ktx", 2048, 1024, bakeMarsAlbedoTopo(2048, 1024))
        saveKtx("moon_maria_topo.ktx", 2048, 1024, bakeMoonMariaTopo(2048, 1024))

        saveLut("blackhole_lensing.bin", LookupTableGenerator.generateBlackHoleLensingLut())
        saveLut("atmo_optical_depth.bin", LookupTableGenerator.generateAtmosphereOpticalLut())
        saveLut("planet_biome_lut.bin", LookupTableGenerator.generateBiomeAtlasLut())
    }
}
