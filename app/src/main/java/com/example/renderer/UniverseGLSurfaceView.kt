package com.example.renderer

import android.content.Context
import android.opengl.EGL14
import android.opengl.GLSurfaceView
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.data.ControlSettings
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import kotlin.math.atan2

internal data class EglConfigCandidate(
    val redSize: Int,
    val greenSize: Int,
    val blueSize: Int,
    val alphaSize: Int,
    val depthSize: Int,
    val stencilSize: Int,
    val renderableType: Int,
    val surfaceType: Int,
    val caveats: Int
)

internal object EglConfigSelector {
    private const val EGL_OPENGL_ES2_BIT = 0x0004
    private const val EGL_OPENGL_ES3_BIT_KHR = 0x0040

    fun scoreCandidate(c: EglConfigCandidate): Int {
        if ((c.surfaceType and EGL10.EGL_WINDOW_BIT) == 0) return -1
        val supportsEs = (c.renderableType and (EGL_OPENGL_ES2_BIT or EGL_OPENGL_ES3_BIT_KHR)) != 0
        if (!supportsEs) return -1

        var score = 0
        // Prefer hardware-accelerated / non-slow configs when available, while still keeping SwiftShader/slow as valid fallback
        if (c.caveats == EGL10.EGL_NONE) score += 100_000
        // Prefer ES3 bit if advertised
        if ((c.renderableType and EGL_OPENGL_ES3_BIT_KHR) != 0) score += 10_000
        // Depth buffer priority: >= 24 > >= 16 > > 0
        score += when {
            c.depthSize >= 24 -> 50_000
            c.depthSize >= 16 -> 30_000
            c.depthSize > 0 -> 10_000
            else -> 0
        }
        // Color bit-depth priority: 8888 > 8880 > 5650 > others
        score += when {
            c.redSize >= 8 && c.greenSize >= 8 && c.blueSize >= 8 && c.alphaSize >= 8 -> 5_000
            c.redSize >= 8 && c.greenSize >= 8 && c.blueSize >= 8 -> 3_500
            c.redSize >= 5 && c.greenSize >= 6 && c.blueSize >= 5 -> 2_000
            else -> (c.redSize + c.greenSize + c.blueSize + c.alphaSize) * 40
        }
        // Prefer minimal wasted stencil overhead
        score -= c.stencilSize.coerceAtMost(16) * 5
        return score
    }

    fun selectBestIndex(candidates: List<EglConfigCandidate>): Int {
        var bestIdx = -1
        var bestScore = -1
        for (i in candidates.indices) {
            val s = scoreCandidate(candidates[i])
            if (s > bestScore) {
                bestScore = s
                bestIdx = i
            }
        }
        return bestIdx
    }
}

private class ResilientEglConfigChooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        val numConfigs = IntArray(1)
        val filterAttribs = intArrayOf(
            EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
            EGL10.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL10.EGL_NONE
        )
        if (!egl.eglChooseConfig(display, filterAttribs, null, 0, numConfigs) || numConfigs[0] <= 0) {
            // Broadest fallback query: enumerate all configs on display
            if (!egl.eglGetConfigs(display, null, 0, numConfigs) || numConfigs[0] <= 0) {
                throw IllegalArgumentException("No EGL configs available on display")
            }
            val allConfigs = arrayOfNulls<EGLConfig>(numConfigs[0])
            egl.eglGetConfigs(display, allConfigs, numConfigs[0], numConfigs)
            return pickBest(egl, display, allConfigs)
                ?: throw IllegalArgumentException("No usable window EGL config found")
        }

        val configs = arrayOfNulls<EGLConfig>(numConfigs[0])
        if (!egl.eglChooseConfig(display, filterAttribs, configs, configs.size, numConfigs) || numConfigs[0] <= 0) {
            throw IllegalArgumentException("eglChooseConfig failed to retrieve configs")
        }
        return pickBest(egl, display, configs.copyOf(numConfigs[0]))
            ?: throw IllegalArgumentException("No matching OpenGL ES EGL config found")
    }

    private fun pickBest(egl: EGL10, display: EGLDisplay, configs: Array<EGLConfig?>): EGLConfig? {
        val validConfigs = configs.filterNotNull()
        if (validConfigs.isEmpty()) return null
        val candidates = validConfigs.map { cfg ->
            EglConfigCandidate(
                redSize = getAttrib(egl, display, cfg, EGL10.EGL_RED_SIZE),
                greenSize = getAttrib(egl, display, cfg, EGL10.EGL_GREEN_SIZE),
                blueSize = getAttrib(egl, display, cfg, EGL10.EGL_BLUE_SIZE),
                alphaSize = getAttrib(egl, display, cfg, EGL10.EGL_ALPHA_SIZE),
                depthSize = getAttrib(egl, display, cfg, EGL10.EGL_DEPTH_SIZE),
                stencilSize = getAttrib(egl, display, cfg, EGL10.EGL_STENCIL_SIZE),
                renderableType = getAttrib(egl, display, cfg, EGL10.EGL_RENDERABLE_TYPE),
                surfaceType = getAttrib(egl, display, cfg, EGL10.EGL_SURFACE_TYPE),
                caveats = getAttrib(egl, display, cfg, EGL10.EGL_CONFIG_CAVEAT)
            )
        }
        val bestIdx = EglConfigSelector.selectBestIndex(candidates)
        val chosenIdx = if (bestIdx >= 0) bestIdx else 0
        val chosen = candidates[chosenIdx]
        Log.i(
            "AstralisGL",
            "Chosen EGLConfig R=${chosen.redSize} G=${chosen.greenSize} B=${chosen.blueSize} A=${chosen.alphaSize} D=${chosen.depthSize} S=${chosen.stencilSize}"
        )
        return validConfigs[chosenIdx]
    }

    private fun getAttrib(egl: EGL10, display: EGLDisplay, config: EGLConfig, attrib: Int): Int {
        val value = IntArray(1)
        return if (egl.eglGetConfigAttrib(display, config, attrib, value)) value[0] else 0
    }
}

