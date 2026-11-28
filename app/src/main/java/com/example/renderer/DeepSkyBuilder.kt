package com.example.renderer

import android.opengl.GLES30
import com.example.core.astronomy.VisualStyle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Generates GPU VBO particle clouds (position, RGB, point size, sprite kind) for resolved stars,
 * H-II emission knots, globular clusters, and cosmic web filaments paired with the volumetric shader.
 */
class ParticleCloudMesh(val vertexCount: Int, private val data: FloatArray) {
    private val vao = IntArray(1)
    private val vbo = IntArray(1)
    private var uploaded = false

    fun draw() {
        if (!uploaded) {
            val buf = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            buf.put(data).position(0)
            GLES30.glGenVertexArrays(1, vao, 0)
            GLES30.glGenBuffers(1, vbo, 0)
            GLES30.glBindVertexArray(vao[0])
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf, GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 32, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 32, 12)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, 32, 24)
            GLES30.glEnableVertexAttribArray(3)
            GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, 32, 28)
            GLES30.glBindVertexArray(0)
            uploaded = true
        }
        GLES30.glBindVertexArray(vao[0])
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, vertexCount)
        GLES30.glBindVertexArray(0)
    }
}

object DeepSkyCloudFactory {

    private fun hexToRgb(hex: Long): FloatArray = floatArrayOf(
        ((hex shr 16) and 0xFF) / 255f,
        ((hex shr 8) and 0xFF) / 255f,
        (hex and 0xFF) / 255f
    )

