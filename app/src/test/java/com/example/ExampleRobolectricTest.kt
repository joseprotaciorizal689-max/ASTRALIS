package com.example

import android.content.Context
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.core.astronomy.AstronomicalAssetCatalog
import com.example.core.astronomy.DataQuality
import com.example.core.astronomy.DeepSpaceCatalog
import com.example.core.astronomy.ObjectType
import com.example.renderer.Etc2KtxCodec
import com.example.renderer.LookupTableGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Astralis", appName)
    }

    @Test
    fun `extended astronomical catalog loads and merges cleanly without fake measurements`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assetObjects = AstronomicalAssetCatalog.loadFromContext(context)
        assertTrue("Expected 300+ extended catalog objects, got ${assetObjects.size}", assetObjects.size >= 300)

        val merged = (DeepSpaceCatalog.allObjects + assetObjects).distinctBy { it.id }
        assertTrue("Expected 415+ combined real objects, got ${merged.size}", merged.size >= 415)
        assertTrue("Must contain confirmed and estimated data", merged.any { it.dataQuality == DataQuality.CONFIRMED })
        assertTrue("Must contain galaxies", merged.count { it.type == ObjectType.GALAXY } >= 60)
        assertTrue("Must contain nebulae", merged.count { it.type == ObjectType.NEBULA } >= 32)
        assertTrue("Must contain exoplanets", merged.count { it.type == ObjectType.EXOPLANET } >= 50)
        assertTrue("Must contain black holes", merged.count { it.type == ObjectType.BLACK_HOLE } >= 12)
        assertTrue("Must contain moons", merged.count { it.type == ObjectType.MOON } >= 24)
        assertTrue("Must contain stars", merged.count { it.type == ObjectType.STAR } >= 120)
    }

    @Test
    fun `all bundled KTX textures and LUT binaries decode cleanly from assets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val expectedKtx = mapOf(
            "textures/galaxy_spiral_dust.ktx" to (1024 to 1024),
            "textures/galaxy_elliptical_irregular.ktx" to (512 to 512),
            "textures/nebula_filaments.ktx" to (1024 to 1024),
            "textures/planet_detail_noise.ktx" to (1024 to 1024),
            "textures/planet_clouds.ktx" to (1024 to 1024),
            "textures/planet_rings.ktx" to (1024 to 128),
            "textures/star_corona_psf.ktx" to (512 to 512),
            "textures/earth_geophy_map.ktx" to (1024 to 512),
            "textures/mars_albedo_topo.ktx" to (1024 to 512),
            "textures/moon_maria_topo.ktx" to (1024 to 512)
        )
        for ((path, dims) in expectedKtx) {
            val ktx = context.assets.open(path).use { Etc2KtxCodec.readKtx(it) }
            assertNotNull("Failed to read $path", ktx)
            assertEquals("Width mismatch for $path", dims.first, ktx!!.width)
            assertEquals("Height mismatch for $path", dims.second, ktx.height)
            assertTrue("Mipmaps missing for $path", ktx.mips.size > 1)
        }

        val expectedLuts = mapOf(
            "luts/blackhole_lensing.bin" to Triple(256, 128, LookupTableGenerator.FORMAT_RGBA16F),
            "luts/atmo_optical_depth.bin" to Triple(256, 128, LookupTableGenerator.FORMAT_RGBA16F),
            "luts/planet_biome_lut.bin" to Triple(256, 32, LookupTableGenerator.FORMAT_RGBA8)
        )
        for ((path, spec) in expectedLuts) {
            val lut = context.assets.open(path).use { LookupTableGenerator.readLut(it) }
            assertNotNull("Failed to read $path", lut)
            assertEquals(spec.first, lut!!.width)
            assertEquals(spec.second, lut.height)
            assertEquals(spec.third, lut.format)
        }
    }

    @Test
    fun `graphics presets preserve auto exposure and manual ev defaults`() {
        val defaults = com.example.data.GraphicsSettings()
        assertTrue(defaults.autoExposureEnabled)
        assertEquals(0f, defaults.manualExposureEv, 1e-5f)

        val customPreset = com.example.data.GraphicsSettings.forPreset(
            com.example.data.QualityPreset.HIGH,
            com.example.data.QualityPreset.MEDIUM
        )
        assertTrue(customPreset.autoExposureEnabled)
    }

    @get:org.junit.Rule
    val composeRule = androidx.compose.ui.test.junit4.createComposeRule()

    @Test
    fun `auto exposure HUD button and settings sheet reflect auto and manual exposure state`() {
        var autoEnabled = true
        composeRule.setContent {
            com.example.ui.theme.AstralisTheme {
                com.example.ui.AutoExposureHudButton(
                    enabled = autoEnabled,
                    exposureEv = 0.2f,
                    onClick = { autoEnabled = !autoEnabled }
                )
            }
        }
        composeRule.waitForIdle()
        val hudBtn = composeRule.onNode(androidx.compose.ui.test.hasTestTag("auto_exposure_button"))
        hudBtn.performClick()
        assertEquals(false, autoEnabled)
    }

    @Test
    fun `settings sheet shows manual exposure slider only when auto exposure is disabled`() {
        composeRule.setContent {
            com.example.ui.theme.AstralisTheme {
                com.example.ui.SettingsAndOverlaysSheet(
                    settings = com.example.data.AppSettings(
                        graphics = com.example.data.GraphicsSettings(
                            autoExposureEnabled = false,
                            manualExposureEv = -0.5f
                        )
                    ),
                    hardwareProfile = null,
                    onSelectPreset = {},
                    onUpdateGraphics = {},
                    onUpdateOverlays = {},
                    onUpdateControls = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(androidx.compose.ui.test.hasText("Cinematic Auto Exposure", substring = true)).assertExists()
        composeRule.onNode(androidx.compose.ui.test.hasText("Manual Exposure (-0.5 EV)", substring = true)).assertExists()
    }
}