/**
 * Interactive touch-enabled OpenGL ES 3.0 GLSurfaceView supporting:
 * - 1-finger drag to orbit / free-look
 * - 2-finger pinch to zoom / fly forward-back
 * - 2-finger twist to roll camera
 * - Tap to select any astronomical body
 * - Double-tap to smoothly focus & orbit
 */
class UniverseGLSurfaceView(
    context: Context,
    private val renderer: UniverseRenderer,
    private val getControls: () -> ControlSettings,
    private val getCurrentMinRadiusKm: () -> Double,
    private val onTapSelect: (normX: Float, normY: Float) -> Unit,
    private val onDoubleTapFocus: (normX: Float, normY: Float) -> Unit
) : GLSurfaceView(context) {

    private var lastTwistAngleRad: Float? = null

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onScroll(
            e1: MotionEvent?,
            e2: MotionEvent,
            distanceX: Float,
            distanceY: Float
        ): Boolean {
            if (e2.pointerCount > 1) return false
            val ctrl = getControls()
            val sens = ctrl.cameraSensitivity * 0.0028
            val ySign = if (ctrl.invertY) -1.0 else 1.0
            renderer.camera.addLookRotation(
                deltaYawRad = -distanceX * sens,
                deltaPitchRad = -distanceY * sens * ySign
            )
            return true
        }

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            val nx = (e.x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
            val ny = (e.y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
            onTapSelect(nx, ny)
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            val nx = (e.x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
            val ny = (e.y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
            onDoubleTapFocus(nx, ny)
            return true
        }
    })

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val ctrl = getControls()
            val rawFactor = 1.0 / detector.scaleFactor.toDouble().coerceIn(0.6, 1.6)
            val adjusted = 1.0 + (rawFactor - 1.0) * ctrl.zoomSensitivity
            renderer.camera.applyZoom(adjusted, getCurrentMinRadiusKm())
            return true
        }
    })

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(ResilientEglConfigChooser())
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun updateResolutionScale(scale: Float) {
        // Internal resolution scaling is applied dynamically via UniverseRenderer's offscreen Scene FBO
        // so slider adjustments never recreate the native SurfaceHolder buffers.
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        // Two-finger twist roll
        if (event.pointerCount == 2) {
            val dx = event.getX(1) - event.getX(0)
            val dy = event.getY(1) - event.getY(0)
            val angle = atan2(dy, dx)
            val prev = lastTwistAngleRad
            if (prev != null) {
                var diff = angle - prev
                if (diff > Math.PI) diff -= (2.0 * Math.PI).toFloat()
                if (diff < -Math.PI) diff += (2.0 * Math.PI).toFloat()
                if (kotlin.math.abs(diff) < 0.35f) {
                    renderer.camera.addLookRotation(0.0, 0.0, diff.toDouble() * 0.85)
                }
            }
            lastTwistAngleRad = angle
        } else {
            lastTwistAngleRad = null
        }
        return true
    }
}

@Composable
fun UniverseViewport(
    renderer: UniverseRenderer,
    getControls: () -> ControlSettings,
    getCurrentMinRadiusKm: () -> Double,
    resolutionScale: Float,
    onTapSelect: (Float, Float) -> Unit,
    onDoubleTapFocus: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val glView = remember {
        UniverseGLSurfaceView(
            context = context,
            renderer = renderer,
            getControls = getControls,
            getCurrentMinRadiusKm = getCurrentMinRadiusKm,
            onTapSelect = onTapSelect,
            onDoubleTapFocus = onDoubleTapFocus
        )
    }

    DisposableEffect(lifecycleOwner, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView.onPause()
        }
    }

    AndroidView(
        factory = { glView },
        update = { view -> view.updateResolutionScale(resolutionScale) },
        modifier = modifier
    )
}
