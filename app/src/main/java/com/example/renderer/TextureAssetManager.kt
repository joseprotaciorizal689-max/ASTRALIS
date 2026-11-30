package com.example.renderer

import android.content.Context
import android.opengl.GLES30
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

/**
 * Manages GPU capability detection (ASTC, half-float FBOs, anisotropic filtering), asynchronous
 * off-thread asset decoding, and progressive GLES 3.0 upload of mipmapped ETC2 KTX textures +
 * precomputed RGBA16F/RGBA8 lookup tables from `assets/` without stalling Frame 1.
 */
class TextureAssetManager(private val context: Context) {

    var supportsAstc: Boolean = false
        private set
    var supportsHalfFloatFbo: Boolean = false
        private set
    var supportsAnisotropic: Boolean = false
        private set
    private var maxAnisotropy: Float = 1f

    // KTX ETC2 compressed textures
    var galaxySpiralTex: Int = 0
        private set
    var galaxyEllipticalTex: Int = 0
        private set
    var nebulaFilamentsTex: Int = 0
        private set
    var planetDetailTex: Int = 0
        private set
    var planetCloudsTex: Int = 0
        private set
    var planetRingsTex: Int = 0
        private set
    var starCoronaPsfTex: Int = 0
        private set
    var earthGeophyTex: Int = 0
        private set
    var marsAlbedoTex: Int = 0
        private set
    var moonMariaTex: Int = 0
        private set

    // Scientific Lookup Tables (LUTs)
    var blackHoleLensingLutTex: Int = 0
        private set
    var atmoOpticalDepthLutTex: Int = 0
        private set
    var planetBiomeLutTex: Int = 0
        private set

    private enum class TargetSlot {
        PLANET_BIOME_LUT,
        ATMO_OPTICAL_LUT,
        EARTH_GEOPHY,
        PLANET_CLOUDS,
        PLANET_DETAIL,
        STAR_CORONA_PSF,
        MARS_ALBEDO,
        MOON_MARIA,
        PLANET_RINGS,
        BLACKHOLE_LENSING_LUT,
        GALAXY_SPIRAL,
        GALAXY_ELLIPTICAL,
        NEBULA_FILAMENTS
    }

    private sealed class DecodedAsset(val slot: TargetSlot) {
        class Ktx(
            slot: TargetSlot,
            val data: Etc2KtxCodec.KtxTextureData,
            val repeatS: Boolean,
            val repeatT: Boolean
        ) : DecodedAsset(slot)

        class Lut(
            slot: TargetSlot,
            val data: LookupTableGenerator.LutData
        ) : DecodedAsset(slot)
    }

    private val pendingUploads = ConcurrentLinkedQueue<DecodedAsset>()
    private val preloadStarted = AtomicBoolean(false)

    @Volatile
    private var preloadGeneration = 0

