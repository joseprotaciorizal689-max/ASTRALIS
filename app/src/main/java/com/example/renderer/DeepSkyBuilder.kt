package com.example.renderer

import android.opengl.GLES30
import com.example.core.astronomy.VisualStyle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Generates GPU VBO particle clouds for 3D Spiral/Elliptical/Barred Galaxies, Volumetric Nebulae,
 * Globular Clusters, and Cosmic Web Filaments—avoiding flat billboard substitutes.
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
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 28, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 28, 12)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, 28, 24)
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
        val data = FloatArray(particleCount * 7)
        var ptr = 0

        for (i in 0 until particleCount) {
            var x = 0f
            var y = 0f
            var z = 0f
            var r = c1[0]
            var g = c1[1]
            var b = c1[2]
            var size = 2.5f

            when (style) {
                VisualStyle.GALAXY_SPIRAL, VisualStyle.GALAXY_BARRED -> {
                    val isBulge = i < particleCount * 0.22
                    if (isBulge) {
                        val rad = rng.nextFloat().let { it * it } * 0.24f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = (rng.nextFloat() - 0.5f) * PI.toFloat()
                        x = rad * cos(phi) * cos(theta)
                        y = rad * sin(phi) * 0.52f
                        z = rad * cos(phi) * sin(theta)
                        r = 1.0f; g = 0.88f; b = 0.68f
                        size = 3.6f + rng.nextFloat() * 3.0f
                    } else {
                        val armCount = 2 + (kotlin.math.abs(seed % 3)).toInt()
                        val arm = i % armCount
                        val t = 0.08f + rng.nextFloat() * 0.92f
                        val barOffset = if (style == VisualStyle.GALAXY_BARRED && t < 0.28f) 0.14f else 0f
                        val angle = arm * (2.0 * PI / armCount).toFloat() + ln(t + 0.12f) * 3.1f + barOffset
                        val spread = (0.04f + t * 0.14f) * (rng.nextFloat() - 0.5f) * 2f
                        val thick = (0.07f * (1.0f - t * 0.65f)) * (rng.nextFloat() - 0.5f)
                        x = (t * cos(angle) + spread)
                        y = thick
                        z = (t * sin(angle) + spread)
                        val pinkKnot = rng.nextFloat() < 0.14f
                        if (pinkKnot) {
                            r = 0.96f; g = 0.45f; b = 0.72f
                            size = 3.2f + rng.nextFloat() * 2.5f
                        } else {
                            val blend = t
                            r = c2[0] * (1f - blend) + c1[0] * blend
                            g = c2[1] * (1f - blend) + c1[1] * blend
                            b = c2[2] * (1f - blend) + c1[2] * blend
                            size = 1.8f + rng.nextFloat() * 2.6f
                        }
                    }
                }
                VisualStyle.GALAXY_ELLIPTICAL -> {
                    val u = rng.nextFloat().let { it * it }
                    val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                    val phi = kotlin.math.acos(2f * rng.nextFloat() - 1f)
                    x = u * sin(phi) * cos(theta)
                    y = u * cos(phi) * 0.74f
                    z = u * sin(phi) * sin(theta)
                    r = c1[0]; g = c1[1]; b = c1[2]
                    size = 2.6f + (1f - u) * 3.5f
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
                    size = 2.5f + rng.nextFloat() * 3.0f
                }
                VisualStyle.NEBULA_PLANETARY -> {
                    // Glowing toroidal / bipolar shell
                    val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                    val phi = (rng.nextFloat() - 0.5f) * 1.4f
                    val shellR = 0.65f + (rng.nextFloat() - 0.5f) * 0.25f
                    x = shellR * cos(phi) * cos(theta)
                    y = shellR * sin(phi) * 0.85f
                    z = shellR * cos(phi) * sin(theta)
                    val inner = (shellR < 0.62f)
                    r = if (inner) c1[0] else c2[0]
                    g = if (inner) c1[1] else c2[1]
                    b = if (inner) c1[2] else c2[2]
                    size = 5.5f + rng.nextFloat() * 4.5f
                }
                VisualStyle.NEBULA_EMISSION, VisualStyle.NEBULA_REFLECTION, VisualStyle.NEBULA_SUPERNOVA -> {
                    // Multi-lobed 3D filamentary gas cloud
                    val lobe = i % 4
                    val ang = lobe * 1.57f + rng.nextFloat() * 0.8f
                    val dist = 0.15f + rng.nextFloat() * 0.82f
                    val wobble = sin(dist * 7f + ang * 2f) * 0.22f
                    x = cos(ang) * dist + (rng.nextFloat() - 0.5f) * 0.42f
                    y = wobble + (rng.nextFloat() - 0.5f) * 0.55f
                    z = sin(ang) * dist + (rng.nextFloat() - 0.5f) * 0.42f
                    val blend = rng.nextFloat()
                    r = c1[0] * blend + c2[0] * (1f - blend)
                    g = c1[1] * blend + c2[1] * (1f - blend)
                    b = c1[2] * blend + c2[2] * (1f - blend)
                    size = 6.0f + rng.nextFloat() * 6.5f
                }
                VisualStyle.STAR_CLUSTER -> {
                    // Dense King-profile globular or open cluster
                    val rad = rng.nextFloat().let { it * it * it } * 0.95f
                    val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                    val phi = kotlin.math.acos(2f * rng.nextFloat() - 1f)
                    x = rad * sin(phi) * cos(theta)
                    y = rad * cos(phi)
                    z = rad * sin(phi) * sin(theta)
                    val blend = rng.nextFloat()
                    r = c1[0] * blend + c2[0] * (1f - blend)
                    g = c1[1] * blend + c2[1] * (1f - blend)
                    b = c1[2] * blend + c2[2] * (1f - blend)
                    size = 1.8f + rng.nextFloat() * 2.4f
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
                    size = 3.2f + rng.nextFloat() * 3.0f
                }
            }

            data[ptr++] = x
            data[ptr++] = y
            data[ptr++] = z
            data[ptr++] = r
            data[ptr++] = g
            data[ptr++] = b
            data[ptr++] = size
        }
        return ParticleCloudMesh(particleCount, data)
    }
}