    fun buildForStyle(
        style: VisualStyle,
        primaryHex: Long,
        secondaryHex: Long,
        seed: Long,
        particleCount: Int = 900
    ): ParticleCloudMesh {
        val rng = Random(seed)
        val c1 = hexToRgb(primaryHex)
        val c2 = hexToRgb(secondaryHex)
        val data = FloatArray(particleCount * 8)
        var ptr = 0

        for (i in 0 until particleCount) {
            var x = 0f
            var y = 0f
            var z = 0f
            var r = c1[0]
            var g = c1[1]
            var b = c1[2]
            var size = 2.5f
            var kind = 0f // 0 = volumetric cloudlet, 1 = crisp star/H-II knot, 2 = cosmic filament

            when (style) {
                VisualStyle.GALAXY_SPIRAL, VisualStyle.GALAXY_BARRED -> {
                    val isBulge = i < particleCount * 0.24
                    if (isBulge) {
                        val rad = rng.nextFloat().let { it * it } * 0.26f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        x = rad * sin(phi) * cos(theta)
                        y = rad * cos(phi) * 0.45f
                        z = rad * sin(phi) * sin(theta)
                        r = 1.0f; g = 0.87f; b = 0.65f
                        kind = if (rng.nextFloat() < 0.55f) 1f else 0f
                        size = if (kind > 0.5f) 1.6f + rng.nextFloat() * 1.8f else 3.2f + rng.nextFloat() * 2.8f
                    } else {
                        val armCount = 2 + (kotlin.math.abs(seed % 3)).toInt()
                        val arm = i % armCount
                        val t = 0.10f + rng.nextFloat() * 0.88f
                        val barOffset = if (style == VisualStyle.GALAXY_BARRED && t < 0.30f) 0.16f else 0f
                        val angle = arm * (2.0 * PI / armCount).toFloat() + ln(t + 0.10f) * 3.15f + barOffset
                        val spread = (0.035f + t * 0.12f) * (rng.nextFloat() - 0.5f) * 2f
                        val thick = (0.05f * (1.0f - t * 0.70f)) * (rng.nextFloat() - 0.5f)
                        x = (t * cos(angle) + spread)
                        y = thick
                        z = (t * sin(angle) + spread)
                        val pinkKnot = rng.nextFloat() < 0.18f
                        if (pinkKnot) {
                            r = 0.98f; g = 0.42f; b = 0.72f
                            kind = 1f
                            size = 2.4f + rng.nextFloat() * 2.4f
                        } else {
                            val blend = t
                            r = c2[0] * (1f - blend) + c1[0] * blend
                            g = c2[1] * (1f - blend) + c1[1] * blend
                            b = c2[2] * (1f - blend) + c1[2] * blend
                            kind = if (rng.nextFloat() < 0.45f) 1f else 0f
                            size = if (kind > 0.5f) 1.4f + rng.nextFloat() * 1.8f else 2.6f + rng.nextFloat() * 2.6f
                        }
                    }
                }
                VisualStyle.GALAXY_ELLIPTICAL -> {
                    val u = rng.nextFloat().let { it * it }
                    val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                    val phi = acos(2f * rng.nextFloat() - 1f)
                    x = u * sin(phi) * cos(theta)
                    y = u * cos(phi) * 0.72f
                    z = u * sin(phi) * sin(theta)
                    r = c1[0]; g = c1[1]; b = c1[2]
                    kind = if (rng.nextFloat() < 0.45f) 1f else 0f
                    size = if (kind > 0.5f) 1.5f + (1f - u) * 1.8f else 2.8f + (1f - u) * 3.2f
                }
                VisualStyle.GALAXY_IRREGULAR -> {
                    val clump = i % 5
                    val cx = ((clump * 37) % 10 - 5) * 0.11f
                    val cy = ((clump * 53) % 10 - 5) * 0.06f
                    val cz = ((clump * 71) % 10 - 5) * 0.11f
                    x = cx + (rng.nextFloat() - 0.5f) * 0.55f
                    y = cy + (rng.nextFloat() - 0.5f) * 0.35f
                    z = cz + (rng.nextFloat() - 0.5f) * 0.55f
                    val blend = rng.nextFloat()
                    r = c1[0] * blend + c2[0] * (1f - blend)
                    g = c1[1] * blend + c2[1] * (1f - blend)
                    b = c1[2] * blend + c2[2] * (1f - blend)
                    kind = if (rng.nextFloat() < 0.40f) 1f else 0f
                    size = 2.0f + rng.nextFloat() * 2.8f
                }
                VisualStyle.NEBULA_PLANETARY -> {
                    val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                    val phi = (rng.nextFloat() - 0.5f) * 1.35f
                    val shellR = 0.58f + (rng.nextFloat() - 0.5f) * 0.22f
                    x = shellR * cos(phi) * cos(theta)
                    y = shellR * sin(phi) * 0.85f
                    z = shellR * cos(phi) * sin(theta)
                    val isCoreStar = i < 12
                    if (isCoreStar) {
                        x *= 0.08f; y *= 0.08f; z *= 0.08f
                        r = 0.90f; g = 0.97f; b = 1.0f
                        kind = 1f
                        size = 4.0f
                    } else {
                        val inner = (shellR < 0.56f)
                        r = if (inner) c1[0] else c2[0]
                        g = if (inner) c1[1] else c2[1]
                        b = if (inner) c1[2] else c2[2]
                        kind = if (rng.nextFloat() < 0.15f) 1f else 0f
                        size = 4.2f + rng.nextFloat() * 4.0f
                    }
                }
                VisualStyle.NEBULA_EMISSION, VisualStyle.NEBULA_REFLECTION, VisualStyle.NEBULA_SUPERNOVA -> {
                    val lobe = i % 4
                    val ang = lobe * 1.57f + rng.nextFloat() * 0.85f
                    val dist = 0.10f + rng.nextFloat() * 0.82f
                    val wobble = sin(dist * 7f + ang * 2f) * 0.20f
                    x = cos(ang) * dist + (rng.nextFloat() - 0.5f) * 0.38f
                    y = wobble + (rng.nextFloat() - 0.5f) * 0.48f
                    z = sin(ang) * dist + (rng.nextFloat() - 0.5f) * 0.38f
                    val embeddedStar = rng.nextFloat() < 0.22f
                    if (embeddedStar) {
                        r = 0.92f; g = 0.96f; b = 1.0f
                        kind = 1f
                        size = 1.8f + rng.nextFloat() * 2.2f
                    } else {
                        val blend = rng.nextFloat()
                        r = c1[0] * blend + c2[0] * (1f - blend)
                        g = c1[1] * blend + c2[1] * (1f - blend)
                        b = c1[2] * blend + c2[2] * (1f - blend)
                        kind = 0f
                        size = 4.5f + rng.nextFloat() * 5.0f
                    }
                }
                VisualStyle.STAR_CLUSTER -> {
                    // Dense King-profile globular or open cluster of crisp stars
                    val rad = rng.nextFloat().let { it * it * it } * 0.92f
                    val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                    val phi = acos(2f * rng.nextFloat() - 1f)
                    x = rad * sin(phi) * cos(theta)
                    y = rad * cos(phi)
                    z = rad * sin(phi) * sin(theta)
                    val blend = rng.nextFloat()
                    r = c1[0] * blend + c2[0] * (1f - blend)
                    g = c1[1] * blend + c2[1] * (1f - blend)
                    b = c1[2] * blend + c2[2] * (1f - blend)
                    kind = if (rng.nextFloat() < 0.88f) 1f else 0f
                    size = if (kind > 0.5f) 1.5f + (1f - rad) * 2.6f else 4.2f
                }
                else -> {
                    // Cosmic Filament / Void shell
                    val branch = i % 6
                    val t = rng.nextFloat()
                    val dirX = cos(branch * 1.05f)
                    val dirY = sin(branch * 1.7f) * 0.6f
                    val dirZ = sin(branch * 1.05f)
                    val scatter = 0.16f
                    x = dirX * t + (rng.nextFloat() - 0.5f) * scatter
                    y = dirY * t + (rng.nextFloat() - 0.5f) * scatter
                    z = dirZ * t + (rng.nextFloat() - 0.5f) * scatter
                    if (style == VisualStyle.COSMIC_VOID) {
                        val n = sqrt(x * x + y * y + z * z).coerceAtLeast(0.1f)
                        x = (x / n) * (0.85f + rng.nextFloat() * 0.15f)
                        y = (y / n) * (0.85f + rng.nextFloat() * 0.15f)
                        z = (z / n) * (0.85f + rng.nextFloat() * 0.15f)
                    }
                    r = c1[0] * (1f - t) + c2[0] * t
                    g = c1[1] * (1f - t) + c2[1] * t
                    b = c1[2] * (1f - t) + c2[2] * t
                    kind = 2f
                    size = 2.8f + rng.nextFloat() * 2.6f
                }
            }

            data[ptr++] = x
            data[ptr++] = y
            data[ptr++] = z
            data[ptr++] = r
            data[ptr++] = g
            data[ptr++] = b
            data[ptr++] = size
            data[ptr++] = kind
        }
        return ParticleCloudMesh(particleCount, data)
    }
}
