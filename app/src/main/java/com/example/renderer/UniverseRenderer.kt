package com.example.renderer

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.core.astronomy.AstronomicalObject
import com.example.core.astronomy.DeepSpaceCatalog
import com.example.core.astronomy.ObjectType
import com.example.core.astronomy.OrbitalMechanics
import com.example.core.astronomy.ProceduralUniverseGenerator
import com.example.core.astronomy.VisualStyle
import com.example.core.math.CosmicConstants
import com.example.core.math.CosmicCoord
import com.example.core.math.CosmicFormatter
import com.example.core.math.Vec3d
import com.example.data.GraphicsSettings
import com.example.data.OverlaySettings
import com.example.simulation.FastTravelController
import com.example.simulation.FastTravelState
import com.example.simulation.SimulationClock
import com.example.simulation.UniverseCamera
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class ScreenMarker(
    val objectId: String,
    val name: String,
    val type: ObjectType,
    val screenXNorm: Float, // 0..1
    val screenYNorm: Float, // 0..1
    val distanceText: String,
    val isSelected: Boolean,
    val isProcedural: Boolean
)

data class ConstellationLabel(
    val name: String,
    val screenXNorm: Float,
    val screenYNorm: Float
)

data class FrameTelemetry(
    val fps: Int = 60,
    val j2000Days: Double = 0.0,
    val cameraCoord: CosmicCoord = CosmicCoord.ORIGIN,
    val speedKmPerSec: Double = 0.0,
    val scaleLabel: String = "",
    val focusDistanceText: String = "",
    val nearestObjectId: String = "sol_earth",
    val fastTravelState: FastTravelState = FastTravelState(),
    val markers: List<ScreenMarker> = emptyList(),
    val constellationLabels: List<ConstellationLabel> = emptyList(),
    val gpuRendererName: String = "",
    val exposureEv: Float = 0f
)

