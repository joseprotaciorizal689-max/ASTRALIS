package com.example.renderer

import android.content.Context
import android.opengl.GLSurfaceView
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
import kotlin.math.atan2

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
    private var requestedResolutionScale: Float = 1.0f
    private var lastAppliedW: Int = -1
    private var lastAppliedH: Int = -1
    private var isFixedSizeActive: Boolean = false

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
        setEGLConfigChooser(8, 8, 8, 8, 24, 0)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun updateResolutionScale(scale: Float) {
        val clamped = scale.coerceIn(0.60f, 1.0f)
        if (kotlin.math.abs(clamped - requestedResolutionScale) > 0.01f) {
            requestedResolutionScale = clamped
            if (width > 0 && height > 0) {
                applyResolutionScale(width, height)
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            applyResolutionScale(w, h)
        }
    }

    private fun applyResolutionScale(viewW: Int, viewH: Int) {
        if (requestedResolutionScale >= 0.99f) {
            if (isFixedSizeActive) {
                holder.setSizeFromLayout()
                isFixedSizeActive = false
                lastAppliedW = viewW
                lastAppliedH = viewH
            }
        } else {
            val targetW = (viewW * requestedResolutionScale).toInt().coerceAtLeast(320)
            val targetH = (viewH * requestedResolutionScale).toInt().coerceAtLeast(320)
            if (!isFixedSizeActive || targetW != lastAppliedW || targetH != lastAppliedH) {
                holder.setFixedSize(targetW, targetH)
                isFixedSizeActive = true
                lastAppliedW = targetW
                lastAppliedH = targetH
            }
        }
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