    fun preloadAsync() {
        if (!preloadStarted.compareAndSet(false, true)) return
        val gen = preloadGeneration
        Thread {
            // Ordered by Frame-1 / Earth-view priority first, deep-space secondary assets after
            val ktxSpecs = listOf(
                Triple(TargetSlot.EARTH_GEOPHY, "textures/earth_geophy_map.ktx", true to false),
                Triple(TargetSlot.PLANET_CLOUDS, "textures/planet_clouds.ktx", true to true),
                Triple(TargetSlot.PLANET_DETAIL, "textures/planet_detail_noise.ktx", true to true),
                Triple(TargetSlot.STAR_CORONA_PSF, "textures/star_corona_psf.ktx", false to false),
                Triple(TargetSlot.MARS_ALBEDO, "textures/mars_albedo_topo.ktx", true to false),
                Triple(TargetSlot.MOON_MARIA, "textures/moon_maria_topo.ktx", true to false),
                Triple(TargetSlot.PLANET_RINGS, "textures/planet_rings.ktx", false to false),
                Triple(TargetSlot.GALAXY_SPIRAL, "textures/galaxy_spiral_dust.ktx", false to false),
                Triple(TargetSlot.GALAXY_ELLIPTICAL, "textures/galaxy_elliptical_irregular.ktx", false to false),
                Triple(TargetSlot.NEBULA_FILAMENTS, "textures/nebula_filaments.ktx", true to true)
            )
            val lutSpecs = listOf(
                TargetSlot.ATMO_OPTICAL_LUT to "luts/atmo_optical_depth.bin",
                TargetSlot.BLACKHOLE_LENSING_LUT to "luts/blackhole_lensing.bin"
            )

            for ((slot, path) in lutSpecs) {
                if (gen != preloadGeneration) return@Thread
                while (gen == preloadGeneration && pendingUploads.size >= 3) {
                    Thread.sleep(15)
                }
                val lut = runCatching {
                    context.assets.open(path).use { LookupTableGenerator.readLut(it) }
                }.getOrNull()
                if (lut != null && gen == preloadGeneration) {
                    pendingUploads.add(DecodedAsset.Lut(slot, lut))
                } else if (lut == null) {
                    Log.w("AstralisGL", "Missing or invalid LUT asset: $path")
                }
            }

            for ((slot, path, wraps) in ktxSpecs) {
                if (gen != preloadGeneration) return@Thread
                while (gen == preloadGeneration && pendingUploads.size >= 3) {
                    Thread.sleep(15)
                }
                val ktx = runCatching {
                    context.assets.open(path).use { Etc2KtxCodec.readKtx(it) }
                }.getOrNull()
                if (ktx != null && ktx.mips.isNotEmpty() && gen == preloadGeneration) {
                    pendingUploads.add(DecodedAsset.Ktx(slot, ktx, wraps.first, wraps.second))
                } else if (ktx == null) {
                    Log.w("AstralisGL", "Missing or invalid KTX asset: $path")
                }
            }
        }.apply {
            name = "AstralisAssetPreload"
            priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
            isDaemon = true
            start()
        }
    }

    /**
     * Fast GL initialization for Frame 1: detects GPU extensions and uploads the tiny 33 KB biome LUT
     * without starting background asset I/O until Frame 2 so Frame 1 clears SurfaceSyncGroup immediately.
     */
    fun initCoreSync() {
        release()
        pendingUploads.clear()
        preloadGeneration++
        preloadStarted.set(false)
        detectGpuCapabilities()
        planetBiomeLutTex = loadLutTexture("luts/planet_biome_lut.bin")
    }

    /**
     * Uploads up to [maxCount] pre-decoded assets per frame on GLThread.
     */
    fun uploadNextPending(maxCount: Int = 2) {
        var uploaded = 0
        while (uploaded < maxCount) {
            val next = pendingUploads.poll() ?: break
            val texId = when (next) {
                is DecodedAsset.Ktx -> uploadKtxData(next.data, next.repeatS, next.repeatT)
                is DecodedAsset.Lut -> uploadLutData(next.data)
            }
            assignSlot(next.slot, texId)
            uploaded++
        }
    }

    fun initAndUpload() {
        release()
        pendingUploads.clear()
        preloadGeneration++
        preloadStarted.set(false)
        detectGpuCapabilities()

        galaxySpiralTex = loadKtxTexture("textures/galaxy_spiral_dust.ktx", repeatS = false, repeatT = false)
        galaxyEllipticalTex = loadKtxTexture("textures/galaxy_elliptical_irregular.ktx", repeatS = false, repeatT = false)
        nebulaFilamentsTex = loadKtxTexture("textures/nebula_filaments.ktx", repeatS = true, repeatT = true)
        planetDetailTex = loadKtxTexture("textures/planet_detail_noise.ktx", repeatS = true, repeatT = true)
        planetCloudsTex = loadKtxTexture("textures/planet_clouds.ktx", repeatS = true, repeatT = true)
        planetRingsTex = loadKtxTexture("textures/planet_rings.ktx", repeatS = false, repeatT = false)
        starCoronaPsfTex = loadKtxTexture("textures/star_corona_psf.ktx", repeatS = false, repeatT = false)
        earthGeophyTex = loadKtxTexture("textures/earth_geophy_map.ktx", repeatS = true, repeatT = false)
        marsAlbedoTex = loadKtxTexture("textures/mars_albedo_topo.ktx", repeatS = true, repeatT = false)
        moonMariaTex = loadKtxTexture("textures/moon_maria_topo.ktx", repeatS = true, repeatT = false)

        blackHoleLensingLutTex = loadLutTexture("luts/blackhole_lensing.bin")
        atmoOpticalDepthLutTex = loadLutTexture("luts/atmo_optical_depth.bin")
        planetBiomeLutTex = loadLutTexture("luts/planet_biome_lut.bin")
    }

