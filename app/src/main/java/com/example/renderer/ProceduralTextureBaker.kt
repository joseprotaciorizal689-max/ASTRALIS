package com.example.renderer

import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.abs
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

        saveLut("blackhole_lensing.bin", LookupTableGenerator.generateBlackHoleLensingLut())
        saveLut("atmo_optical_depth.bin", LookupTableGenerator.generateAtmosphereOpticalLut())
        saveLut("planet_biome_lut.bin", LookupTableGenerator.generateBiomeAtlasLut())
    }
}
