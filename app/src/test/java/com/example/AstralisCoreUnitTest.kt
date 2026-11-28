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
            com.example.renderer.ShaderSources.DEEP_SKY_VOL_VERT,
            com.example.renderer.ShaderSources.DEEP_SKY_VOL_FRAG,
            com.example.renderer.ShaderSources.GALAXY_VERT,
            com.example.renderer.ShaderSources.GALAXY_FRAG,
            com.example.renderer.ShaderSources.BLOOM_QUAD_VERT,
            com.example.renderer.ShaderSources.BLOOM_BRIGHT_FRAG,
            com.example.renderer.ShaderSources.BLOOM_BLUR_FRAG,
            com.example.renderer.ShaderSources.BLOOM_COMPOSITE_FRAG
        )
        for (src in shaders) {
            assertTrue("Shader must start with #version 300 es", src.startsWith("#version 300 es"))
        }
        assertTrue(com.example.renderer.ShaderSources.PLANET_FRAG.contains("uCamDistRatio"))
        assertTrue(com.example.renderer.ShaderSources.PLANET_FRAG.contains("uScreenCoverage"))
        assertTrue(com.example.renderer.ShaderSources.CLOUD_FRAG.contains("uCamDistRatio"))
        assertTrue(com.example.renderer.ShaderSources.RING_VERT.contains("uRingInner"))
        assertTrue(com.example.renderer.ShaderSources.RING_VERT.contains("uRingOuter"))
        assertTrue(com.example.renderer.ShaderSources.ATMO_FRAG.contains("uRimFalloff"))
        assertTrue(com.example.renderer.ShaderSources.BLACKHOLE_VERT.contains("uBoundFactor"))
        assertTrue(com.example.renderer.ShaderSources.BLACKHOLE_FRAG.contains("uBgTex"))
        assertTrue(com.example.renderer.ShaderSources.BLACKHOLE_FRAG.contains("uSteps"))
        assertTrue(com.example.renderer.ShaderSources.BLACKHOLE_FRAG.contains("uDiskNormal"))
        assertTrue(com.example.renderer.ShaderSources.DEEP_SKY_VOL_FRAG.contains("uVolSteps"))
        assertTrue(com.example.renderer.ShaderSources.DEEP_SKY_VOL_FRAG.contains("uVolDetail"))
        assertTrue(com.example.renderer.ShaderSources.DEEP_SKY_VOL_FRAG.contains("uScreenCoverage"))
        assertTrue(com.example.renderer.ShaderSources.DEEP_SKY_VOL_FRAG.contains("uDeepStyle"))
        assertTrue(com.example.renderer.ShaderSources.GALAXY_VERT.contains("aKind"))
        assertTrue(com.example.renderer.ShaderSources.GALAXY_VERT.contains("uMaxPointPx"))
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
        assertEquals(300, spiral.vertexCount)
        assertEquals(240, cluster.vertexCount)
    }
}
