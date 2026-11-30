package com.example.renderer

import android.opengl.GLES30
import android.util.Log

/**
 * Reusable OpenGL ES 3.0 offscreen render target (RGBA8 texture + optional 24-bit depth RBO).
 * Used for resolution-scaled scene rendering and quarter-resolution HDR bloom/glare passes.
 */
class OffscreenFbo(private val label: String) {
    var fboId: Int = 0
        private set
    var colorTexId: Int = 0
        private set
    private var depthRboId: Int = 0

    var width: Int = 0
        private set
    var height: Int = 0
        private set
    var isComplete: Boolean = false
        private set
    var isHdrHalfFloat: Boolean = false
        private set
    private var halfFloatFallback: Boolean = false

    fun ensureSize(
        targetWidth: Int,
        targetHeight: Int,
        withDepth: Boolean,
        preferHalfFloat: Boolean = false
    ): Boolean {
        val w = targetWidth.coerceAtLeast(1)
        val h = targetHeight.coerceAtLeast(1)
        val wantHalfFloat = preferHalfFloat && !halfFloatFallback
        if (isComplete &&
            w == width &&
            h == height &&
            withDepth == (depthRboId != 0) &&
            wantHalfFloat == isHdrHalfFloat
        ) {
            return true
        }

        if (wantHalfFloat && allocate(w, h, withDepth, useHalfFloat = true)) {
            return true
        }
        if (wantHalfFloat) {
            halfFloatFallback = true
            Log.w("AstralisGL", "OffscreenFbo '$label' half-float unsupported on GPU, falling back to RGBA8")
        }
        return allocate(w, h, withDepth, useHalfFloat = false)
    }

    private fun allocate(w: Int, h: Int, withDepth: Boolean, useHalfFloat: Boolean): Boolean {
        release()
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) {
            // Drain any stale GL error before checking allocation
        }

        val fbos = IntArray(1)
        val texs = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        GLES30.glGenTextures(1, texs, 0)
        fboId = fbos[0]
        colorTexId = texs[0]
        if (fboId == 0 || colorTexId == 0) {
            release()
            return false
        }

        val internalFmt = if (useHalfFloat) GLES30.GL_RGBA16F else GLES30.GL_RGBA8
        val pixelType = if (useHalfFloat) GLES30.GL_HALF_FLOAT else GLES30.GL_UNSIGNED_BYTE

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, colorTexId)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D,
            0,
            internalFmt,
            w,
            h,
            0,
            GLES30.GL_RGBA,
            pixelType,
            null
        )
        val texErr = GLES30.glGetError()
        if (texErr != GLES30.GL_NO_ERROR) {
            Log.w("AstralisGL", "OffscreenFbo '$label' texImage2D error 0x${texErr.toString(16)} (${w}x$h halfFloat=$useHalfFloat)")
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            release()
            return false
        }
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER,
            GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D,
            colorTexId,
            0
        )

        if (withDepth) {
            val rbos = IntArray(1)
            GLES30.glGenRenderbuffers(1, rbos, 0)
            depthRboId = rbos[0]
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, depthRboId)
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, w, h)
            val rboErr = GLES30.glGetError()
            if (rboErr != GLES30.GL_NO_ERROR) {
                Log.w("AstralisGL", "OffscreenFbo '$label' depth RBO error 0x${rboErr.toString(16)} (${w}x$h)")
                GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, 0)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                release()
                return false
            }
            GLES30.glFramebufferRenderbuffer(
                GLES30.GL_FRAMEBUFFER,
                GLES30.GL_DEPTH_ATTACHMENT,
                GLES30.GL_RENDERBUFFER,
                depthRboId
            )
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, 0)
        }

        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)

        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            Log.e(
                "AstralisGL",
                "OffscreenFbo '$label' incomplete (halfFloat=$useHalfFloat): 0x${status.toString(16)} (${w}x$h)"
            )
            release()
            return false
        }

        width = w
        height = h
        isComplete = true
        isHdrHalfFloat = useHalfFloat
        return true
    }

    fun bind() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glViewport(0, 0, width, height)
    }

    fun release() {
        if (depthRboId != 0) {
            GLES30.glDeleteRenderbuffers(1, intArrayOf(depthRboId), 0)
            depthRboId = 0
        }
        if (colorTexId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(colorTexId), 0)
            colorTexId = 0
        }
        if (fboId != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
            fboId = 0
        }
        width = 0
        height = 0
        isComplete = false
        isHdrHalfFloat = false
    }
}