    private fun assignSlot(slot: TargetSlot, texId: Int) {
        when (slot) {
            TargetSlot.PLANET_BIOME_LUT -> planetBiomeLutTex = texId
            TargetSlot.ATMO_OPTICAL_LUT -> atmoOpticalDepthLutTex = texId
            TargetSlot.EARTH_GEOPHY -> earthGeophyTex = texId
            TargetSlot.PLANET_CLOUDS -> planetCloudsTex = texId
            TargetSlot.PLANET_DETAIL -> planetDetailTex = texId
            TargetSlot.STAR_CORONA_PSF -> starCoronaPsfTex = texId
            TargetSlot.MARS_ALBEDO -> marsAlbedoTex = texId
            TargetSlot.MOON_MARIA -> moonMariaTex = texId
            TargetSlot.PLANET_RINGS -> planetRingsTex = texId
            TargetSlot.BLACKHOLE_LENSING_LUT -> blackHoleLensingLutTex = texId
            TargetSlot.GALAXY_SPIRAL -> galaxySpiralTex = texId
            TargetSlot.GALAXY_ELLIPTICAL -> galaxyEllipticalTex = texId
            TargetSlot.NEBULA_FILAMENTS -> nebulaFilamentsTex = texId
        }
    }

    private fun detectGpuCapabilities() {
        val ext = GLES30.glGetString(GLES30.GL_EXTENSIONS) ?: ""
        supportsAstc = ext.contains("GL_KHR_texture_compression_astc_ldr", ignoreCase = true)
        supportsHalfFloatFbo = ext.contains("GL_EXT_color_buffer_half_float", ignoreCase = true) ||
            ext.contains("GL_EXT_color_buffer_float", ignoreCase = true)
        supportsAnisotropic = ext.contains("GL_EXT_texture_filter_anisotropic", ignoreCase = true)
        if (supportsAnisotropic) {
            val out = FloatArray(1)
            GLES30.glGetFloatv(GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT, out, 0)
            maxAnisotropy = out[0].coerceIn(1f, 8f)
        } else {
            maxAnisotropy = 1f
        }
        Log.i(
            "AstralisGL",
            "GPU Caps -> ETC2=true, ASTC=$supportsAstc, HalfFloatFBO=$supportsHalfFloatFbo, Aniso=$maxAnisotropy"
        )
    }

    private fun loadKtxTexture(assetPath: String, repeatS: Boolean, repeatT: Boolean): Int {
        val ktx = runCatching {
            context.assets.open(assetPath).use { Etc2KtxCodec.readKtx(it) }
        }.getOrNull()
        if (ktx == null || ktx.mips.isEmpty()) {
            Log.w("AstralisGL", "Missing or invalid KTX asset: $assetPath")
            return 0
        }
        return uploadKtxData(ktx, repeatS, repeatT)
    }

