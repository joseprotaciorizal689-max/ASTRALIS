package com.example

import com.example.core.astronomy.DataQuality
import com.example.core.astronomy.DeepSpaceCatalog
import com.example.core.astronomy.OrbitalMechanics
import com.example.core.astronomy.ProceduralUniverseGenerator
import com.example.core.astronomy.SolarSystemCatalog
import com.example.core.math.CosmicConstants
import com.example.core.math.CosmicCoord
import com.example.core.math.Vec3d
import com.example.simulation.CameraMode
import com.example.simulation.FastTravelController
import com.example.simulation.UniverseCamera
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AstralisCoreUnitTest {

    @Test
    fun cosmicCoord_preservesSubMeterPrecisionAtIntergalacticDistances() {
        val andromedaCenter = CosmicCoord.fromEquatorialLy(10.6847, 41.2687, 2_537_000.0)
        val probeA = andromedaCenter.offsetByKm(Vec3d(6371.0, 0.0, 0.0))
        val probeB = andromedaCenter.offsetByKm(Vec3d(6371.001, 0.0, 0.0)) // 1 meter apart!

        val distKm = probeA.distanceKmTo(probeB)
        assertEquals(0.001, distKm, 1e-6)
    }

    @Test
    fun keplerSolver_producesAccurateSolarSystemDistances() {
        val lookup = SolarSystemCatalog.objects.associateBy { it.id }
        val earth = lookup["sol_earth"]!!
        val moon = lookup["sol_moon"]!!
        val sun = lookup["sol_sun"]!!

        val j2000 = 9000.0
        val earthPos = OrbitalMechanics.resolveWorldCoord(earth, lookup, j2000)
        val moonPos = OrbitalMechanics.resolveWorldCoord(moon, lookup, j2000)
        val sunPos = OrbitalMechanics.resolveWorldCoord(sun, lookup, j2000)

        val earthSunAu = earthPos.distanceKmTo(sunPos) / CosmicConstants.KM_PER_AU
        val moonEarthKm = moonPos.distanceKmTo(earthPos)

        assertTrue("Earth-Sun distance ($earthSunAu AU) should be ~0.98..1.02 AU", earthSunAu in 0.98..1.02)
        assertTrue("Moon-Earth distance ($moonEarthKm km) should be ~356k..407k km", moonEarthKm in 355_000.0..408_000.0)
    }

    @Test
    fun proceduralGenerator_isDeterministicAndExplicitlyTagged() {
        val center = Vec3d(120.0, -40.0, 85.0)
        val run1 = ProceduralUniverseGenerator.generateStarsAround(center)
        val run2 = ProceduralUniverseGenerator.generateStarsAround(center)

        assertTrue(run1.isNotEmpty())
        assertEquals(run1.size, run2.size)
        assertEquals(run1.first().id, run2.first().id)
        assertEquals(run1.first().baseCoord, run2.first().baseCoord)
        assertTrue(run1.all { it.isProcedural && it.dataQuality == DataQuality.PROCEDURAL })

        val sys1 = ProceduralUniverseGenerator.generatePlanetarySystem(run1.first())
        val sys2 = ProceduralUniverseGenerator.generatePlanetarySystem(run1.first())
        assertEquals(sys1.map { it.name }, sys2.map { it.name })
        assertTrue(sys1.all { it.isProcedural })
    }

    @Test
    fun cameraAndFastTravel_transitionSmoothlyFromEarthToAndromeda() {
        val lookup = DeepSpaceCatalog.allObjects.associateBy { it.id }
        val earth = lookup["sol_earth"]!!
        val sun = lookup["sol_sun"]!!
        val andromeda = lookup["gal_andromeda"]!!

        val camera = UniverseCamera()
        val earthCoord = OrbitalMechanics.resolveWorldCoord(earth, lookup, 0.0)
        val sunCoord = OrbitalMechanics.resolveWorldCoord(sun, lookup, 0.0)
        camera.initializeAtEarth(earthCoord, sunCoord)

        assertEquals(CameraMode.ORBIT, camera.mode)
        assertTrue(abs(camera.coord.distanceKmTo(earthCoord) - camera.orbitDistanceKm) < 1.0)

        val ft = FastTravelController()
        ft.beginTravel(camera, andromeda, andromeda.baseCoord)
        assertTrue(ft.isActive)
        assertEquals(CameraMode.FAST_TRAVEL, camera.mode)

        // Advance simulation steps until arrival
        var arrived = false
        for (i in 0 until 400) {
            val state = ft.update(0.02, camera, andromeda.baseCoord)
            if (!state.isActive) {
                arrived = true
                break
            }
        }
        assertTrue("Fast travel should complete within 8s", arrived)
        assertFalse(ft.isActive)
        assertEquals(CameraMode.ORBIT, camera.mode)
        assertEquals(andromeda.id, camera.focusObjectId)
    }

    @Test
    fun landOnObject_placesCameraAtLowSunlitHorizonInFreeFlight() {
        val lookup = SolarSystemCatalog.objects.associateBy { it.id }
        val earth = lookup["sol_earth"]!!
        val sun = lookup["sol_sun"]!!
        val earthCoord = OrbitalMechanics.resolveWorldCoord(earth, lookup, 0.0)
        val sunCoord = OrbitalMechanics.resolveWorldCoord(sun, lookup, 0.0)

        val camera = UniverseCamera()
        camera.initializeAtEarth(earthCoord, sunCoord)
        camera.landOnObject(earth, earthCoord, sunCoord)

        assertEquals(CameraMode.FREE_FLIGHT, camera.mode)
        val distFromCenterKm = camera.coord.distanceKmTo(earthCoord)
        val altitudeKm = distFromCenterKm - earth.radiusKm
        assertTrue("Landing altitude ($altitudeKm km) should be just above Earth surface", altitudeKm in 2.0..30.0)

        val radialOut = camera.coord.deltaKmFrom(earthCoord).normalized()
        val toSun = sunCoord.deltaKmFrom(earthCoord).normalized()
        assertTrue("Landing site should be on sunlit hemisphere", radialOut.dot(toSun) > 0.0)
        assertTrue("Camera up should align with local surface normal", camera.orientation.up().dot(radialOut) > 0.9)
    }

    @Test
    fun freeFlight_skimsSurfaceInsteadOfClippingInsidePlanet() {
        val lookup = SolarSystemCatalog.objects.associateBy { it.id }
        val earth = lookup["sol_earth"]!!
        val sun = lookup["sol_sun"]!!
        val earthCoord = OrbitalMechanics.resolveWorldCoord(earth, lookup, 0.0)
        val sunCoord = OrbitalMechanics.resolveWorldCoord(sun, lookup, 0.0)

        val camera = UniverseCamera()
        camera.initializeAtEarth(earthCoord, sunCoord)
        camera.switchMode(CameraMode.FREE_FLIGHT, earthCoord, earth)

        // Aim directly into the center of Earth and apply full forward throttle
        val inwardDir = earthCoord.deltaKmFrom(camera.coord).normalized()
        camera.orientation = com.example.core.math.Quatd.lookAt(inwardDir, Vec3d.UNIT_Y)
        camera.throttleForward = 1.0

        for (step in 0 until 200) {
            val alt = (camera.coord.distanceKmTo(earthCoord) - earth.radiusKm).coerceAtLeast(0.5)
            camera.update(0.03, earth, earthCoord, earth, earthCoord, alt)
        }

        val finalDistKm = camera.coord.distanceKmTo(earthCoord)
        assertTrue(
            "Camera ($finalDistKm km) must remain outside Earth radius (${earth.radiusKm} km)",
            finalDistKm >= earth.radiusKm + 1.0
        )
    }

    @Test
    fun sphereMeshWinding_producesOutwardNormals() {
        val stacks = 16
        val slices = 24
        val verts = ArrayList<Vec3d>((stacks + 1) * (slices + 1))
        for (i in 0..stacks) {
            val phi = kotlin.math.PI * i / stacks
            val y = kotlin.math.cos(phi)
            val sinPhi = kotlin.math.sin(phi)
            for (j in 0..slices) {
                val theta = 2.0 * kotlin.math.PI * j / slices
                verts.add(Vec3d(sinPhi * kotlin.math.cos(theta), y, sinPhi * kotlin.math.sin(theta)))
            }
        }
        val row = slices + 1
        for (i in 1 until stacks - 1) {
            for (j in 0 until slices) {
                val a = verts[i * row + j]
                val b = verts[(i + 1) * row + j]
                val c = verts[(i + 1) * row + j + 1]
                val d = verts[i * row + j + 1]
                val n1 = (d - a).cross(b - a)
                val n2 = (c - d).cross(b - d)
                assertTrue("Triangle 1 normal must point outward", n1.dot(a) > 0.0)
                assertTrue("Triangle 2 normal must point outward", n2.dot(d) > 0.0)
            }
        }
    }

    @Test
    fun freeFlight_lookRotationAccumulatesAndPersistsAcrossFrames() {
        val lookup = SolarSystemCatalog.objects.associateBy { it.id }
        val earth = lookup["sol_earth"]!!
        val sun = lookup["sol_sun"]!!
        val earthCoord = OrbitalMechanics.resolveWorldCoord(earth, lookup, 0.0)
        val sunCoord = OrbitalMechanics.resolveWorldCoord(sun, lookup, 0.0)

        val camera = UniverseCamera()
        camera.initializeAtEarth(earthCoord, sunCoord)
        val initialForward = camera.orientation.forward()

        camera.switchMode(CameraMode.FREE_FLIGHT, earthCoord, earth)
        // Update once with zero input: orientation must remain close to initialForward (not reset to IDENTITY)
        camera.update(0.016, earth, earthCoord, earth, earthCoord, 10_000.0)
        assertTrue(
            "Entering Free Flight must preserve current camera orientation",
            camera.orientation.forward().dot(initialForward) > 0.999
        )

        // Apply yaw/pitch look swipe (~30 degrees) and step multiple frames
        camera.addLookRotation(deltaYawRad = 0.35, deltaPitchRad = 0.15)
        for (i in 0 until 25) {
            camera.update(0.016, earth, earthCoord, earth, earthCoord, 10_000.0)
        }
        val rotatedForward = camera.orientation.forward()
        assertTrue(
            "Camera must turn significantly away from initialForward after look rotation",
            rotatedForward.dot(initialForward) < 0.95
        )

        // Step more frames with no input: rotated orientation must persist!
        for (i in 0 until 30) {
            camera.update(0.016, earth, earthCoord, earth, earthCoord, 10_000.0)
        }
        assertTrue(
            "Rotated Free Flight camera orientation must persist with zero input",
            camera.orientation.forward().dot(rotatedForward) > 0.995
        )
    }

    @Test
    fun skyStarfield_hasSpectralAndMagnitudeDiversity() {
        val stars = ProceduralUniverseGenerator.generateProceduralSkyStars(count = 6000)
        assertEquals(6000, stars.size)
        val bright = stars.count { it.magnitude < 2.0f }
        val faint = stars.count { it.magnitude > 4.5f }
        val hotBlue = stars.count { it.tempK > 9000.0 }
        val coolRed = stars.count { it.tempK < 4000.0 }
        assertTrue("Faint stars ($faint) should greatly outnumber bright stars ($bright)", faint > bright * 5)
        assertTrue("Starfield should include both hot blue-white and cool reddish stars", hotBlue > 100 && coolRed > 100)
        assertTrue(stars.all { it.raDeg in 0.0..360.0 && it.decDeg in -90.0..90.0 && it.distPc > 0.0 })
    }

    @Test
    fun graphicsPresets_scaleAllFidelityTiersCorrectly() {
        val low = com.example.data.GraphicsSettings.forPreset(
            com.example.data.QualityPreset.LOW,
            com.example.data.QualityPreset.MEDIUM
        )
        val ultra = com.example.data.GraphicsSettings.forPreset(
            com.example.data.QualityPreset.ULTRA,
            com.example.data.QualityPreset.MEDIUM
        )
        assertTrue(low.resolutionScale < ultra.resolutionScale)
        assertTrue(low.surfaceDetailQuality < ultra.surfaceDetailQuality)
        assertTrue(low.starCountLimit < ultra.starCountLimit)
        assertFalse(low.cloudLayerEnabled)
        assertTrue(ultra.cloudLayerEnabled)
    }

    @Test
    fun ringedPlanets_haveValidPerBodyInnerAndOuterRadiusFactors() {
        val ringed = SolarSystemCatalog.objects.filter { it.hasRings }
        assertTrue("Expected ringed planets in Solar System catalog", ringed.size >= 4)
        for (body in ringed) {
            assertTrue(
                "${body.name} ringInnerRadiusFactor (${body.ringInnerRadiusFactor}) must be > 1.05",
                body.ringInnerRadiusFactor > 1.05f
            )
            assertTrue(
                "${body.name} ringOuterRadiusFactor (${body.ringOuterRadiusFactor}) must exceed inner (${body.ringInnerRadiusFactor})",
                body.ringOuterRadiusFactor > body.ringInnerRadiusFactor + 0.1f
            )
        }
    }

    @Test
    fun glslShaders_startWithEs300DirectiveAndIncludeBloomStages() {
        val shaders = listOf(
            com.example.renderer.ShaderSources.PLANET_VERT,
            com.example.renderer.ShaderSources.PLANET_FRAG,
            com.example.renderer.ShaderSources.CLOUD_VERT,
            com.example.renderer.ShaderSources.CLOUD_FRAG,
            com.example.renderer.ShaderSources.ATMO_VERT,
            com.example.renderer.ShaderSources.ATMO_FRAG,
            com.example.renderer.ShaderSources.RING_VERT,
            com.example.renderer.ShaderSources.RING_FRAG,
            com.example.renderer.ShaderSources.BLACKHOLE_VERT,
            com.example.renderer.ShaderSources.BLACKHOLE_FRAG,
            com.example.renderer.ShaderSources.STAR_VERT,
            com.example.renderer.ShaderSources.STAR_FRAG,
            com.example.renderer.ShaderSources.STAR_STREAK_VERT,
            com.example.renderer.ShaderSources.STAR_STREAK_FRAG,
            com.example.renderer.ShaderSources.DEEP_SKY_VOL_VERT,
            com.example.renderer.ShaderSources.DEEP_SKY_VOL_FRAG,
            com.example.renderer.ShaderSources.GALAXY_VERT,
            com.example.renderer.ShaderSources.GALAXY_FRAG,
            com.example.renderer.ShaderSources.GALAXY_INST_VERT,
            com.example.renderer.ShaderSources.GALAXY_INST_FRAG,
            com.example.renderer.ShaderSources.BLOOM_QUAD_VERT,
            com.example.renderer.ShaderSources.BLOOM_BRIGHT_FRAG,
            com.example.renderer.ShaderSources.BLOOM_BLUR_FRAG,
            com.example.renderer.ShaderSources.BLOOM_COMPOSITE_FRAG,
            com.example.renderer.ShaderSources.LUMINANCE_LOG_FRAG,
            com.example.renderer.ShaderSources.LUMINANCE_DOWN_FRAG
        )
        for (src in shaders) {
            assertTrue("Shader must start with #version 300 es", src.startsWith("#version 300 es"))
        }
        for (bloomFrag in listOf(
            com.example.renderer.ShaderSources.BLOOM_BRIGHT_FRAG,
            com.example.renderer.ShaderSources.BLOOM_BLUR_FRAG,
            com.example.renderer.ShaderSources.BLOOM_COMPOSITE_FRAG
        )) {
            assertTrue("Bloom shader must use highp float to avoid FP16 Inf/NaN square voids", bloomFrag.contains("precision highp float;"))
            assertTrue("Bloom shader must sanitize NaN/Inf", bloomFrag.contains("isnan") && bloomFrag.contains("isinf"))
        }
        assertTrue(com.example.renderer.ShaderSources.PLANET_FRAG.contains("uCamDistRatio"))
        assertTrue(com.example.renderer.ShaderSources.PLANET_FRAG.contains("uScreenCoverage"))
        assertTrue(com.example.renderer.ShaderSources.PLANET_FRAG.contains("uPlanetDetailTex"))
        assertTrue(com.example.renderer.ShaderSources.PLANET_FRAG.contains("uBiomeLut"))
        assertTrue(com.example.renderer.ShaderSources.PLANET_FRAG.contains("uPlanetRingsTex"))
        assertTrue(com.example.renderer.ShaderSources.PLANET_FRAG.contains("uBodyIdentity"))
        assertTrue(com.example.renderer.ShaderSources.PLANET_FRAG.contains("uPlanetGeoTex"))
        assertTrue(com.example.renderer.ShaderSources.CLOUD_FRAG.contains("uCamDistRatio"))
        assertTrue(com.example.renderer.ShaderSources.RING_VERT.contains("uRingInner"))
        assertTrue(com.example.renderer.ShaderSources.RING_VERT.contains("uRingOuter"))
        assertTrue(com.example.renderer.ShaderSources.ATMO_FRAG.contains("uRimFalloff"))
        assertTrue(com.example.renderer.ShaderSources.ATMO_FRAG.contains("uAtmoOpticalLut"))
        assertTrue(com.example.renderer.ShaderSources.BLACKHOLE_VERT.contains("uBoundFactor"))
        assertTrue(com.example.renderer.ShaderSources.BLACKHOLE_FRAG.contains("uBgTex"))
        assertTrue(com.example.renderer.ShaderSources.BLACKHOLE_FRAG.contains("uLensingLut"))
        assertTrue(com.example.renderer.ShaderSources.BLACKHOLE_FRAG.contains("uSteps"))
        assertTrue(com.example.renderer.ShaderSources.BLACKHOLE_FRAG.contains("uDiskNormal"))
        assertTrue(com.example.renderer.ShaderSources.BLACKHOLE_FRAG.contains("uVariant"))
        assertTrue(com.example.renderer.ShaderSources.DEEP_SKY_VOL_FRAG.contains("uVolSteps"))
        assertTrue(com.example.renderer.ShaderSources.DEEP_SKY_VOL_FRAG.contains("uVolDetail"))
        assertTrue(com.example.renderer.ShaderSources.DEEP_SKY_VOL_FRAG.contains("uScreenCoverage"))
        assertTrue(com.example.renderer.ShaderSources.DEEP_SKY_VOL_FRAG.contains("uDeepStyle"))
        assertTrue(com.example.renderer.ShaderSources.DEEP_SKY_VOL_FRAG.contains("uGalSpiralTex"))
        assertTrue(com.example.renderer.ShaderSources.GALAXY_VERT.contains("aKind"))
        assertTrue(com.example.renderer.ShaderSources.GALAXY_VERT.contains("uMaxPointPx"))
        assertTrue(com.example.renderer.ShaderSources.STAR_STREAK_VERT.contains("uWorldVelDir"))
        assertTrue(com.example.renderer.ShaderSources.STAR_STREAK_VERT.contains("uStreakAmount"))
        assertTrue(com.example.renderer.ShaderSources.STAR_STREAK_VERT.contains("uViewRotMatrix"))
        assertTrue(com.example.renderer.ShaderSources.STAR_STREAK_VERT.contains("uProjScaleX"))
        assertTrue(com.example.renderer.ShaderSources.BLOOM_COMPOSITE_FRAG.contains("uExposure"))
        assertTrue(com.example.renderer.ShaderSources.BLOOM_BRIGHT_FRAG.contains("uExposure"))
    }

    @Test
    fun deepSkyCloudFactory_buildsValidParticleMeshAcrossStyles() {
        val spiral = com.example.renderer.DeepSkyCloudFactory.buildForStyle(
            style = com.example.core.astronomy.VisualStyle.GALAXY_SPIRAL,
            primaryHex = 0x93C5FD,
            secondaryHex = 0xFDE68A,
            seed = 42L,
            particleCount = 300
        )
        val cluster = com.example.renderer.DeepSkyCloudFactory.buildForStyle(
            style = com.example.core.astronomy.VisualStyle.STAR_CLUSTER,
            primaryHex = 0xFEF08A,
            secondaryHex = 0xBAE6FD,
            seed = 99L,
            particleCount = 240
        )
        val instanced = com.example.renderer.DeepSkyCloudFactory.buildInstancedClusters(
            style = com.example.core.astronomy.VisualStyle.GALAXY_BARRED,
            primaryHex = 0x93C5FD,
            secondaryHex = 0xFDE68A,
            seed = 77L,
            instanceCount = 128
        )
        assertEquals(300, spiral.vertexCount)
        assertEquals(240, cluster.vertexCount)
        assertEquals(128, instanced.instanceCount)
    }

    @Test
    fun etc2KtxCodec_encodesAndReadsMipmappedKtx() {
        val w = 32
        val h = 32
        val rgba = ByteArray(w * h * 4) { idx -> ((idx * 37) and 0xFF).toByte() }
        val baos = java.io.ByteArrayOutputStream()
        com.example.renderer.Etc2KtxCodec.writeKtxEtc2Rgba8(baos, w, h, rgba, generateMipmaps = true)
        val ktx = com.example.renderer.Etc2KtxCodec.readKtx(java.io.ByteArrayInputStream(baos.toByteArray()))!!
        assertEquals(w, ktx.width)
        assertEquals(h, ktx.height)
        assertEquals(6, ktx.mips.size) // 32, 16, 8, 4, 2, 1
        assertEquals(0x9278, ktx.glInternalFormat) // GL_COMPRESSED_RGBA8_ETC2_EAC
        assertTrue(ktx.mips.all { it.data.isNotEmpty() && it.data.size % 16 == 0 })
    }

    @Test
    fun lookupTables_roundTripFiniteScientificValues() {
        val bhLut = com.example.renderer.LookupTableGenerator.generateBlackHoleLensingLut(width = 64, height = 32)
        val atmoLut = com.example.renderer.LookupTableGenerator.generateAtmosphereOpticalLut(width = 64, height = 32)
        val biomeLut = com.example.renderer.LookupTableGenerator.generateBiomeAtlasLut(width = 64, height = 32)

        val baos = java.io.ByteArrayOutputStream()
        com.example.renderer.LookupTableGenerator.writeLut(baos, bhLut.width, bhLut.height, bhLut.format, bhLut.rawBytes)
        val decoded = com.example.renderer.LookupTableGenerator.readLut(java.io.ByteArrayInputStream(baos.toByteArray()))!!
        assertEquals(64, decoded.width)
        assertEquals(32, decoded.height)
        assertEquals(com.example.renderer.LookupTableGenerator.FORMAT_RGBA16F, decoded.format)

        val buf = java.nio.ByteBuffer.wrap(decoded.rawBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var maxBoost = 0f
        while (buf.hasRemaining()) {
            val f = com.example.renderer.LookupTableGenerator.halfBitsToFloat(buf.short)
            assertFalse("LUT contains NaN", f.isNaN())
            assertFalse("LUT contains Inf", f.isInfinite())
            if (f > maxBoost) maxBoost = f
        }
        assertTrue("Black hole lensing LUT should encode >1.5 deflection/boost", maxBoost > 1.5f)
        assertEquals(64 * 32 * 8, atmoLut.rawBytes.size)
        assertEquals(64 * 32 * 4, biomeLut.rawBytes.size)
    }

    @Test
    fun fastTravel_exposesVelocityVectorDuringWarpAndResetsOnArrival() {
        val lookup = DeepSpaceCatalog.allObjects.associateBy { it.id }
        val earth = lookup["sol_earth"]!!
        val sun = lookup["sol_sun"]!!
        val sirius = lookup["star_sirius"]!!
        val camera = UniverseCamera()
        camera.initializeAtEarth(
            OrbitalMechanics.resolveWorldCoord(earth, lookup, 0.0),
            OrbitalMechanics.resolveWorldCoord(sun, lookup, 0.0)
        )
        val ft = FastTravelController()
        ft.beginTravel(camera, sirius, sirius.baseCoord)
        val stMid = ft.update(0.25, camera, sirius.baseCoord)
        assertTrue(stMid.isActive)
        assertTrue("Velocity vector must be non-zero mid-warp", ft.currentVelocityVecKmPerSec.length() > 1e6)

        for (i in 0 until 400) {
            if (!ft.update(0.02, camera, sirius.baseCoord).isActive) break
        }
        assertEquals(0.0, ft.currentVelocityVecKmPerSec.length(), 1e-6)
    }

    @Test
    fun autoExposureController_trimsOutliersAdaptsAsymmetricallyAndSupportsManualEv() {
        val ae = com.example.renderer.AutoExposureController()
        // 14 dim space tiles (R=50) + 2 extreme bright glare outliers (R=255)
        val starfieldBuf = ByteArray(64)
        for (i in 0 until 16) {
            starfieldBuf[i * 4] = if (i < 2) 255.toByte() else 50.toByte()
        }
        repeat(60) {
            ae.updateFromRgba4x4(starfieldBuf, dtSeconds = 0.04f, autoEnabled = true, manualEv = 0f, isFastTraveling = false)
        }
        val starfieldExp = ae.currentExposure
        assertTrue(
            "Trimmed deep-space exposure ($starfieldExp) should stay elevated (> 1.4) despite 2 bright outliers",
            starfieldExp > 1.4f
        )

        // Sudden transition to bright planetary disk (R=220 everywhere) -> fast darken
        val brightBuf = ByteArray(64) { idx -> if (idx % 4 == 0) 220.toByte() else 0 }
        val expBeforeBright = ae.currentExposure
        ae.updateFromRgba4x4(brightBuf, dtSeconds = 0.04f, autoEnabled = true, manualEv = 0f, isFastTraveling = false)
        val darkenStep = expBeforeBright - ae.currentExposure
        assertTrue("Exposure must decrease when bright target fills frame", darkenStep > 0f)

        // Compare adaptation rate against brightening from low exposure
        ae.reset(com.example.renderer.AutoExposureController.MIN_EXPOSURE)
        val darkBuf = ByteArray(64) { idx -> if (idx % 4 == 0) 30.toByte() else 0 }
        val expBeforeDark = ae.currentExposure
        ae.updateFromRgba4x4(darkBuf, dtSeconds = 0.04f, autoEnabled = true, manualEv = 0f, isFastTraveling = false)
        val brightenStep = ae.currentExposure - expBeforeDark
        assertTrue("Darkening ($darkenStep) should adapt faster than brightening ($brightenStep)", darkenStep > brightenStep)

        // Manual EV override
        repeat(80) {
            ae.updateFromRgba4x4(brightBuf, dtSeconds = 0.04f, autoEnabled = false, manualEv = 1.0f, isFastTraveling = false)
        }
        assertEquals(2.0f, ae.currentExposure, 0.05f)
        assertEquals(1.0f, ae.currentEv, 0.06f)
    }

    @Test
    fun deepSkyCloudFactory_openClusterAvoidsCenterPileupAndUsesCrispStars() {
        val hyadesStars = com.example.renderer.DeepSkyCloudFactory.buildForStyle(
            style = com.example.core.astronomy.VisualStyle.STAR_CLUSTER,
            primaryHex = 0x93C5FD,
            secondaryHex = 0xFDBA74,
            seed = 1042L,
            particleCount = 320,
            isOpenCluster = true
        )
        val verts = hyadesStars.snapshotData()
        for (i in 0 until hyadesStars.vertexCount) {
            val x = verts[i * 8]
            val y = verts[i * 8 + 1]
            val z = verts[i * 8 + 2]
            val kind = verts[i * 8 + 7]
            val dist = kotlin.math.sqrt((x * x + y * y + z * z).toDouble())
            assertEquals("Open cluster particles must all be crisp stars (kind=1)", 1f, kind, 1e-5f)
            assertTrue("Open cluster star $i too close to origin ($dist)", dist > 0.02)
        }

        val hyadesInst = com.example.renderer.DeepSkyCloudFactory.buildInstancedClusters(
            style = com.example.core.astronomy.VisualStyle.STAR_CLUSTER,
            primaryHex = 0x93C5FD,
            secondaryHex = 0xFDBA74,
            seed = 1042L,
            instanceCount = 24,
            isOpenCluster = true
        )
        val instData = hyadesInst.snapshotData()
        for (i in 0 until hyadesInst.instanceCount) {
            val x = instData[i * 8]
            val y = instData[i * 8 + 1]
            val z = instData[i * 8 + 2]
            val scale = instData[i * 8 + 6]
            val dist = kotlin.math.sqrt((x * x + y * y + z * z).toDouble())
            assertTrue("Open cluster instanced beacon $i too close to origin ($dist)", dist >= 0.13)
            assertTrue("Open cluster instanced scale ($scale) must stay restrained (<= 0.015)", scale <= 0.015f)
        }
    }

    @Test
    fun cosmicWebBuilders_avoidSixSpokesAndKeepVoidsHollow() {
        val filament = com.example.renderer.DeepSkyCloudFactory.buildForStyle(
            style = com.example.core.astronomy.VisualStyle.COSMIC_FILAMENT,
            primaryHex = 0x93C5FD,
            secondaryHex = 0xFDE68A,
            seed = 777L,
            particleCount = 400
        )
        val filVerts = filament.snapshotData()
        assertEquals(400, filament.vertexCount)
        var nonZeroYCount = 0
        for (i in 0 until filament.vertexCount) {
            val y = filVerts[i * 8 + 1]
            if (abs(y) > 0.08f) nonZeroYCount++
        }
        assertTrue("Cosmic filament must span 3D hierarchical network ($nonZeroYCount/400)", nonZeroYCount > 120)

        val cosmicVoid = com.example.renderer.DeepSkyCloudFactory.buildForStyle(
            style = com.example.core.astronomy.VisualStyle.COSMIC_VOID,
            primaryHex = 0x60A5FA,
            secondaryHex = 0x93C5FD,
            seed = 888L,
            particleCount = 400
        )
        val voidVerts = cosmicVoid.snapshotData()
        var innerCount = 0
        for (i in 0 until cosmicVoid.vertexCount) {
            val x = voidVerts[i * 8]
            val y = voidVerts[i * 8 + 1]
            val z = voidVerts[i * 8 + 2]
            val dist = kotlin.math.sqrt((x * x + y * y + z * z).toDouble())
            if (dist < 0.65) innerCount++
        }
        assertTrue("Cosmic void interior must stay sparse (<15% inside r<0.65, got $innerCount/400)", innerCount < 60)
    }

    @Test
    fun autoExposureController_trimsHighlightSpikeViaGChannel() {
        val aeBaseline = com.example.renderer.AutoExposureController()
        val aeBrightSpike = com.example.renderer.AutoExposureController()
        val modBufNoSpike = ByteArray(64)
        val modBufHighBrightFrac = ByteArray(64)
        for (i in 0 until 16) {
            modBufNoSpike[i * 4] = 85.toByte()
            modBufNoSpike[i * 4 + 1] = 0
            modBufHighBrightFrac[i * 4] = 85.toByte()
            modBufHighBrightFrac[i * 4 + 1] = 255.toByte()
        }
        repeat(60) {
            aeBaseline.updateFromRgba4x4(modBufNoSpike, dtSeconds = 0.04f, autoEnabled = true, manualEv = 0f, isFastTraveling = false)
            aeBrightSpike.updateFromRgba4x4(modBufHighBrightFrac, dtSeconds = 0.04f, autoEnabled = true, manualEv = 0f, isFastTraveling = false)
        }
        assertTrue(
            "High G-channel brightFrac (${aeBrightSpike.currentExposure}) must trim exposure below baseline (${aeBaseline.currentExposure})",
            aeBrightSpike.currentExposure < aeBaseline.currentExposure * 0.85f
        )
    }

    @Test
    fun proceduralUniverse_deepCosmicWebStrictlyPastOnePointFiveGly() {
        val nodes = ProceduralUniverseGenerator.generateDeepCosmicWeb(seed = 2026L, count = 24)
        assertEquals(24, nodes.size)
        for (node in nodes) {
            assertTrue(
                "Synthetic cosmic web node ${node.id} (${node.distanceFromEarthLy} ly) must sit >= 1.5 Gly",
                node.distanceFromEarthLy >= 1.5e9
            )
            assertEquals(
                com.example.core.astronomy.VisualizationType.PROCEDURAL_SIMULATION,
                node.visualizationType
            )
        }
    }

    @Test
    fun extendedCatalogJson_hasEnrichedProvenanceAndNewCosmicStructures() {
        val candidates = listOf(
            java.io.File("src/main/assets/catalog/extended_catalog.json"),
            java.io.File("app/src/main/assets/catalog/extended_catalog.json")
        )
        val file = candidates.firstOrNull { it.exists() }
        assertTrue("extended_catalog.json must exist in module assets", file != null)
        val raw = file!!.readText(Charsets.UTF_8)
        val idCount = Regex("\"id\"\\s*:").findAll(raw).count()
        assertTrue("Expected at least 292 entries in extended_catalog.json (found $idCount)", idCount >= 292)
        assertTrue(raw.contains("\"str_south_pole_wall\""))
        assertTrue(raw.contains("\"str_sculptor_void\""))
        assertTrue(raw.contains("\"str_hydra_centaurus\""))
        assertTrue(raw.contains("\"visualizationType\""))
        assertTrue(raw.contains("\"uncertaintyNote\""))
    }

    @Test
    fun glslShaders_includeCosmicWebAndRegolithShading() {
        val deepVol = com.example.renderer.ShaderSources.DEEP_SKY_VOL_FRAG
        assertTrue(deepVol.contains("uDeepStyle == 10"))
        assertTrue(deepVol.contains("uDeepStyle == 11"))

        val planetFrag = com.example.renderer.ShaderSources.PLANET_FRAG
        assertTrue(planetFrag.contains("isRegolith"))
        assertTrue(planetFrag.contains("lommel"))
        assertTrue(planetFrag.contains("sputnikMask"))
        assertTrue(planetFrag.contains("hexInterior"))
        assertTrue(planetFrag.contains("peleRing"))

        val streakFrag = com.example.renderer.ShaderSources.STAR_STREAK_FRAG
        assertTrue(streakFrag.contains("edgeFeather"))
    }

    @Test
    fun eglConfigSelector_fallsBackGracefullyWithout24BitDepthOrAlpha() {
        val es2Bit = 0x0004
        val es3Bit = 0x0040
        val windowBit = 0x0004
        val eglNone = 0x3038
        val eglSlow = 0x3050
        val rgbBuffer = 0x308E
        val luminanceBuffer = 0x308F
        val fixedType = 0x333A
        val floatType = 0x333B

        // Tablet scenario: GPU exposes RGBA16F float, RGB10_A2, MSAA 4x, luminance, and ES2-only configs alongside R8G8B8A8 ES3
        val tabletConfigs = listOf(
            // RGBA16F floating-point config (must be rejected for window surface!)
            com.example.renderer.EglConfigCandidate(16, 16, 16, 16, 24, 0, es2Bit or es3Bit, windowBit, eglNone, rgbBuffer, 0, 0, floatType),
            // RGB10_A2 wider integer config
            com.example.renderer.EglConfigCandidate(10, 10, 10, 2, 24, 8, es2Bit or es3Bit, windowBit, eglNone, rgbBuffer, 0, 0, fixedType),
            // MSAA 4x RGBA8888 config
            com.example.renderer.EglConfigCandidate(8, 8, 8, 8, 24, 8, es2Bit or es3Bit, windowBit, eglNone, rgbBuffer, 1, 4, fixedType),
            // Luminance buffer config (must be rejected!)
            com.example.renderer.EglConfigCandidate(8, 8, 8, 8, 24, 0, es2Bit or es3Bit, windowBit, eglNone, luminanceBuffer, 0, 0, fixedType),
            // Standard hardware R8G8B8A8 ES3 single-sample config (must win!)
            com.example.renderer.EglConfigCandidate(8, 8, 8, 8, 24, 8, es2Bit or es3Bit, windowBit, eglNone, rgbBuffer, 0, 0, fixedType)
        )
        assertEquals(4, com.example.renderer.EglConfigSelector.selectBestIndex(tabletConfigs))

        // Emulator scenario: no 24-bit depth available, only 16-bit depth RGBA8888 and RGB565
        val emulatorConfigs = listOf(
            com.example.renderer.EglConfigCandidate(8, 8, 8, 8, 0, 0, es2Bit, windowBit, eglNone),
            com.example.renderer.EglConfigCandidate(5, 6, 5, 0, 16, 0, es2Bit, windowBit, eglNone),
            com.example.renderer.EglConfigCandidate(8, 8, 8, 8, 16, 0, es2Bit or es3Bit, windowBit, eglNone),
            com.example.renderer.EglConfigCandidate(8, 8, 8, 8, 24, 0, es2Bit, 0x0001 /* pbuffer only */, eglNone)
        )
        assertEquals(2, com.example.renderer.EglConfigSelector.selectBestIndex(emulatorConfigs))

        // Minimal SwiftShader scenario: slow config + 565 + D16
        val minimalConfigs = listOf(
            com.example.renderer.EglConfigCandidate(5, 6, 5, 0, 16, 0, es2Bit, windowBit, eglSlow)
        )
        assertEquals(0, com.example.renderer.EglConfigSelector.selectBestIndex(minimalConfigs))
    }

    @Test
    fun catalogAndEntity_roundTripSafelyWithMalformedEnumFallback() {
        val allBase = DeepSpaceCatalog.allObjects + ProceduralUniverseGenerator.generateDeepCosmicWeb(count = 24)
        val lookup = allBase.associateBy { it.id }
        for (obj in allBase) {
            val entity = com.example.data.AstronomicalEntity.fromDomain(obj)
            val roundTripped = entity.toDomain()
            assertEquals(obj.id, roundTripped.id)
            assertEquals(obj.type, roundTripped.type)
            val coord = OrbitalMechanics.resolveWorldCoord(roundTripped, lookup, 0.0)
            assertTrue("Non-finite coordinate for ${obj.id}", coord.sectorPc.x.isFinite() && coord.localKm.x.isFinite())
        }

        // Legacy/corrupt enum strings must fall back cleanly instead of throwing on startup
        val corruptEntity = com.example.data.AstronomicalEntity.fromDomain(allBase.first()).copy(
            type = "UNKNOWN_TYPE",
            dataQuality = "UNKNOWN_QUALITY",
            visualStyle = "UNKNOWN_STYLE",
            visualizationType = "UNKNOWN_VIS"
        )
        val safeObj = corruptEntity.toDomain()
        assertEquals(com.example.core.astronomy.ObjectType.PLANET, safeObj.type)
        assertEquals(DataQuality.CONFIRMED, safeObj.dataQuality)
    }
}