class UniverseRenderer(
    private val context: Context,
    val camera: UniverseCamera,
    val clock: SimulationClock,
    val fastTravel: FastTravelController,
    private val onTelemetry: (FrameTelemetry) -> Unit,
    private val onGpuDetected: (String) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile
    var catalogObjects: List<AstronomicalObject> = emptyList()

    @Volatile
    var objectLookup: Map<String, AstronomicalObject> = emptyMap()

    @Volatile
    var proceduralStars: List<AstronomicalObject> = emptyList()

    @Volatile
    var selectedObjectId: String = "sol_earth"

    @Volatile
    var graphicsSettings: GraphicsSettings = GraphicsSettings()

    @Volatile
    var overlaySettings: OverlaySettings = OverlaySettings()

    @Volatile
    private var screenshotCallback: ((Bitmap) -> Unit)? = null

    private var viewportW = 1
    private var viewportH = 1
    private var gpuRendererName = "OpenGL ES 3.0"

    private val texAssets = TextureAssetManager(context)

    // Shader programs (lightweight Frame-1 shaders compiled eagerly; heavy/post-FX shaders compiled 1 stage/frame from Frame 2)
    private lateinit var atmoProg: GlProgram
    private lateinit var starProg: GlProgram
    private lateinit var galaxyProg: GlProgram
    private lateinit var lineProg: GlProgram

    private var planetProg: GlProgram? = null
    private var cloudProg: GlProgram? = null
    private var ringProg: GlProgram? = null
    private var bhProg: GlProgram? = null
    private var starStreakProg: GlProgram? = null
    private var deepSkyVolProg: GlProgram? = null
    private var galaxyInstProg: GlProgram? = null
    private var bloomBrightProg: GlProgram? = null
    private var bloomBlurProg: GlProgram? = null
    private var bloomCompositeProg: GlProgram? = null
    private var lumLogProg: GlProgram? = null
    private var lumDownProg: GlProgram? = null
    private var deferredCompileStage = 0
    private var frameNumber = 0

    // Offscreen render targets (resolution-scaled scene, black hole lensing snapshot, quarter-res bloom, + 16x16->4x4 luminance metering)
    private val sceneFbo = OffscreenFbo("scene")
    private val bgSnapshotFbo = OffscreenFbo("bhBg")
    private val bloomFboA = OffscreenFbo("bloomA")
    private val bloomFboB = OffscreenFbo("bloomB")
    private val lumFboA = OffscreenFbo("lum16")
    private val lumFboB = OffscreenFbo("lum4")
    private val autoExposure = AutoExposureController()
    private val lumReadBuffer: ByteBuffer = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder())
    private val lumReadBytes = ByteArray(64)
    private var renderTargetW = 1
    private var renderTargetH = 1

    // Meshes
    private lateinit var sphereMesh: SphereMesh
    private lateinit var ringMesh: RingMesh
    private lateinit var quadMesh: QuadMesh
    private lateinit var lineBatch: DynamicLineBatch
    private lateinit var starStreakMesh: StarStreakMesh

    // Background sky starfield VBO (generated off Main Thread; rebuilt when sector/catalog/density changes)
    @Volatile
    private var skyStars: List<ProceduralUniverseGenerator.ProceduralSkyStar> = emptyList()
    private var starVao = 0
    private var starVbo = 0
    private var skyStarFloats = FloatArray(0)
    private var starBuffer: FloatBuffer? = null
    private var starVboInitialized = false
    private var cachedStarSectorPc = Vec3d.ZERO
    private var cachedStarCountLimit = -1
    private var cachedCatalogObjectCount = -1
    private var cachedStarTotalCount = 0

    init {
        Thread {
            skyStars = ProceduralUniverseGenerator.generateProceduralSkyStars(count = 6000)
        }.apply {
            name = "AstralisSkyStarGen"
            priority = Thread.MIN_PRIORITY
            isDaemon = true
            start()
        }
    }

    // Deep-sky particle clouds & instanced clusters keyed by object ID
    private val deepSkyMeshes = ConcurrentHashMap<String, ParticleCloudMesh>()
    private val instancedClusterMeshes = ConcurrentHashMap<String, InstancedClusterMesh>()

    // Reusable matrices & buffers (zero per-frame heap churn)
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val viewRotMat3 = FloatArray(9)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val orbitScratch = FloatArray(100 * 3)
    private val gridScratch = FloatArray(4096 * 3)
    private val resolvedWorldCoords = HashMap<String, CosmicCoord>(256)
    private var smoothedVelVec = Vec3d.ZERO

    private var lastFrameNs = System.nanoTime()
    private var fpsAccumulator = 0f
    private var fpsFrames = 0
    private var currentFps = 60
    private var telemetryTimer = 0f
    private var simTimeAccum = 0f
    private var lowFpsSeconds = 0f
    private var highFpsSeconds = 0f
    private var adaptiveDetailDrop = 0

    fun updateCatalog(objects: List<AstronomicalObject>) {
        catalogObjects = objects
        objectLookup = objects.associateBy { it.id }
    }

    fun requestScreenshot(callback: (Bitmap) -> Unit) {
        screenshotCallback = callback
    }

    fun findObjectAtScreenPos(normX: Float, normY: Float, markers: List<ScreenMarker>): ScreenMarker? {
        var best: ScreenMarker? = null
        var bestDist = 0.075f // generous touch radius
        for (m in markers) {
            val dx = m.screenXNorm - normX
            val dy = m.screenYNorm - normY
            val d = sqrt(dx * dx + dy * dy)
            if (d.isFinite() && d < bestDist) {
                bestDist = d
                best = m
            }
        }
        return best
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.008f, 0.012f, 0.025f, 1.0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glEnable(GLES30.GL_CULL_FACE)

        val rendererStr = GLES30.glGetString(GLES30.GL_RENDERER) ?: "OpenGL ES 3.0"
        gpuRendererName = rendererStr
        onGpuDetected(rendererStr)

        texAssets.initCoreSync()

        // Frame-1 lightweight programs only (keeps onSurfaceCreated well under SurfaceSyncGroup's 1000ms budget)
        atmoProg = GlProgram(ShaderSources.ATMO_VERT, ShaderSources.ATMO_FRAG)
        starProg = GlProgram(ShaderSources.STAR_VERT, ShaderSources.STAR_FRAG)
        galaxyProg = GlProgram(ShaderSources.GALAXY_VERT, ShaderSources.GALAXY_FRAG)
        lineProg = GlProgram(ShaderSources.LINE_VERT, ShaderSources.LINE_FRAG)

        planetProg = null
        cloudProg = null
        ringProg = null
        bhProg = null
        starStreakProg = null
        deepSkyVolProg = null
        galaxyInstProg = null
        bloomBrightProg = null
        bloomBlurProg = null
        bloomCompositeProg = null
        lumLogProg = null
        lumDownProg = null
        deferredCompileStage = 0
        frameNumber = 0

        sceneFbo.release()
        bgSnapshotFbo.release()
        bloomFboA.release()
        bloomFboB.release()
        lumFboA.release()
        lumFboB.release()
        deepSkyMeshes.clear()
        instancedClusterMeshes.clear()
        starVboInitialized = false

        sphereMesh = SphereMesh(stacks = 72, slices = 96)
        ringMesh = RingMesh()
        quadMesh = QuadMesh()
        lineBatch = DynamicLineBatch(maxVertices = 8192)
        val maxStars = 6000 + 1024
        starStreakMesh = StarStreakMesh(maxStars = maxStars)

        val vaos = IntArray(1)
        val vbos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(1, vbos, 0)
        starVao = vaos[0]
        starVbo = vbos[0]

        skyStarFloats = FloatArray(maxStars * 7)
        starBuffer = ByteBuffer.allocateDirect(skyStarFloats.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
    }

    private fun compileNextDeferredShader() {
        when (deferredCompileStage) {
            0 -> {
                planetProg = GlProgram(ShaderSources.PLANET_VERT, ShaderSources.PLANET_FRAG)
            }
            1 -> {
                cloudProg = GlProgram(ShaderSources.CLOUD_VERT, ShaderSources.CLOUD_FRAG)
                bloomCompositeProg = GlProgram(ShaderSources.BLOOM_QUAD_VERT, ShaderSources.BLOOM_COMPOSITE_FRAG)
            }
            2 -> {
                bloomBrightProg = GlProgram(ShaderSources.BLOOM_QUAD_VERT, ShaderSources.BLOOM_BRIGHT_FRAG)
                bloomBlurProg = GlProgram(ShaderSources.BLOOM_QUAD_VERT, ShaderSources.BLOOM_BLUR_FRAG)
            }
            3 -> {
                lumLogProg = GlProgram(ShaderSources.BLOOM_QUAD_VERT, ShaderSources.LUMINANCE_LOG_FRAG)
                lumDownProg = GlProgram(ShaderSources.BLOOM_QUAD_VERT, ShaderSources.LUMINANCE_DOWN_FRAG)
            }
            4 -> {
                starStreakProg = GlProgram(ShaderSources.STAR_STREAK_VERT, ShaderSources.STAR_STREAK_FRAG)
                if (ringProg == null) {
                    ringProg = GlProgram(ShaderSources.RING_VERT, ShaderSources.RING_FRAG)
                }
            }
            5 -> {
                galaxyInstProg = GlProgram(ShaderSources.GALAXY_INST_VERT, ShaderSources.GALAXY_INST_FRAG)
            }
            6 -> {
                deepSkyVolProg = GlProgram(ShaderSources.DEEP_SKY_VOL_VERT, ShaderSources.DEEP_SKY_VOL_FRAG)
            }
            7 -> {
                if (bhProg == null) {
                    bhProg = GlProgram(ShaderSources.BLACKHOLE_VERT, ShaderSources.BLACKHOLE_FRAG)
                }
            }
            else -> return
        }
        deferredCompileStage++
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = max(1, width)
        viewportH = max(1, height)
        GLES30.glViewport(0, 0, viewportW, viewportH)
    }

    override fun onDrawFrame(gl: GL10?) {
        frameNumber++
        if (frameNumber == 2) {
            texAssets.preloadAsync()
        }
        if (frameNumber > 1) {
            texAssets.uploadNextPending(maxCount = 2)
            compileNextDeferredShader()
        }
        val nowNs = System.nanoTime()
        val dt = ((nowNs - lastFrameNs) / 1_000_000_000.0).coerceIn(0.001, 0.05)
        lastFrameNs = nowNs

        simTimeAccum += dt.toFloat()
        fpsAccumulator += dt.toFloat()
        fpsFrames++
        if (fpsAccumulator >= 0.5f) {
            currentFps = (fpsFrames / fpsAccumulator).toInt().coerceIn(1, 240)
            if (graphicsSettings.adaptiveQualityEnabled) {
                val target = graphicsSettings.targetFps.coerceIn(24, 90)
                if (currentFps < (target * 0.68f).toInt()) {
                    lowFpsSeconds += fpsAccumulator
                    highFpsSeconds = 0f
                    if (lowFpsSeconds >= 2.0f) {
                        adaptiveDetailDrop = (adaptiveDetailDrop + 1).coerceAtMost(2)
                        lowFpsSeconds = 0f
                    }
                } else if (currentFps >= (target * 0.88f).toInt()) {
                    highFpsSeconds += fpsAccumulator
                    lowFpsSeconds = 0f
                    if (highFpsSeconds >= 3.5f) {
                        adaptiveDetailDrop = (adaptiveDetailDrop - 1).coerceAtLeast(0)
                        highFpsSeconds = 0f
                    }
                }
            } else {
                adaptiveDetailDrop = 0
                lowFpsSeconds = 0f
                highFpsSeconds = 0f
            }
            fpsAccumulator = 0f
            fpsFrames = 0
        }

        // Advance simulation clock
        clock.step(dt)
        val j2000 = clock.j2000Days

        // Resolve live Keplerian world coordinates for catalog objects
        val lookup = objectLookup
        val allActive = catalogObjects + proceduralStars
        resolvedWorldCoords.clear()
        for (obj in allActive) {
            resolvedWorldCoords[obj.id] = OrbitalMechanics.resolveWorldCoord(obj, lookup, j2000)
        }

        // Determine nearest solid body & focused body for adaptive speed and surface collision skimming
        var nearestObj: AstronomicalObject? = null
        var nearestWorldCoord: CosmicCoord? = null
        var nearestSurfaceDistKm = Double.MAX_VALUE
        for (obj in allActive) {
            if (isDeepSkyVolume(obj.type)) continue
            val wCoord = resolvedWorldCoords[obj.id] ?: continue
            val dKm = camera.coord.distanceKmTo(wCoord) - obj.radiusKm
            if (dKm < nearestSurfaceDistKm) {
                nearestSurfaceDistKm = dKm
                nearestObj = obj
                nearestWorldCoord = wCoord
            }
        }
        val safeNearestSurfaceKm = max(nearestSurfaceDistKm, 0.5)

        // Update Fast Travel or Camera
        var ftState = FastTravelState()
        if (fastTravel.isActive) {
            val destId = fastTravel.targetObject?.id
            val destCoord = (destId?.let { resolvedWorldCoords[it] }) ?: fastTravel.targetObject?.baseCoord ?: CosmicCoord.ORIGIN
            ftState = fastTravel.update(dt, camera, destCoord)
        } else {
            val focusObj = lookup[camera.focusObjectId] ?: lookup[selectedObjectId]
            val focusCoord = focusObj?.let { resolvedWorldCoords[it.id] ?: it.baseCoord }
            camera.update(dt, focusObj, focusCoord, nearestObj, nearestWorldCoord, safeNearestSurfaceKm)
        }

        // Collect local/visible solid bodies and sort back-to-front before choosing FBO mode
        val sunCoord = resolvedWorldCoords["sol_sun"] ?: CosmicCoord.ORIGIN
        val solidCandidates = ArrayList<Pair<AstronomicalObject, Double>>(64)
        var hasBlackHoleVisible = false
        for (obj in allActive) {
            if (isDeepSkyVolume(obj.type)) continue
            val wCoord = resolvedWorldCoords[obj.id] ?: continue
            val distKm = camera.coord.distanceKmTo(wCoord)
            // Render stars in Pass 2 only when within ~40,000 AU (~0.63 ly) so they become 3D plasma spheres
            if (obj.type == ObjectType.STAR && distKm > CosmicConstants.KM_PER_AU * 40_000.0) continue
            // Neutron stars / pulsars render 3D magnetosphere when approached within ~5 AU or selected
            if (obj.type == ObjectType.NEUTRON_STAR && distKm > CosmicConstants.KM_PER_AU * 5.0 && obj.id != selectedObjectId) continue
            // Black holes & quasars can be approached closely too
            if ((obj.type == ObjectType.BLACK_HOLE || obj.type == ObjectType.QUASAR) &&
                distKm > obj.radiusKm * 5000.0 && obj.id != selectedObjectId
            ) continue
            // Exoplanets / Moons: cull only if extremely tiny far outside parent system
            if ((obj.type == ObjectType.EXOPLANET ||
                    obj.type == ObjectType.MOON ||
                    obj.type == ObjectType.ASTEROID ||
                    obj.type == ObjectType.COMET) &&
                distKm > obj.radiusKm * 45_000.0 && obj.id != selectedObjectId
            ) continue
            if (obj.type == ObjectType.BLACK_HOLE || obj.type == ObjectType.QUASAR) hasBlackHoleVisible = true
            solidCandidates.add(obj to distKm)
        }
        solidCandidates.sortByDescending { it.second }

        // Render setup: use scaled offscreen Scene FBO when resolutionScale < 1.0, HDR Bloom is enabled,
        // or a visible black hole requires background sky sampling for gravitational lensing.
        val gfx = graphicsSettings
        val userScale = gfx.resolutionScale.coerceIn(0.60f, 1.0f)
        val viewportPixels = viewportW.toLong() * viewportH.toLong()
        val resScale = if (gfx.adaptiveQualityEnabled && adaptiveDetailDrop >= 2 && viewportPixels > 2_500_000L) {
            (userScale * 0.82f).coerceIn(0.60f, 1.0f)
        } else {
            userScale
        }
        val wantsOffscreen = gfx.hdrBloomEnabled ||
            gfx.autoExposureEnabled ||
            abs(gfx.manualExposureEv) > 0.01f ||
            resScale < 0.99f ||
            hasBlackHoleVisible
        val preferHdrFbo = (gfx.hdrBloomEnabled || gfx.autoExposureEnabled) && texAssets.supportsHalfFloatFbo
        var usingSceneFbo = false
        var usingBloomFbo = false
        var usingLumFbo = false
        var hasBgSnapshot = false
        val compositeProg = bloomCompositeProg
        val brightProg = bloomBrightProg
        val blurProg = bloomBlurProg
        val logProg = lumLogProg
        val downProg = lumDownProg
        if (frameNumber > 1 && wantsOffscreen && compositeProg?.isValid == true) {
            val rawSceneW = (viewportW * resScale).toInt().coerceAtLeast(320)
            val rawSceneH = (viewportH * resScale).toInt().coerceAtLeast(320)
            val maxSceneDim = max(rawSceneW, rawSceneH)
            val tabletCap = if (maxSceneDim > 1920) 1920f / maxSceneDim.toFloat() else 1f
            val sceneW = (rawSceneW * tabletCap).toInt().coerceAtLeast(320)
            val sceneH = (rawSceneH * tabletCap).toInt().coerceAtLeast(320)
            usingSceneFbo = sceneFbo.ensureSize(sceneW, sceneH, withDepth = true, preferHalfFloat = preferHdrFbo)
            if (usingSceneFbo && gfx.hdrBloomEnabled && brightProg?.isValid == true && blurProg?.isValid == true) {
                val bloomW = (sceneW / 4).coerceAtLeast(1)
                val bloomH = (sceneH / 4).coerceAtLeast(1)
                val useHdrBloom = sceneFbo.isHdrHalfFloat
                usingBloomFbo = bloomFboA.ensureSize(bloomW, bloomH, withDepth = false, preferHalfFloat = useHdrBloom) &&
                    bloomFboB.ensureSize(bloomW, bloomH, withDepth = false, preferHalfFloat = useHdrBloom)
            }
            if (usingSceneFbo && gfx.autoExposureEnabled && logProg?.isValid == true && downProg?.isValid == true) {
                usingLumFbo = lumFboA.ensureSize(16, 16, withDepth = false, preferHalfFloat = false) &&
                    lumFboB.ensureSize(4, 4, withDepth = false, preferHalfFloat = false)
            }
            if (usingSceneFbo && hasBlackHoleVisible) {
                val bgOk = bgSnapshotFbo.ensureSize(
                    sceneW,
                    sceneH,
                    withDepth = false,
                    preferHalfFloat = sceneFbo.isHdrHalfFloat
                )
                hasBgSnapshot = bgOk && (bgSnapshotFbo.isHdrHalfFloat == sceneFbo.isHdrHalfFloat)
            }
        }

        if (usingSceneFbo) {
            sceneFbo.bind()
            renderTargetW = sceneFbo.width
            renderTargetH = sceneFbo.height
        } else {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, viewportW, viewportH)
            renderTargetW = viewportW
            renderTargetH = viewportH
        }
        val aspect = renderTargetW.toFloat() / renderTargetH.toFloat()
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        camera.orientation.toViewRotationMatrix(viewMatrix)

        // ============================================================
        // PASS 1: DEEP SKY, STARS, NEBULAE, GALAXIES & SCIENTIFIC GRIDS
        // ============================================================
        Matrix.perspectiveM(projMatrix, 0, 54f, aspect, 0.1f, 6000f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE) // additive glow for sky

        drawSkyStarsAndCatalogStars(allActive, dt)
        drawScientificSkyOverlays(resolvedWorldCoords)
        if (frameNumber > 1) {
            drawDeepSkyVolumes(allActive, resolvedWorldCoords)
        }

        // ============================================================
        // PASS 2: LOCAL SOLID BODIES (PLANETS, MOONS, STARS, BLACK HOLES)
        // ============================================================
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // Adaptive unit scale anchored to camera altitude so close surfaces have crystal depth precision
        val unitKm = max(safeNearestSurfaceKm * 0.04, 0.25)
        Matrix.perspectiveM(projMatrix, 0, 54f, aspect, 0.02f, 32000f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Draw orbit paths before solid bodies
        if (overlaySettings.showOrbitPaths) {
            drawOrbitLines(allActive, lookup, resolvedWorldCoords, unitKm)
        }

        for ((obj, distKm) in solidCandidates) {
            val wCoord = resolvedWorldCoords[obj.id] ?: continue
            val deltaKm = wCoord.deltaKmFrom(camera.coord)
            val rawDistUnits = deltaKm.length() / unitKm
            val rawRadiusUnits = obj.radiusKm / unitKm

            // Angular-size-preserving clamping beyond 10,000 render units prevents far-plane clipping
            val clampLimit = 10_000.0
            val renderDist = if (rawDistUnits > clampLimit) {
                clampLimit + log10(rawDistUnits / clampLimit) * 400.0
            } else {
                rawDistUnits
            }
            val scaleAdjust = if (rawDistUnits > 1e-6) renderDist / rawDistUnits else 1.0
            val dir = if (deltaKm.lengthSquared() > 1e-9) deltaKm.normalized() else Vec3d.UNIT_Z
            val camRelX = (dir.x * renderDist).toFloat()
            val camRelY = (dir.y * renderDist).toFloat()
            val camRelZ = (dir.z * renderDist).toFloat()
            val renderRadius = (rawRadiusUnits * scaleAdjust).toFloat().coerceAtLeast(0.004f)

            val lightSourceCoord = if (obj.id == "sol_sun") wCoord else {
                val p = obj.parentId?.let { lookup[it] }
                if (p != null && p.type == ObjectType.STAR) resolvedWorldCoords[p.id] ?: sunCoord else sunCoord
            }
            val sunDirVec = lightSourceCoord.deltaKmFrom(wCoord).let {
                if (it.lengthSquared() > 1e-6) it.normalized() else Vec3d(0.7, 0.3, 0.6).normalized()
            }

            if (obj.type == ObjectType.BLACK_HOLE || obj.type == ObjectType.QUASAR) {
                drawBlackHole(obj, camRelX, camRelY, camRelZ, renderRadius, canSampleBg = usingSceneFbo && hasBgSnapshot)
            } else {
                drawPlanetOrStar(obj, camRelX, camRelY, camRelZ, renderRadius, sunDirVec, distKm, j2000)
            }
        }

        // ============================================================
        // PASS 3: GPU LUMINANCE METERING, QUARTER-RES HDR BLOOM & ACES COMPOSITE
        // ============================================================
        if (usingSceneFbo) {
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glDisable(GLES30.GL_BLEND)

            val logP = lumLogProg
            val downP = lumDownProg
            if (usingLumFbo && logP != null && downP != null && logP.isValid && downP.isValid) {
                lumFboA.bind()
                if (logP.use()) {
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneFbo.colorTexId)
                    GLES30.glUniform1i(logP.uniform("uSceneTex"), 0)
                    GLES30.glUniform2f(
                        logP.uniform("uTexelSize"),
                        1f / 64f,
                        1f / 64f
                    )
                    quadMesh.draw()
                }
                lumFboB.bind()
                if (downP.use()) {
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lumFboA.colorTexId)
                    GLES30.glUniform1i(downP.uniform("uSourceTex"), 0)
                    GLES30.glUniform2f(downP.uniform("uTexelSize"), 1f / 16f, 1f / 16f)
                    quadMesh.draw()
                }
                lumReadBuffer.clear()
                GLES30.glReadPixels(0, 0, 4, 4, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, lumReadBuffer)
                lumReadBuffer.position(0)
                lumReadBuffer.get(lumReadBytes, 0, 64)
                autoExposure.updateFromRgba4x4(
                    rgbaBytes = lumReadBytes,
                    dtSeconds = dt.toFloat(),
                    autoEnabled = gfx.autoExposureEnabled,
                    manualEv = gfx.manualExposureEv,
                    isFastTraveling = fastTravel.isActive
                )
            } else {
                autoExposure.updateWithoutMetering(
                    dtSeconds = dt.toFloat(),
                    autoEnabled = gfx.autoExposureEnabled,
                    manualEv = gfx.manualExposureEv
                )
            }

            val exposureLinear = autoExposure.currentExposure

            val brightP = bloomBrightProg
            val blurP = bloomBlurProg
            if (usingBloomFbo && brightP != null && blurP != null) {
                // Bright highlight extract
                bloomFboA.bind()
                if (brightP.use()) {
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneFbo.colorTexId)
                    GLES30.glUniform1i(brightP.uniform("uSceneTex"), 0)
                    GLES30.glUniform1f(brightP.uniform("uExposure"), exposureLinear)
                    quadMesh.draw()
                }

                // 3-pass separable Kawase bloom pyramid (A->B->A->B->A) for crisp optical halo around HDR emitters
                if (blurP.use()) {
                    val stepSrcLoc = blurP.uniform("uSourceTex")
                    val stepVecLoc = blurP.uniform("uTexelStep")
                    val passes = floatArrayOf(1.0f, 1.9f, 3.0f)
                    for (mult in passes) {
                        bloomFboB.bind()
                        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomFboA.colorTexId)
                        GLES30.glUniform1i(stepSrcLoc, 0)
                        GLES30.glUniform2f(stepVecLoc, mult / bloomFboA.width, 0f)
                        quadMesh.draw()

                        bloomFboA.bind()
                        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomFboB.colorTexId)
                        GLES30.glUniform2f(stepVecLoc, 0f, mult / bloomFboA.height)
                        quadMesh.draw()
                    }
                }
            }

            // Composite to screen framebuffer 0 with ACES filmic tone mapping
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, viewportW, viewportH)
            val compP = bloomCompositeProg
            if (compP != null && compP.use()) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneFbo.colorTexId)
                GLES30.glUniform1i(compP.uniform("uSceneTex"), 0)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                GLES30.glBindTexture(
                    GLES30.GL_TEXTURE_2D,
                    if (usingBloomFbo) bloomFboA.colorTexId else sceneFbo.colorTexId
                )
                GLES30.glUniform1i(compP.uniform("uBloomTex"), 1)
                GLES30.glUniform1f(
                    compP.uniform("uBloomStrength"),
                    if (usingBloomFbo) 0.36f else 0.0f
                )
                GLES30.glUniform1f(compP.uniform("uExposure"), exposureLinear)
                quadMesh.draw()
            }
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        } else {
            autoExposure.updateWithoutMetering(
                dtSeconds = dt.toFloat(),
                autoEnabled = gfx.autoExposureEnabled,
                manualEv = gfx.manualExposureEv
            )
        }

        // Compute projected screen markers & emit HUD telemetry at ~20 Hz
        telemetryTimer += dt.toFloat()
        if (telemetryTimer >= 0.05f) {
            telemetryTimer = 0f
            val markers = computeScreenMarkers(allActive, resolvedWorldCoords)
            val constLabels = if (overlaySettings.showConstellationLabels) {
                computeConstellationLabels(resolvedWorldCoords)
            } else emptyList()

            val focusObj = lookup[selectedObjectId] ?: lookup[camera.focusObjectId] ?: nearestObj
            val focusCoord = focusObj?.let { resolvedWorldCoords[it.id] ?: it.baseCoord } ?: CosmicCoord.ORIGIN
            val focusDistKm = (camera.coord.distanceKmTo(focusCoord) - (focusObj?.radiusKm ?: 0.0)).coerceAtLeast(0.0)
            val displayedSpeed = max(
                camera.currentVelocityKmPerSec.length(),
                if (fastTravel.isActive) fastTravel.currentVelocityVecKmPerSec.length() else 0.0
            )

            onTelemetry(
                FrameTelemetry(
                    fps = currentFps,
                    j2000Days = j2000,
                    cameraCoord = camera.coord,
                    speedKmPerSec = displayedSpeed,
                    scaleLabel = CosmicFormatter.formatScaleLabel(max(focusDistKm, safeNearestSurfaceKm)),
                    focusDistanceText = CosmicFormatter.formatDistanceKm(focusDistKm),
                    nearestObjectId = nearestObj?.id ?: "sol_earth",
                    fastTravelState = ftState,
                    markers = markers,
                    constellationLabels = constLabels,
                    gpuRendererName = gpuRendererName,
                    exposureEv = autoExposure.currentEv
                )
            )
        }

        // Handle screenshot request if pending
        screenshotCallback?.let { cb ->
            screenshotCallback = null
            val bmp = captureFramebuffer()
            cb(bmp)
        }
    }

    private fun isDeepSkyVolume(type: ObjectType): Boolean =
        type == ObjectType.NEBULA ||
            type == ObjectType.STAR_CLUSTER ||
            type == ObjectType.GALAXY ||
            type == ObjectType.GALAXY_CLUSTER ||
            type == ObjectType.COSMIC_STRUCTURE

    private fun drawSkyStarsAndCatalogStars(allActive: List<AstronomicalObject>, dtSeconds: Double) {
        val gfx = graphicsSettings
        val currentSkyStars = skyStars
        val skyLimit = min(currentSkyStars.size, gfx.starCountLimit)
        val camPc = camera.coord.sectorPc

        val needsStarRebuild = !starVboInitialized ||
            skyLimit != cachedStarCountLimit ||
            allActive.size != cachedCatalogObjectCount ||
            camPc.distanceTo(cachedStarSectorPc) > 0.005

        if (needsStarRebuild) {
            var ptr = 0
            var count = 0
            val camSectorCoord = CosmicCoord(camPc)

            // 1. Procedural all-sky / Milky Way band stars
            for (i in 0 until skyLimit) {
                val st = currentSkyStars[i]
                val starCoord = CosmicCoord.fromEquatorialPc(st.raDeg, st.decDeg, st.distPc)
                val deltaPc = starCoord.deltaPcFrom(camSectorCoord)
                val len = deltaPc.length().coerceAtLeast(1e-6)
                val dir = deltaPc / len
                val skyR = 1400f
                val rgb = CosmicFormatter.kelvinToRgb(st.tempK)
                val magFactor = (4.65f - st.magnitude * 0.54f).coerceIn(0.65f, 4.65f)

                skyStarFloats[ptr++] = (dir.x * skyR).toFloat()
                skyStarFloats[ptr++] = (dir.y * skyR).toFloat()
                skyStarFloats[ptr++] = (dir.z * skyR).toFloat()
                skyStarFloats[ptr++] = rgb[0]
                skyStarFloats[ptr++] = rgb[1]
                skyStarFloats[ptr++] = rgb[2]
                skyStarFloats[ptr++] = magFactor
                count++
            }

            // 2. Real catalog stars + active nearby procedural stars
            for (obj in allActive) {
                if (obj.type != ObjectType.STAR && obj.type != ObjectType.NEUTRON_STAR) continue
                val wCoord = resolvedWorldCoords[obj.id] ?: continue
                val deltaPc = wCoord.deltaPcFrom(camera.coord)
                val distPc = deltaPc.length()
                if (distPc * CosmicConstants.KM_PER_PC < CosmicConstants.KM_PER_AU * 35_000.0) continue

                val dir = deltaPc.normalized()
                val skyR = 1350f
                val rgb = CosmicFormatter.kelvinToRgb(obj.meanTempK ?: 5700.0)
                val appMag = (obj.apparentMagnitude ?: 4.0).toFloat()
                val magSize = (5.4f - appMag * 0.58f).coerceIn(1.2f, 5.4f)

                if (ptr + 7 > skyStarFloats.size) break
                skyStarFloats[ptr++] = (dir.x * skyR).toFloat()
                skyStarFloats[ptr++] = (dir.y * skyR).toFloat()
                skyStarFloats[ptr++] = (dir.z * skyR).toFloat()
                skyStarFloats[ptr++] = rgb[0]
                skyStarFloats[ptr++] = rgb[1]
                skyStarFloats[ptr++] = rgb[2]
                skyStarFloats[ptr++] = magSize
                count++
            }

            val buf = starBuffer ?: return
            buf.clear()
            buf.put(skyStarFloats, 0, count * 7)
            buf.position(0)

            GLES30.glBindVertexArray(starVao)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, starVbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, count * 28, buf, GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 28, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 28, 12)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, 28, 24)
            GLES30.glBindVertexArray(0)

            starStreakMesh.uploadInstances(buf, count)

            cachedStarSectorPc = camPc
            cachedStarCountLimit = skyLimit
            cachedCatalogObjectCount = allActive.size
            cachedStarTotalCount = count
            starVboInitialized = true
        }

        if (cachedStarTotalCount <= 0) return

        val rawVel = if (fastTravel.isActive) fastTravel.currentVelocityVecKmPerSec else camera.currentVelocityKmPerSec
        val velAlpha = (1.0 - kotlin.math.exp(-dtSeconds * 11.0)).coerceIn(0.05, 1.0)
        smoothedVelVec = smoothedVelVec * (1.0 - velAlpha) + rawVel * velAlpha
        if (rawVel.lengthSquared() < 25.0 && smoothedVelVec.lengthSquared() < 25.0) {
            smoothedVelVec = Vec3d.ZERO
        }

        val speedKm = smoothedVelVec.length()
        val velDir = if (speedKm > 1e-4) smoothedVelVec / speedKm else camera.orientation.forward()
        val rawStreak = if (fastTravel.isActive && speedKm > 12_000.0) {
            ((log10(speedKm) - 4.08) / 11.2).toFloat().coerceIn(0f, 1.15f)
        } else if (speedKm > 25_000.0) {
            ((log10(speedKm) - 4.40) / 11.2).toFloat().coerceIn(0f, 1.05f)
        } else {
            0f
        }
        val streakAmount = (rawStreak * gfx.starStreakIntensity).coerceIn(0f, 1.15f)
        val pixelScale = (renderTargetH / 720f).coerceIn(1.0f, 3.0f) * 1.25f

        viewRotMat3[0] = viewMatrix[0]; viewRotMat3[1] = viewMatrix[1]; viewRotMat3[2] = viewMatrix[2]
        viewRotMat3[3] = viewMatrix[4]; viewRotMat3[4] = viewMatrix[5]; viewRotMat3[5] = viewMatrix[6]
        viewRotMat3[6] = viewMatrix[8]; viewRotMat3[7] = viewMatrix[9]; viewRotMat3[8] = viewMatrix[10]

        val streakP = starStreakProg
        if (streakP != null && streakP.isValid && streakP.use()) {
            GLES30.glUniformMatrix4fv(streakP.uniform("uViewProjMatrix"), 1, false, vpMatrix, 0)
            GLES30.glUniformMatrix3fv(streakP.uniform("uViewRotMatrix"), 1, false, viewRotMat3, 0)
            GLES30.glUniform1f(streakP.uniform("uProjScaleX"), projMatrix[0])
            GLES30.glUniform1f(streakP.uniform("uProjScaleY"), projMatrix[5])
            GLES30.glUniform3f(
                streakP.uniform("uWorldVelDir"),
                velDir.x.toFloat(),
                velDir.y.toFloat(),
                velDir.z.toFloat()
            )
            GLES30.glUniform1f(streakP.uniform("uStreakAmount"), streakAmount)
            GLES30.glUniform2f(streakP.uniform("uViewportSize"), renderTargetW.toFloat(), renderTargetH.toFloat())
            GLES30.glUniform1f(streakP.uniform("uPixelScale"), pixelScale)
            GLES30.glUniform1f(streakP.uniform("uStarBrightness"), gfx.starBrightness)
            GLES30.glUniform1f(streakP.uniform("uBloomEnabled"), if (gfx.hdrBloomEnabled) 1f else 0f)

            val coronaTex = texAssets.starCoronaPsfTex
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, coronaTex)
            GLES30.glUniform1i(streakP.uniform("uStarCoronaTex"), 0)
            GLES30.glUniform1f(streakP.uniform("uHasStarTex"), if (coronaTex != 0) 1f else 0f)

            starStreakMesh.drawInstanced(cachedStarTotalCount)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        } else {
            starProg.use()
            GLES30.glUniformMatrix4fv(starProg.uniform("uViewProjMatrix"), 1, false, vpMatrix, 0)
            GLES30.glUniform1f(starProg.uniform("uPixelScale"), pixelScale)
            GLES30.glUniform1f(starProg.uniform("uStarBrightness"), gfx.starBrightness)
            GLES30.glUniform1f(starProg.uniform("uBloomEnabled"), if (gfx.hdrBloomEnabled) 1f else 0f)

            GLES30.glBindVertexArray(starVao)
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, cachedStarTotalCount)
            GLES30.glBindVertexArray(0)
        }
    }

    private fun drawDeepSkyVolumes(allActive: List<AstronomicalObject>, coords: Map<String, CosmicCoord>) {
        val gfx = graphicsSettings
        val galDetail = (gfx.galaxyDetailQuality - adaptiveDetailDrop).coerceIn(1, 3)
        val particleBudget = when (max(gfx.volumetricNebulaDetail, galDetail)) {
            1 -> 420
            2 -> 850
            else -> 1300
        }
        val instBudget = when (galDetail) {
            1 -> 0
            2 -> 140
            else -> 240
        }
        val baseVolDetail = (gfx.volumetricNebulaDetail - adaptiveDetailDrop).coerceIn(1, 3)
        val baseVolSteps = when (baseVolDetail) {
            1 -> 12
            2 -> 18
            else -> 24
        }

        val volP = deepSkyVolProg
        val volModelLoc = volP?.uniform("uModelMatrix") ?: -1
        val volVpLoc = volP?.uniform("uViewProjMatrix") ?: -1
        val volCamRelLoc = volP?.uniform("uCamRelativePos") ?: -1
        val volRadiusLoc = volP?.uniform("uRenderRadius") ?: -1
        val volStyleLoc = volP?.uniform("uDeepStyle") ?: -1
        val volStepsLoc = volP?.uniform("uVolSteps") ?: -1
        val volDetailLoc = volP?.uniform("uVolDetail") ?: -1
        val volCoverageLoc = volP?.uniform("uScreenCoverage") ?: -1
        val volSeedLoc = volP?.uniform("uSeed") ?: -1
        val volArmsLoc = volP?.uniform("uArmCount") ?: -1
        val volDustRingLoc = volP?.uniform("uHasDustRing") ?: -1
        val volAlphaLoc = volP?.uniform("uAlpha") ?: -1
        val volPriLoc = volP?.uniform("uPrimaryColor") ?: -1
        val volSecLoc = volP?.uniform("uSecondaryColor") ?: -1
        val volSpiralTexLoc = volP?.uniform("uGalSpiralTex") ?: -1
        val volEllTexLoc = volP?.uniform("uGalEllTex") ?: -1
        val volNebTexLoc = volP?.uniform("uNebulaTex") ?: -1
        val volHasTexLoc = volP?.uniform("uHasDeepTex") ?: -1

        val pointScaleLoc = galaxyProg.uniform("uPointScale")
        val maxPointPxLoc = galaxyProg.uniform("uMaxPointPx")
        val camRelLoc = galaxyProg.uniform("uCamRelativePos")
        val modelLoc = galaxyProg.uniform("uModelMatrix")
        val alphaLoc = galaxyProg.uniform("uAlpha")
        val vpLoc = galaxyProg.uniform("uViewProjMatrix")

        val hasDeepTex = texAssets.galaxySpiralTex != 0 &&
            texAssets.galaxyEllipticalTex != 0 &&
            texAssets.nebulaFilamentsTex != 0
        val camRightX = viewMatrix[0]
        val camRightY = viewMatrix[4]
        val camRightZ = viewMatrix[8]
        val camUpX = viewMatrix[1]
        val camUpY = viewMatrix[5]
        val camUpZ = viewMatrix[9]

        val fovRad = Math.toRadians(54.0)
        val camFromSolPc = camera.coord.sectorPc.length()
        var newMeshBuildsThisFrame = 0

        for (obj in allActive) {
            if (!isDeepSkyVolume(obj.type)) continue
            val wCoord = coords[obj.id] ?: continue
            val deltaPc = wCoord.deltaPcFrom(camera.coord)
            val distPc = deltaPc.length().coerceAtLeast(1e-6)
            val radiusPc = (obj.radiusKm / CosmicConstants.KM_PER_PC).coerceAtLeast(1e-4)

            val isCosmicWeb = obj.type == ObjectType.COSMIC_STRUCTURE || obj.type == ObjectType.GALAXY_CLUSTER
            if (isCosmicWeb && camFromSolPc < 220_000.0 && obj.id != selectedObjectId) continue
            val webVis = if (!isCosmicWeb || obj.id == selectedObjectId) {
                1f
            } else {
                ((camFromSolPc - 220_000.0) / 1_280_000.0).toFloat().coerceIn(0f, 1f)
            }
            if (webVis < 0.02f) continue

            val isOpenCluster = obj.type == ObjectType.STAR_CLUSTER &&
                (obj.subType.contains("Open", ignoreCase = true) || obj.id in OPEN_CLUSTER_IDS)
            val seed = (obj.id.hashCode().toLong() shl 16) xor obj.proceduralSeed
            var mesh = deepSkyMeshes[obj.id]
            if (mesh == null) {
                if (newMeshBuildsThisFrame >= 3 && obj.id != selectedObjectId) continue
                mesh = DeepSkyCloudFactory.buildForStyle(
                    style = obj.visualStyle,
                    primaryHex = obj.primaryColorHex,
                    secondaryHex = obj.secondaryColorHex,
                    seed = seed,
                    particleCount = if (isOpenCluster) min(particleBudget, 460) else particleBudget,
                    isOpenCluster = isOpenCluster
                )
                deepSkyMeshes[obj.id] = mesh
                newMeshBuildsThisFrame++
            }

            val renderDist: Double
            val renderRadius: Float
            if (distPc < radiusPc) {
                renderRadius = 900f
                renderDist = 900.0 * (distPc / radiusPc)
            } else {
                renderDist = min(distPc, 1100.0)
                val scaleToSky = renderDist / distPc
                renderRadius = (radiusPc * scaleToSky).toFloat().coerceIn(0.4f, 950f)
            }

            val dir = deltaPc / distPc
            val cx = (dir.x * renderDist).toFloat()
            val cy = (dir.y * renderDist).toFloat()
            val cz = (dir.z * renderDist).toFloat()

            Matrix.setIdentityM(modelMatrix, 0)
            val tiltX = if (obj.id == "gal_milky_way") 62.87f else ((obj.id.hashCode() % 65) + 15).toFloat()
            val tiltZ = if (obj.id == "gal_milky_way") -18.0f else (((obj.id.hashCode() shr 8) % 50) - 25).toFloat()
            Matrix.rotateM(modelMatrix, 0, tiltX, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, tiltZ, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, renderRadius, renderRadius, renderRadius)

            val angularSize = radiusPc / distPc
            val screenCoverage = if (distPc < radiusPc) {
                1.0f
            } else {
                ((2.0 * kotlin.math.atan(angularSize)) / fovRad).toFloat().coerceIn(0f, 1.4f)
            }
            val alpha = ((0.35f + angularSize.toFloat() * 4.5f).coerceIn(0.28f, 0.85f)) * webVis

            val deepStyleInt = when (obj.visualStyle) {
                VisualStyle.GALAXY_SPIRAL -> 0
                VisualStyle.GALAXY_BARRED -> 1
                VisualStyle.GALAXY_ELLIPTICAL -> 2
                VisualStyle.GALAXY_IRREGULAR -> 3
                VisualStyle.NEBULA_EMISSION, VisualStyle.NEBULA_REFLECTION, VisualStyle.NEBULA_DARK -> 4
                VisualStyle.NEBULA_PLANETARY -> 5
                VisualStyle.NEBULA_SUPERNOVA -> 6
                VisualStyle.GALAXY_LENTICULAR -> 7
                VisualStyle.GALAXY_RING -> 8
                VisualStyle.GALAXY_MERGER -> 9
                VisualStyle.COSMIC_FILAMENT -> 10
                VisualStyle.COSMIC_VOID -> 11
                else -> -1
            }

            val useVolumetric = deepStyleInt >= 0 &&
                volP != null &&
                volP.isValid &&
                (angularSize > 0.0025 || obj.id == selectedObjectId)

            if (useVolumetric && volP != null && volP.use()) {
                val pRgb = hexToRgb(obj.primaryColorHex)
                val sRgb = hexToRgb(obj.secondaryColorHex)
                val armCount = if (obj.id == "gal_milky_way" || obj.id == "gal_andromeda") {
                    2f
                } else {
                    (2 + abs(obj.id.hashCode() % 3)).toFloat()
                }
                val volAlpha = (if (obj.id == "gal_milky_way" && distPc < radiusPc) {
                    (0.36f + 0.50f * (distPc / radiusPc).toFloat()).coerceIn(0.36f, 0.86f)
                } else {
                    (0.65f + angularSize.toFloat() * 2.5f).coerceIn(0.65f, 1.0f)
                }) * webVis

                val effectiveVolSteps = when {
                    screenCoverage > 0.78f -> min(baseVolSteps, if (baseVolDetail >= 3) 18 else 14)
                    screenCoverage > 0.45f -> min(baseVolSteps, if (baseVolDetail >= 3) 20 else 16)
                    else -> baseVolSteps
                }

                GLES30.glEnable(GLES30.GL_CULL_FACE)
                GLES30.glCullFace(GLES30.GL_FRONT)
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texAssets.galaxySpiralTex)
                GLES30.glUniform1i(volSpiralTexLoc, 0)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texAssets.galaxyEllipticalTex)
                GLES30.glUniform1i(volEllTexLoc, 1)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texAssets.nebulaFilamentsTex)
                GLES30.glUniform1i(volNebTexLoc, 2)
                GLES30.glUniform1f(volHasTexLoc, if (hasDeepTex) 1f else 0f)

                GLES30.glUniformMatrix4fv(volModelLoc, 1, false, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(volVpLoc, 1, false, vpMatrix, 0)
                GLES30.glUniform3f(volCamRelLoc, cx, cy, cz)
                GLES30.glUniform1f(volRadiusLoc, renderRadius)
                GLES30.glUniform1i(volStyleLoc, deepStyleInt)
                GLES30.glUniform1i(volStepsLoc, effectiveVolSteps)
                GLES30.glUniform1i(volDetailLoc, baseVolDetail)
                GLES30.glUniform1f(volCoverageLoc, screenCoverage)
                GLES30.glUniform1f(volSeedLoc, (obj.id.hashCode() and 0xFFF).toFloat())
                GLES30.glUniform1f(volArmsLoc, armCount)
                GLES30.glUniform1f(volDustRingLoc, if (obj.id == "gal_sombrero" || obj.id == "gal_cen_a") 1f else 0f)
                GLES30.glUniform1f(volAlphaLoc, volAlpha)
                GLES30.glUniform3f(volPriLoc, pRgb[0], pRgb[1], pRgb[2])
                GLES30.glUniform3f(volSecLoc, sRgb[0], sRgb[1], sRgb[2])
                sphereMesh.draw()

                GLES30.glDisable(GLES30.GL_CULL_FACE)
                GLES30.glCullFace(GLES30.GL_BACK)
            }

            val instP = galaxyInstProg
            if (instBudget > 0 &&
                instP != null &&
                instP.isValid &&
                (angularSize > 0.0022 || obj.id == selectedObjectId) &&
                instP.use()
            ) {
                val instMesh = instancedClusterMeshes.getOrPut(obj.id) {
                    DeepSkyCloudFactory.buildInstancedClusters(
                        style = obj.visualStyle,
                        primaryHex = obj.primaryColorHex,
                        secondaryHex = obj.secondaryColorHex,
                        seed = seed,
                        instanceCount = if (obj.type == ObjectType.STAR_CLUSTER) 48 else 240,
                        isOpenCluster = isOpenCluster
                    )
                }
                val baseInstCount = if (obj.type == ObjectType.STAR_CLUSTER) {
                    min(instBudget, if (isOpenCluster) 24 else 42)
                } else {
                    instBudget
                }
                val instCount = if (screenCoverage > 0.78f) (baseInstCount * 0.65f).toInt() else baseInstCount
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
                GLES30.glUniformMatrix4fv(instP.uniform("uModelMatrix"), 1, false, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(instP.uniform("uViewProjMatrix"), 1, false, vpMatrix, 0)
                GLES30.glUniform3f(instP.uniform("uCamRelativePos"), cx, cy, cz)
                GLES30.glUniform1f(instP.uniform("uRenderRadius"), renderRadius)
                GLES30.glUniform3f(instP.uniform("uCamRight"), camRightX, camRightY, camRightZ)
                GLES30.glUniform3f(instP.uniform("uCamUp"), camUpX, camUpY, camUpZ)
                GLES30.glUniform1f(
                    instP.uniform("uAlpha"),
                    when {
                        obj.type == ObjectType.STAR_CLUSTER -> alpha * 0.44f
                        useVolumetric -> alpha * 0.42f
                        else -> alpha * 0.70f
                    }
                )
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texAssets.starCoronaPsfTex)
                GLES30.glUniform1i(instP.uniform("uStarCoronaTex"), 0)
                GLES30.glUniform1f(instP.uniform("uHasStarTex"), if (texAssets.starCoronaPsfTex != 0) 1f else 0f)
                instMesh.drawInstanced(instCount)
            }

            if (galaxyProg.use()) {
                val baseMaxPx = if (obj.type == ObjectType.STAR_CLUSTER) {
                    (renderTargetH * 0.013f).coerceIn(9f, 18f)
                } else {
                    (renderTargetH * 0.022f).coerceIn(14f, 34f)
                }
                val maxPointPx = if (screenCoverage > 0.70f) baseMaxPx * 0.75f else baseMaxPx
                val drawCount = when {
                    useVolumetric && obj.id == "gal_milky_way" && distPc < radiusPc * 0.85 ->
                        (mesh.vertexCount * 0.25f).toInt().coerceAtLeast(64)
                    useVolumetric && screenCoverage > 0.75f ->
                        (mesh.vertexCount * 0.50f).toInt().coerceAtLeast(120)
                    useVolumetric && screenCoverage > 0.40f ->
                        (mesh.vertexCount * 0.72f).toInt().coerceAtLeast(160)
                    else -> mesh.vertexCount
                }

                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
                GLES30.glUniformMatrix4fv(vpLoc, 1, false, vpMatrix, 0)
                GLES30.glUniformMatrix4fv(modelLoc, 1, false, modelMatrix, 0)
                GLES30.glUniform3f(camRelLoc, cx, cy, cz)
                GLES30.glUniform1f(pointScaleLoc, (renderRadius * renderTargetH * 0.065f).coerceIn(36f, 920f))
                GLES30.glUniform1f(maxPointPxLoc, maxPointPx)
                val spriteAlpha = if (useVolumetric) alpha * 0.56f else if (obj.type == ObjectType.STAR_CLUSTER) alpha * 0.78f else alpha
                GLES30.glUniform1f(alphaLoc, spriteAlpha)
                mesh.draw(drawCount)
            }
        }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
    }

    private fun drawScientificSkyOverlays(coords: Map<String, CosmicCoord>) {
        val ov = overlaySettings
        lineProg.use()
        GLES30.glUniformMatrix4fv(lineProg.uniform("uViewProjMatrix"), 1, false, vpMatrix, 0)
        val colorLoc = lineProg.uniform("uColor")

        // Constellation Stick Figures
        if (ov.showConstellationLines) {
            var vCount = 0
            for (seg in DeepSpaceCatalog.constellations) {
                val c1 = coords[seg.startStarId] ?: continue
                val c2 = coords[seg.endStarId] ?: continue
                val d1 = c1.deltaPcFrom(camera.coord).normalized()
                val d2 = c2.deltaPcFrom(camera.coord).normalized()
                if (vCount * 3 + 6 >= gridScratch.size) break
                val skyR = 1320f
                gridScratch[vCount * 3] = (d1.x * skyR).toFloat()
                gridScratch[vCount * 3 + 1] = (d1.y * skyR).toFloat()
                gridScratch[vCount * 3 + 2] = (d1.z * skyR).toFloat()
                vCount++
                gridScratch[vCount * 3] = (d2.x * skyR).toFloat()
                gridScratch[vCount * 3 + 1] = (d2.y * skyR).toFloat()
                gridScratch[vCount * 3 + 2] = (d2.z * skyR).toFloat()
                vCount++
            }
            GLES30.glUniform4f(colorLoc, 0.22f, 0.74f, 0.97f, 0.32f)
            lineBatch.drawLines(gridScratch, vCount)
        }

        // Celestial Equatorial Grid
        if (ov.showCelestialGrid) {
            drawSphereGrid(colorLoc, tiltDeg = 0f, r = 0.28f, g = 0.56f, b = 0.88f, a = 0.18f)
        }

        // Ecliptic Plane (~23.44 deg tilted relative to equatorial)
        if (ov.showEclipticPlane) {
            drawSphereGrid(colorLoc, tiltDeg = 23.44f, r = 0.96f, g = 0.62f, b = 0.04f, a = 0.24f, equatorOnly = true)
        }

        // Galactic Plane (~62.87 deg inclination to celestial equator)
        if (ov.showGalacticPlane) {
            drawSphereGrid(colorLoc, tiltDeg = 62.87f, r = 0.65f, g = 0.55f, b = 0.98f, a = 0.25f, equatorOnly = true)
        }
    }

    private fun drawSphereGrid(
        colorLoc: Int,
        tiltDeg: Float,
        r: Float,
        g: Float,
        b: Float,
        a: Float,
        equatorOnly: Boolean = false
    ) {
        GLES30.glUniform4f(colorLoc, r, g, b, a)
        val skyR = 1300f
        val tiltRad = Math.toRadians(tiltDeg.toDouble())
        val cosT = cos(tiltRad)
        val sinT = sin(tiltRad)
        val latAngles = if (equatorOnly) listOf(0.0) else listOf(-60.0, -30.0, 0.0, 30.0, 60.0)

        for (lat in latAngles) {
            val decRad = Math.toRadians(lat)
            val y0 = sin(decRad)
            val rad = cos(decRad)
            var ptr = 0
            val segs = 64
            for (i in 0..segs) {
                val ra = 2.0 * PI * i / segs
                val x0 = rad * cos(ra)
                val z0 = rad * sin(ra)
                val yr = y0 * cosT - z0 * sinT
                val zr = y0 * sinT + z0 * cosT
                gridScratch[ptr++] = (x0 * skyR).toFloat()
                gridScratch[ptr++] = (yr * skyR).toFloat()
                gridScratch[ptr++] = (zr * skyR).toFloat()
            }
            lineBatch.drawLineStrip(gridScratch, segs + 1)
        }
    }

    private fun drawOrbitLines(
        allActive: List<AstronomicalObject>,
        lookup: Map<String, AstronomicalObject>,
        coords: Map<String, CosmicCoord>,
        unitKm: Double
    ) {
        lineProg.use()
        GLES30.glUniformMatrix4fv(lineProg.uniform("uViewProjMatrix"), 1, false, vpMatrix, 0)
        val colorLoc = lineProg.uniform("uColor")

        for (obj in allActive) {
            if (!obj.hasKeplerOrbit) continue
            val parent = obj.parentId?.let { lookup[it] } ?: continue
            val parentCoord = coords[parent.id] ?: continue
            val camDistToParent = camera.coord.distanceKmTo(parentCoord)
            val orbitRadiusKm = obj.semiMajorAxisKm ?: continue
            // Hide moon orbits when far out in deep space, hide planet orbits when inside planetary atmosphere
            if (obj.type == ObjectType.MOON && camDistToParent > orbitRadiusKm * 35.0) continue
            if (camDistToParent < orbitRadiusKm * 0.01 && obj.type != ObjectType.MOON) continue

            val pts = OrbitalMechanics.sampleOrbitPathKm(obj, segments = 72)
            if (pts.isEmpty()) continue

            var ptr = 0
            for (pt in pts) {
                val worldPt = parentCoord.offsetByKm(pt)
                val dKm = worldPt.deltaKmFrom(camera.coord)
                val rawDist = dKm.length() / unitKm
                val clampLimit = 9_500.0
                val scaledDist = if (rawDist > clampLimit) {
                    clampLimit + log10(rawDist / clampLimit) * 350.0
                } else rawDist
                val dir = if (dKm.lengthSquared() > 1e-6) dKm.normalized() else Vec3d.UNIT_X
                orbitScratch[ptr++] = (dir.x * scaledDist).toFloat()
                orbitScratch[ptr++] = (dir.y * scaledDist).toFloat()
                orbitScratch[ptr++] = (dir.z * scaledDist).toFloat()
            }

            val isSelected = (obj.id == selectedObjectId)
            if (isSelected) {
                GLES30.glUniform4f(colorLoc, 0.22f, 0.74f, 0.97f, 0.72f)
            } else if (obj.type == ObjectType.MOON) {
                GLES30.glUniform4f(colorLoc, 0.58f, 0.64f, 0.75f, 0.25f)
            } else {
                GLES30.glUniform4f(colorLoc, 0.32f, 0.52f, 0.80f, 0.34f)
            }
            lineBatch.drawLineStrip(orbitScratch, pts.size)
        }
    }

    private fun drawPlanetOrStar(
        obj: AstronomicalObject,
        camRelX: Float,
        camRelY: Float,
        camRelZ: Float,
        renderRadius: Float,
        sunDir: Vec3d,
        distKm: Double,
        j2000Days: Double
    ) {
        val rotDeg = obj.rotationPeriodHours?.let { periodH ->
            if (abs(periodH) > 0.001) (((j2000Days * 24.0) / periodH) * 360.0 % 360.0).toFloat() else 0f
        } ?: (simTimeAccum * 4f)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.rotateM(modelMatrix, 0, obj.axialTiltDeg.toFloat(), 0f, 0f, 1f)
        Matrix.rotateM(modelMatrix, 0, rotDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, renderRadius, renderRadius, renderRadius)

        val pRgb = hexToRgb(obj.primaryColorHex)
        val sRgb = hexToRgb(obj.secondaryColorHex)
        val aRgb = hexToRgb(obj.atmosphereColorHex)

        val styleInt = when (obj.visualStyle) {
            VisualStyle.EARTH -> 0
            VisualStyle.MERCURY_ROCKY, VisualStyle.MOON_CRATERED -> 1
            VisualStyle.VENUS_HAZE -> 2
            VisualStyle.MARS_RUST -> 3
            VisualStyle.JUPITER_BANDED -> 4
            VisualStyle.SATURN_BANDED -> 5
            VisualStyle.URANUS_ICE -> 6
            VisualStyle.NEPTUNE_STORM -> 7
            VisualStyle.ICE_DWARF -> 8
            VisualStyle.EXO_OCEAN -> 9
            VisualStyle.STAR_PLASMA -> 10
            VisualStyle.EXO_LAVA -> 11
            VisualStyle.WHITE_DWARF -> 13
            VisualStyle.PULSAR_MAGNETOSPHERE -> 14
            VisualStyle.EXO_DESERT -> 15
            else -> 12
        }

        val effectiveSurfaceDetail = (graphicsSettings.surfaceDetailQuality - adaptiveDetailDrop).coerceIn(1, 3)
        val objSeed = (obj.id.hashCode() and 0xFFF).toFloat()
        val altRatio = (distKm / obj.radiusKm).toFloat().coerceAtLeast(1.001f)
        val planetScreenCoverage = ((2.0 * kotlin.math.atan(obj.radiusKm / distKm.coerceAtLeast(obj.radiusKm))) / Math.toRadians(54.0))
            .toFloat()
            .coerceIn(0f, 1.5f)

        val tiltRad = Math.toRadians(obj.axialTiltDeg)
        val ringNormalX = (-sin(tiltRad)).toFloat()
        val ringNormalY = cos(tiltRad).toFloat()
        val ringNormalZ = 0f
        val innerFactor = obj.ringInnerRadiusFactor.coerceAtLeast(1.05f)
        val outerFactor = obj.ringOuterRadiusFactor.coerceAtLeast(innerFactor + 0.1f)
        val hasPlanetTex = texAssets.planetDetailTex != 0 && texAssets.planetBiomeLutTex != 0

        val bodyIdentity = when (obj.id) {
            "sol_earth" -> 1
            "sol_moon" -> 2
            "sol_mars" -> 3
            "sol_jupiter" -> 4
            "sol_saturn" -> 5
            "sol_uranus" -> 6
            "sol_neptune" -> 7
            "sol_pluto" -> 8
            "sol_europa" -> 9
            "sol_io" -> 10
            "sol_titan" -> 11
            "sol_mercury" -> 12
            "sol_venus" -> 13
            else -> 0
        }
        val geoTex = when (bodyIdentity) {
            1 -> texAssets.earthGeophyTex
            2 -> texAssets.moonMariaTex
            3 -> texAssets.marsAlbedoTex
            else -> 0
        }

        // 1. Solid Sphere Pass
        val planetP = planetProg
        if (planetP != null && planetP.use()) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texAssets.planetDetailTex)
            GLES30.glUniform1i(planetP.uniform("uPlanetDetailTex"), 0)

            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texAssets.planetBiomeLutTex)
            GLES30.glUniform1i(planetP.uniform("uBiomeLut"), 1)

            GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texAssets.planetRingsTex)
            GLES30.glUniform1i(planetP.uniform("uPlanetRingsTex"), 2)

            GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, geoTex)
            GLES30.glUniform1i(planetP.uniform("uPlanetGeoTex"), 3)

            GLES30.glUniform1f(planetP.uniform("uHasTexAssets"), if (hasPlanetTex) 1f else 0f)
            GLES30.glUniform1f(planetP.uniform("uHasGeoTex"), if (geoTex != 0) 1f else 0f)
            GLES30.glUniform1f(planetP.uniform("uHasRings"), if (obj.hasRings) 1f else 0f)
            GLES30.glUniform3f(planetP.uniform("uRingNormal"), ringNormalX, ringNormalY, ringNormalZ)
            GLES30.glUniform1f(planetP.uniform("uRingInner"), innerFactor)
            GLES30.glUniform1f(planetP.uniform("uRingOuter"), outerFactor)
            GLES30.glUniform1f(planetP.uniform("uPlanetRadiusRender"), renderRadius)

            GLES30.glUniformMatrix4fv(planetP.uniform("uModelMatrix"), 1, false, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(planetP.uniform("uViewProjMatrix"), 1, false, vpMatrix, 0)
            GLES30.glUniform3f(planetP.uniform("uCamRelativePos"), camRelX, camRelY, camRelZ)
            GLES30.glUniform1i(planetP.uniform("uStyle"), styleInt)
            GLES30.glUniform1i(planetP.uniform("uBodyIdentity"), bodyIdentity)
            GLES30.glUniform1i(planetP.uniform("uSurfaceDetail"), effectiveSurfaceDetail)
            GLES30.glUniform1f(planetP.uniform("uTime"), simTimeAccum)
            GLES30.glUniform1f(planetP.uniform("uSeed"), objSeed)
            GLES30.glUniform1f(planetP.uniform("uCloudsEnabled"), if (graphicsSettings.cloudLayerEnabled) 1f else 0f)
            GLES30.glUniform1f(planetP.uniform("uCamDistRatio"), altRatio)
            GLES30.glUniform1f(planetP.uniform("uScreenCoverage"), planetScreenCoverage)
            GLES30.glUniform3f(planetP.uniform("uSunDir"), sunDir.x.toFloat(), sunDir.y.toFloat(), sunDir.z.toFloat())
            GLES30.glUniform3f(planetP.uniform("uPrimaryColor"), pRgb[0], pRgb[1], pRgb[2])
            GLES30.glUniform3f(planetP.uniform("uSecondaryColor"), sRgb[0], sRgb[1], sRgb[2])
            GLES30.glUniform3f(planetP.uniform("uAtmoColor"), aRgb[0], aRgb[1], aRgb[2])
            sphereMesh.draw()
        }

        // 2. Dedicated Floating 3D Cloud Layer Pass (Earth & Oceanic Exoplanets when close enough to resolve)
        val hasDistinctCloudDeck = graphicsSettings.cloudLayerEnabled &&
            altRatio < 36.0f &&
            (obj.visualStyle == VisualStyle.EARTH || obj.visualStyle == VisualStyle.EXO_OCEAN)
        val cloudP = cloudProg
        if (hasDistinctCloudDeck && cloudP != null && cloudP.use()) {
            val cloudScale = 1.0085f
            GLES30.glDepthMask(false)
            GLES30.glCullFace(if (altRatio < cloudScale) GLES30.GL_FRONT else GLES30.GL_BACK)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.rotateM(modelMatrix, 0, obj.axialTiltDeg.toFloat(), 0f, 0f, 1f)
            Matrix.rotateM(modelMatrix, 0, rotDeg, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, renderRadius * cloudScale, renderRadius * cloudScale, renderRadius * cloudScale)

            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texAssets.planetCloudsTex)
            GLES30.glUniform1i(cloudP.uniform("uPlanetCloudsTex"), 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texAssets.planetRingsTex)
            GLES30.glUniform1i(cloudP.uniform("uPlanetRingsTex"), 1)
            GLES30.glUniform1f(cloudP.uniform("uHasTexAssets"), if (texAssets.planetCloudsTex != 0) 1f else 0f)
            GLES30.glUniform1f(cloudP.uniform("uHasRings"), if (obj.hasRings) 1f else 0f)
            GLES30.glUniform3f(cloudP.uniform("uRingNormal"), ringNormalX, ringNormalY, ringNormalZ)
            GLES30.glUniform1f(cloudP.uniform("uRingInner"), innerFactor)
            GLES30.glUniform1f(cloudP.uniform("uRingOuter"), outerFactor)
            GLES30.glUniform1f(cloudP.uniform("uPlanetRadiusRender"), renderRadius)

            GLES30.glUniformMatrix4fv(cloudP.uniform("uModelMatrix"), 1, false, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(cloudP.uniform("uViewProjMatrix"), 1, false, vpMatrix, 0)
            GLES30.glUniform3f(cloudP.uniform("uCamRelativePos"), camRelX, camRelY, camRelZ)
            GLES30.glUniform1f(cloudP.uniform("uTime"), simTimeAccum)
            GLES30.glUniform1f(cloudP.uniform("uSeed"), objSeed)
            GLES30.glUniform1i(cloudP.uniform("uSurfaceDetail"), effectiveSurfaceDetail)
            GLES30.glUniform1f(cloudP.uniform("uCamDistRatio"), altRatio)
            GLES30.glUniform3f(cloudP.uniform("uSunDir"), sunDir.x.toFloat(), sunDir.y.toFloat(), sunDir.z.toFloat())
            GLES30.glUniform3f(cloudP.uniform("uAtmoColor"), aRgb[0], aRgb[1], aRgb[2])
            sphereMesh.draw()

            GLES30.glCullFace(GLES30.GL_BACK)
            GLES30.glDepthMask(true)
        }

        // 3. Rayleigh/Mie Atmospheric Scattering & Stellar Corona / Magnetosphere Shell Pass
        val effectiveAtmoDensity = when {
            obj.type == ObjectType.NEUTRON_STAR || obj.visualStyle == VisualStyle.PULSAR_MAGNETOSPHERE ->
                max(obj.atmosphereDensity, 0.55f)
            obj.visualStyle == VisualStyle.WHITE_DWARF ->
                max(obj.atmosphereDensity, 0.38f)
            else -> obj.atmosphereDensity
        }
        if (effectiveAtmoDensity > 0.02f && graphicsSettings.atmosphereQuality > 0) {
            val atmoScale: Float
            val rimFalloff: Float
            val atmoIntensity: Float
            when {
                obj.type == ObjectType.NEUTRON_STAR || obj.visualStyle == VisualStyle.PULSAR_MAGNETOSPHERE -> {
                    atmoScale = 1.18f; rimFalloff = 1.95f; atmoIntensity = 1.35f
                }
                obj.visualStyle == VisualStyle.WHITE_DWARF -> {
                    atmoScale = 1.10f; rimFalloff = 2.40f; atmoIntensity = 1.18f
                }
                obj.type == ObjectType.STAR -> {
                    atmoScale = 1.13f; rimFalloff = 2.30f; atmoIntensity = 1.10f
                }
                obj.visualStyle == VisualStyle.VENUS_HAZE -> {
                    atmoScale = 1.060f; rimFalloff = 2.35f; atmoIntensity = 1.05f
                }
                obj.visualStyle == VisualStyle.EARTH || obj.visualStyle == VisualStyle.EXO_OCEAN -> {
                    atmoScale = 1.046f; rimFalloff = 2.95f; atmoIntensity = 0.92f
                }
                obj.visualStyle == VisualStyle.JUPITER_BANDED ||
                    obj.visualStyle == VisualStyle.SATURN_BANDED ||
                    obj.visualStyle == VisualStyle.URANUS_ICE ||
                    obj.visualStyle == VisualStyle.NEPTUNE_STORM -> {
                    atmoScale = 1.038f; rimFalloff = 3.05f; atmoIntensity = 0.88f
                }
                else -> {
                    atmoScale = 1.032f; rimFalloff = 3.45f; atmoIntensity = 0.78f
                }
            }
            val altitudeHaze = (1f - ((altRatio - 1.002f) / 0.35f)).coerceIn(0f, 1f)

            GLES30.glDepthMask(false)
            GLES30.glCullFace(if (altRatio < atmoScale) GLES30.GL_FRONT else GLES30.GL_BACK)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.scaleM(modelMatrix, 0, renderRadius * atmoScale, renderRadius * atmoScale, renderRadius * atmoScale)

            atmoProg.use()
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texAssets.atmoOpticalDepthLutTex)
            GLES30.glUniform1i(atmoProg.uniform("uAtmoOpticalLut"), 0)
            GLES30.glUniform1f(atmoProg.uniform("uHasAtmoLut"), if (texAssets.atmoOpticalDepthLutTex != 0) 1f else 0f)

            GLES30.glUniformMatrix4fv(atmoProg.uniform("uModelMatrix"), 1, false, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(atmoProg.uniform("uViewProjMatrix"), 1, false, vpMatrix, 0)
            GLES30.glUniform3f(atmoProg.uniform("uCamRelativePos"), camRelX, camRelY, camRelZ)
            GLES30.glUniform3f(atmoProg.uniform("uSunDir"), sunDir.x.toFloat(), sunDir.y.toFloat(), sunDir.z.toFloat())
            GLES30.glUniform3f(atmoProg.uniform("uAtmoColor"), aRgb[0], aRgb[1], aRgb[2])
            GLES30.glUniform1f(atmoProg.uniform("uDensity"), effectiveAtmoDensity)
            GLES30.glUniform1f(atmoProg.uniform("uAltitudeHaze"), altitudeHaze)
            GLES30.glUniform1f(atmoProg.uniform("uRimFalloff"), rimFalloff)
            GLES30.glUniform1f(atmoProg.uniform("uAtmoIntensity"), atmoIntensity)
            GLES30.glUniform1i(atmoProg.uniform("uQuality"), graphicsSettings.atmosphereQuality)
            sphereMesh.draw()

            GLES30.glCullFace(GLES30.GL_BACK)
            GLES30.glDepthMask(true)
        }

        // 4. Planetary Rings Pass (Saturn, Uranus, Neptune, Jupiter, procedural ringed worlds)
        if (obj.hasRings) {
            val rp = ringProg
            if (rp != null && rp.use()) {
                GLES30.glDisable(GLES30.GL_CULL_FACE)
                GLES30.glDepthMask(false)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.rotateM(modelMatrix, 0, obj.axialTiltDeg.toFloat(), 0f, 0f, 1f)
                Matrix.scaleM(modelMatrix, 0, renderRadius, renderRadius, renderRadius)

                val ringRgb = hexToRgb(obj.ringColorHex)
                val ringOpacity = when (obj.visualStyle) {
                    VisualStyle.SATURN_BANDED -> 0.94f
                    VisualStyle.URANUS_ICE -> 0.42f
                    VisualStyle.NEPTUNE_STORM -> 0.28f
                    VisualStyle.JUPITER_BANDED -> 0.18f
                    else -> 0.78f
                }

                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texAssets.planetRingsTex)
                GLES30.glUniform1i(rp.uniform("uPlanetRingsTex"), 0)
                GLES30.glUniform1f(rp.uniform("uHasRingTex"), if (texAssets.planetRingsTex != 0) 1f else 0f)

                GLES30.glUniformMatrix4fv(rp.uniform("uModelMatrix"), 1, false, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(rp.uniform("uViewProjMatrix"), 1, false, vpMatrix, 0)
                GLES30.glUniform3f(rp.uniform("uCamRelativePos"), camRelX, camRelY, camRelZ)
                GLES30.glUniform1f(rp.uniform("uRingInner"), innerFactor)
                GLES30.glUniform1f(rp.uniform("uRingOuter"), outerFactor)
                GLES30.glUniform3f(rp.uniform("uRingColor"), ringRgb[0], ringRgb[1], ringRgb[2])
                GLES30.glUniform3f(rp.uniform("uSunDir"), sunDir.x.toFloat(), sunDir.y.toFloat(), sunDir.z.toFloat())
                GLES30.glUniform1f(rp.uniform("uPlanetRadiusRender"), renderRadius)
                GLES30.glUniform1f(rp.uniform("uRingOpacity"), ringOpacity)
                ringMesh.draw()

                GLES30.glDepthMask(true)
                GLES30.glEnable(GLES30.GL_CULL_FACE)
            }
        }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    private fun drawBlackHole(
        obj: AstronomicalObject,
        camRelX: Float,
        camRelY: Float,
        camRelZ: Float,
        renderRadius: Float,
        canSampleBg: Boolean
    ) {
        val bhP = bhProg ?: return
        if (!bhP.isValid) return

        var bgTexBound = false
        if (canSampleBg && bgSnapshotFbo.isComplete && sceneFbo.isComplete) {
            GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, sceneFbo.fboId)
            GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, bgSnapshotFbo.fboId)
            GLES30.glBlitFramebuffer(
                0, 0, sceneFbo.width, sceneFbo.height,
                0, 0, bgSnapshotFbo.width, bgSnapshotFbo.height,
                GLES30.GL_COLOR_BUFFER_BIT,
                GLES30.GL_LINEAR
            )
            sceneFbo.bind()
            bgTexBound = true
        }

        val boundFactor = 8.8f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.scaleM(
            modelMatrix,
            0,
            renderRadius * boundFactor,
            renderRadius * boundFactor,
            renderRadius * boundFactor
        )

        val tiltDeg = if (abs(obj.axialTiltDeg) > 1.0) obj.axialTiltDeg else 23.0
        val tiltRad = Math.toRadians(tiltDeg)
        val yawRad = Math.toRadians(((obj.id.hashCode() and 0xFF) % 180).toDouble())
        val diskNormal = Vec3d(
            sin(yawRad) * sin(tiltRad),
            cos(tiltRad),
            cos(yawRad) * sin(tiltRad)
        ).normalized()
        val refVec = if (abs(diskNormal.y) < 0.9) Vec3d.UNIT_Y else Vec3d.UNIT_X
        val diskRight = refVec.cross(diskNormal).normalized()
        val diskFwd = diskNormal.cross(diskRight).normalized()

        val geodesicSteps = when {
            graphicsSettings.blackHoleLensingQuality <= 1 && adaptiveDetailDrop > 0 -> 16
            graphicsSettings.blackHoleLensingQuality <= 1 -> 20
            graphicsSettings.blackHoleLensingQuality == 2 && adaptiveDetailDrop > 0 -> 20
            graphicsSettings.blackHoleLensingQuality == 2 -> 28
            graphicsSettings.blackHoleLensingQuality == 3 && adaptiveDetailDrop > 0 -> 30
            graphicsSettings.blackHoleLensingQuality == 3 -> 36
            else -> if (adaptiveDetailDrop > 0) 36 else 44
        }

        val bhVariant = when {
            obj.type == ObjectType.QUASAR ||
                obj.visualStyle == VisualStyle.QUASAR_AGN ||
                obj.id in setOf("bh_ton618", "bh_phoenix_a", "bh_oj287", "bh_cen_a", "bh_3c273", "bh_cygnus_a") ||
                obj.subType.contains("Quasar", ignoreCase = true) ||
                obj.subType.contains("Blazar", ignoreCase = true) -> 3
            obj.id.contains("gaia_bh", ignoreCase = true) ||
                obj.subType.contains("Quiet", ignoreCase = true) -> 0
            obj.id == "bh_sgra" || obj.id == "bh_m87" -> 2
            else -> 1
        }
        val camDistRs = (sqrt(camRelX * camRelX + camRelY * camRelY + camRelZ * camRelZ) / max(renderRadius, 1e-5f))
            .coerceIn(3f, 60f)

        val pRgb = hexToRgb(obj.primaryColorHex)
        val sRgb = hexToRgb(obj.secondaryColorHex)

        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_FRONT)
        GLES30.glDepthMask(false)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        if (bhP.use()) {
            GLES30.glUniformMatrix4fv(bhP.uniform("uModelMatrix"), 1, false, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(bhP.uniform("uViewProjMatrix"), 1, false, vpMatrix, 0)
            GLES30.glUniform3f(bhP.uniform("uCamRelativePos"), camRelX, camRelY, camRelZ)
            GLES30.glUniform1f(bhP.uniform("uBoundFactor"), boundFactor)
            GLES30.glUniform1f(bhP.uniform("uTime"), simTimeAccum)
            GLES30.glUniform1f(bhP.uniform("uRsRender"), renderRadius)
            GLES30.glUniform1f(bhP.uniform("uCamDistRs"), camDistRs)
            GLES30.glUniform3f(bhP.uniform("uPrimaryColor"), pRgb[0], pRgb[1], pRgb[2])
            GLES30.glUniform3f(bhP.uniform("uSecondaryColor"), sRgb[0], sRgb[1], sRgb[2])
            GLES30.glUniform3f(
                bhP.uniform("uDiskNormal"),
                diskNormal.x.toFloat(),
                diskNormal.y.toFloat(),
                diskNormal.z.toFloat()
            )
            GLES30.glUniform3f(
                bhP.uniform("uDiskRight"),
                diskRight.x.toFloat(),
                diskRight.y.toFloat(),
                diskRight.z.toFloat()
            )
            GLES30.glUniform3f(
                bhP.uniform("uDiskFwd"),
                diskFwd.x.toFloat(),
                diskFwd.y.toFloat(),
                diskFwd.z.toFloat()
            )
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(
                GLES30.GL_TEXTURE_2D,
                if (bgTexBound) bgSnapshotFbo.colorTexId else 0
            )
            GLES30.glUniform1i(bhP.uniform("uBgTex"), 0)
            GLES30.glUniform1f(bhP.uniform("uHasBgTex"), if (bgTexBound) 1f else 0f)

            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texAssets.blackHoleLensingLutTex)
            GLES30.glUniform1i(bhP.uniform("uLensingLut"), 1)
            GLES30.glUniform1f(
                bhP.uniform("uHasLensingLut"),
                if (texAssets.blackHoleLensingLutTex != 0) 1f else 0f
            )

            GLES30.glUniform1i(bhP.uniform("uSteps"), geodesicSteps)
            GLES30.glUniform1i(
                bhP.uniform("uDopplerEnabled"),
                if (graphicsSettings.blackHoleLensingQuality >= 2) 1 else 0
            )
            GLES30.glUniform1i(bhP.uniform("uVariant"), bhVariant)
            sphereMesh.draw()
        }

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glDepthMask(true)
    }

    private fun computeScreenMarkers(
        allActive: List<AstronomicalObject>,
        coords: Map<String, CosmicCoord>
    ): List<ScreenMarker> {
        val result = ArrayList<ScreenMarker>(40)
        val inVec = FloatArray(4)
        val outVec = FloatArray(4)
        val showLabels = overlaySettings.showObjectLabels

        for (obj in allActive) {
            val isSelected = obj.id == selectedObjectId
            if (!showLabels && !isSelected) continue
            val wCoord = coords[obj.id] ?: continue
            val deltaPc = wCoord.deltaPcFrom(camera.coord)
            val distPc = deltaPc.length()
            val distKm = wCoord.distanceKmTo(camera.coord)

            // Filter overcrowded moon labels when far away
            if (obj.type == ObjectType.MOON && distKm > 8_000_000.0 && !isSelected) continue
            if (obj.isProcedural && !isSelected && obj.type == ObjectType.STAR && distPc > 25.0) continue

            val dir = if (distPc > 1e-12) deltaPc / distPc else {
                val dKm = wCoord.deltaKmFrom(camera.coord)
                if (dKm.lengthSquared() > 1e-9) dKm.normalized() else continue
            }

            inVec[0] = (dir.x * 100.0).toFloat()
            inVec[1] = (dir.y * 100.0).toFloat()
            inVec[2] = (dir.z * 100.0).toFloat()
            inVec[3] = 1f
            Matrix.multiplyMV(outVec, 0, vpMatrix, 0, inVec, 0)
            if (!outVec[3].isFinite() || outVec[3] <= 0.01f) continue // behind camera or invalid

            val ndcX = outVec[0] / outVec[3]
            val ndcY = outVec[1] / outVec[3]
            if (!ndcX.isFinite() || !ndcY.isFinite()) continue
            if (ndcX < -1.05f || ndcX > 1.05f || ndcY < -1.05f || ndcY > 1.05f) continue

            val sx = (ndcX + 1f) * 0.5f
            val sy = (1f - ndcY) * 0.5f
            if (!sx.isFinite() || !sy.isFinite()) continue

            result.add(
                ScreenMarker(
                    objectId = obj.id,
                    name = obj.name,
                    type = obj.type,
                    screenXNorm = sx,
                    screenYNorm = sy,
                    distanceText = CosmicFormatter.formatDistanceKm((distKm - obj.radiusKm).coerceAtLeast(0.0)),
                    isSelected = isSelected,
                    isProcedural = obj.isProcedural
                )
            )
            if (result.size >= 45) break
        }
        return result
    }

    private fun computeConstellationLabels(coords: Map<String, CosmicCoord>): List<ConstellationLabel> {
        val grouped = DeepSpaceCatalog.constellations.groupBy { it.constellationName }
        val labels = ArrayList<ConstellationLabel>(grouped.size)
        val inVec = FloatArray(4)
        val outVec = FloatArray(4)

        for ((name, segs) in grouped) {
            var sumDir = Vec3d.ZERO
            var count = 0
            for (seg in segs) {
                val c = coords[seg.startStarId] ?: continue
                sumDir += c.deltaPcFrom(camera.coord).normalized()
                count++
            }
            if (count == 0) continue
            val avg = sumDir.normalized()
            inVec[0] = (avg.x * 100.0).toFloat()
            inVec[1] = (avg.y * 100.0).toFloat()
            inVec[2] = (avg.z * 100.0).toFloat()
            inVec[3] = 1f
            Matrix.multiplyMV(outVec, 0, vpMatrix, 0, inVec, 0)
            if (!outVec[3].isFinite() || outVec[3] <= 0.01f) continue
            val ndcX = outVec[0] / outVec[3]
            val ndcY = outVec[1] / outVec[3]
            if (!ndcX.isFinite() || !ndcY.isFinite()) continue
            if (abs(ndcX) > 0.95f || abs(ndcY) > 0.95f) continue
            val sx = (ndcX + 1f) * 0.5f
            val sy = (1f - ndcY) * 0.5f
            if (sx.isFinite() && sy.isFinite()) {
                labels.add(ConstellationLabel(name, sx, sy))
            }
        }
        return labels
    }

    private fun captureFramebuffer(): Bitmap {
        val w = viewportW
        val h = viewportH
        val buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        val raw = IntArray(w * h)
        buf.asIntBuffer().get(raw)
        val flipped = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val rgba = raw[y * w + x]
                // Convert ABGR (little-endian RGBA) -> ARGB
                val r = rgba and 0xFF
                val g = (rgba ushr 8) and 0xFF
                val b = (rgba ushr 16) and 0xFF
                val a = (rgba ushr 24) and 0xFF
                flipped[(h - 1 - y) * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(flipped, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun hexToRgb(hex: Long): FloatArray = floatArrayOf(
        ((hex shr 16) and 0xFF) / 255f,
        ((hex shr 8) and 0xFF) / 255f,
        (hex and 0xFF) / 255f
    )

    companion object {
        private val OPEN_CLUSTER_IDS = setOf(
            "cl_pleiades",
            "cl_hyades",
            "cl_beehive",
            "cl_double_h",
            "cl_double_chi",
            "cl_m11",
            "cl_m6",
            "cl_m7",
            "cl_jewel_box",
            "cl_coathanger",
            "cl_ngc869",
            "cl_ngc884"
        )
    }
}
