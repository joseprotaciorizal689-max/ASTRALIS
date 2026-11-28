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
}