    private fun uploadKtxData(
        ktx: Etc2KtxCodec.KtxTextureData,
        repeatS: Boolean,
        repeatT: Boolean
    ): Int {
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) {
            // Clear stale errors
        }
        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        val texId = texIds[0]
        if (texId == 0) return 0
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)

        val wrapS = if (repeatS) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
        val wrapT = if (repeatT) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrapS)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrapT)
        GLES30.glTexParameteri(
            GLES30.GL_TEXTURE_2D,
            GLES30.GL_TEXTURE_MIN_FILTER,
            if (ktx.mips.size > 1) GLES30.GL_LINEAR_MIPMAP_LINEAR else GLES30.GL_LINEAR
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_BASE_LEVEL, 0)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAX_LEVEL, ktx.mips.size - 1)
        if (supportsAnisotropic && maxAnisotropy > 1.0f) {
            GLES30.glTexParameterf(GLES30.GL_TEXTURE_2D, GL_TEXTURE_MAX_ANISOTROPY_EXT, min(4f, maxAnisotropy))
        }

        for ((level, mip) in ktx.mips.withIndex()) {
            val buf = ByteBuffer.allocateDirect(mip.data.size).order(ByteOrder.nativeOrder())
            buf.put(mip.data).position(0)
            GLES30.glCompressedTexImage2D(
                GLES30.GL_TEXTURE_2D,
                level,
                ktx.glInternalFormat,
                mip.width,
                mip.height,
                0,
                mip.data.size,
                buf
            )
            val err = GLES30.glGetError()
            if (err != GLES30.GL_NO_ERROR) {
                Log.w("AstralisGL", "KTX upload failed at mip $level: 0x${err.toString(16)}")
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
                GLES30.glDeleteTextures(1, intArrayOf(texId), 0)
                return 0
            }
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return texId
    }

    private fun loadLutTexture(assetPath: String): Int {
        val lut = runCatching {
            context.assets.open(assetPath).use { LookupTableGenerator.readLut(it) }
        }.getOrNull()
        if (lut == null) {
            Log.w("AstralisGL", "Missing or invalid LUT asset: $assetPath")
            return 0
        }
        return uploadLutData(lut)
    }

    private fun uploadLutData(lut: LookupTableGenerator.LutData): Int {
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) {
            // Clear stale errors
        }
        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        val texId = texIds[0]
        if (texId == 0) return 0
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)

        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)

        val buf = ByteBuffer.allocateDirect(lut.rawBytes.size).order(ByteOrder.nativeOrder())
        buf.put(lut.rawBytes).position(0)

        if (lut.format == LookupTableGenerator.FORMAT_RGBA16F) {
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D,
                0,
                GLES30.GL_RGBA16F,
                lut.width,
                lut.height,
                0,
                GLES30.GL_RGBA,
                GLES30.GL_HALF_FLOAT,
                buf
            )
        } else {
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D,
                0,
                GLES30.GL_RGBA8,
                lut.width,
                lut.height,
                0,
                GLES30.GL_RGBA,
                GLES30.GL_UNSIGNED_BYTE,
                buf
            )
        }
        val err = GLES30.glGetError()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        if (err != GLES30.GL_NO_ERROR) {
            Log.w("AstralisGL", "LUT upload failed (${lut.width}x${lut.height} fmt=${lut.format}): 0x${err.toString(16)}")
            GLES30.glDeleteTextures(1, intArrayOf(texId), 0)
            return 0
        }
        return texId
    }

    fun release() {
        val ids = intArrayOf(
            galaxySpiralTex,
            galaxyEllipticalTex,
            nebulaFilamentsTex,
            planetDetailTex,
            planetCloudsTex,
            planetRingsTex,
            starCoronaPsfTex,
            earthGeophyTex,
            marsAlbedoTex,
            moonMariaTex,
            blackHoleLensingLutTex,
            atmoOpticalDepthLutTex,
            planetBiomeLutTex
        ).filter { it != 0 }.toIntArray()
        if (ids.isNotEmpty()) {
            GLES30.glDeleteTextures(ids.size, ids, 0)
        }
        galaxySpiralTex = 0
        galaxyEllipticalTex = 0
        nebulaFilamentsTex = 0
        planetDetailTex = 0
        planetCloudsTex = 0
        planetRingsTex = 0
        starCoronaPsfTex = 0
        earthGeophyTex = 0
        marsAlbedoTex = 0
        moonMariaTex = 0
        blackHoleLensingLutTex = 0
        atmoOpticalDepthLutTex = 0
        planetBiomeLutTex = 0
    }

    companion object {
        private const val GL_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FE
        private const val GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FF
    }
}
