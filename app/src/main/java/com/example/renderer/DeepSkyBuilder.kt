package com.example.renderer

import android.opengl.GLES30
import com.example.core.astronomy.VisualStyle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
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

    internal fun snapshotData(): FloatArray = data.copyOf()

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

    fun draw(maxVertices: Int) {
        val count = maxVertices.coerceIn(0, vertexCount)
        if (count == 0) return
        if (!uploaded) {
            draw()
            return
        }
        GLES30.glBindVertexArray(vao[0])
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, count)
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
        particleCount: Int = 900,
        isOpenCluster: Boolean = false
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
                    val isBulge = i < particleCount * 0.22
                    if (isBulge) {
                        val rad = rng.nextFloat().let { it * it } * 0.24f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        x = rad * sin(phi) * cos(theta)
                        y = rad * cos(phi) * 0.42f
                        z = rad * sin(phi) * sin(theta)
                        r = 1.0f; g = 0.87f; b = 0.64f
                        kind = if (rng.nextFloat() < 0.72f) 1f else 0f
                        val mag = rng.nextFloat().let { it * it }
                        size = if (kind > 0.5f) 1.2f + mag * 2.1f else 2.2f + rng.nextFloat() * 1.8f
                    } else {
                        val armCount = 2 + (kotlin.math.abs(seed % 3)).toInt()
                        val arm = i % armCount
                        val t = 0.10f + rng.nextFloat() * 0.88f
                        val barOffset = if (style == VisualStyle.GALAXY_BARRED && t < 0.30f) 0.16f else 0f
                        val angle = arm * (2.0 * PI / armCount).toFloat() + ln(t + 0.10f) * 3.15f + barOffset
                        val spread = (0.028f + t * 0.10f) * (rng.nextFloat() - 0.5f) * 2f
                        val thick = (0.042f * (1.0f - t * 0.72f)) * (rng.nextFloat() - 0.5f)
                        x = (t * cos(angle) + spread)
                        y = thick
                        z = (t * sin(angle) + spread)
                        val roll = rng.nextFloat()
                        if (roll < 0.16f) {
                            // Compact magenta/pink H-II star-forming emission knot
                            r = 0.98f; g = 0.34f; b = 0.66f
                            kind = 1f
                            size = 1.6f + rng.nextFloat() * 2.0f
                        } else if (roll < 0.38f && t > 0.32f) {
                            // Subtle blue young OB star association along spiral arms
                            r = 0.56f; g = 0.78f; b = 1.0f
                            kind = 1f
                            size = 1.3f + rng.nextFloat() * 1.9f
                        } else {
                            val blend = t
                            r = c2[0] * (1f - blend) + c1[0] * blend
                            g = c2[1] * (1f - blend) + c1[1] * blend
                            b = c2[2] * (1f - blend) + c1[2] * blend
                            kind = if (rng.nextFloat() < 0.78f) 1f else 0f
                            val mag = rng.nextFloat().let { it * it }
                            size = if (kind > 0.5f) 1.1f + mag * 2.0f else 1.8f + rng.nextFloat() * 1.8f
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
                    kind = if (rng.nextFloat() < 0.72f) 1f else 0f
                    size = if (kind > 0.5f) 1.2f + (1f - u) * 1.8f else 2.2f + (1f - u) * 2.0f
                }
                VisualStyle.GALAXY_IRREGULAR -> {
                    val clump = i % 5
                    val cx = ((clump * 37) % 10 - 5) * 0.11f
                    val cy = ((clump * 53) % 10 - 5) * 0.06f
                    val cz = ((clump * 71) % 10 - 5) * 0.11f
                    x = cx + (rng.nextFloat() - 0.5f) * 0.55f
                    y = cy + (rng.nextFloat() - 0.5f) * 0.35f
                    z = cz + (rng.nextFloat() - 0.5f) * 0.55f
                    val roll = rng.nextFloat()
                    if (roll < 0.15f) {
                        r = 0.98f; g = 0.36f; b = 0.68f
                        kind = 1f
                        size = 1.6f + rng.nextFloat() * 1.9f
                    } else {
                        val blend = rng.nextFloat()
                        r = c1[0] * blend + c2[0] * (1f - blend)
                        g = c1[1] * blend + c2[1] * (1f - blend)
                        b = c1[2] * blend + c2[2] * (1f - blend)
                        kind = if (rng.nextFloat() < 0.65f) 1f else 0f
                        size = 1.4f + rng.nextFloat() * 2.1f
                    }
                }
                VisualStyle.GALAXY_LENTICULAR -> {
                    val isBulge = i < particleCount * 0.38
                    if (isBulge) {
                        val rad = rng.nextFloat().let { it * it } * 0.28f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        x = rad * sin(phi) * cos(theta)
                        y = rad * cos(phi) * 0.52f
                        z = rad * sin(phi) * sin(theta)
                        r = c1[0]; g = c1[1]; b = c1[2]
                        kind = if (rng.nextFloat() < 0.72f) 1f else 0f
                        size = if (kind > 0.5f) 1.3f + (1f - rad) * 1.8f else 2.4f + rng.nextFloat() * 1.6f
                    } else {
                        val rad = 0.14f + rng.nextFloat().pow(0.85f) * 0.76f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val thick = (0.06f * (1f - rad * 0.65f)) * (rng.nextFloat() - 0.5f) * 2f
                        x = rad * cos(theta)
                        y = thick
                        z = rad * sin(theta)
                        val blend = rad
                        r = c1[0] * (1f - blend) + c2[0] * blend
                        g = c1[1] * (1f - blend) + c2[1] * blend
                        b = c1[2] * (1f - blend) + c2[2] * blend
                        kind = if (rng.nextFloat() < 0.75f) 1f else 0f
                        size = if (kind > 0.5f) 1.1f + rng.nextFloat() * 1.6f else 2.0f + rng.nextFloat() * 1.7f
                    }
                }
                VisualStyle.GALAXY_RING -> {
                    val roll = rng.nextFloat()
                    if (roll < 0.26f) {
                        // Isolated golden central spheroidal bulge
                        val rad = rng.nextFloat().let { it * it } * 0.18f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        x = rad * sin(phi) * cos(theta)
                        y = rad * cos(phi) * 0.62f
                        z = rad * sin(phi) * sin(theta)
                        r = 1.0f; g = 0.85f; b = 0.56f
                        kind = if (rng.nextFloat() < 0.76f) 1f else 0f
                        size = 1.4f + (1f - rad) * 1.8f
                    } else if (roll < 0.34f) {
                        // Faint radial collisional spokes linking core to outer ring
                        val spokeIdx = i % 7
                        val theta = spokeIdx * (2.0 * PI / 7.0).toFloat() + (rng.nextFloat() - 0.5f) * 0.14f
                        val rad = 0.20f + rng.nextFloat() * 0.38f
                        x = rad * cos(theta)
                        y = (rng.nextFloat() - 0.5f) * 0.04f
                        z = rad * sin(theta)
                        r = c2[0]; g = c2[1]; b = c2[2]
                        kind = 0f
                        size = 1.8f + rng.nextFloat() * 1.4f
                    } else {
                        // Luminous outer star-forming ring
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val ringRad = 0.56f + (rng.nextFloat() - 0.5f) * 0.15f
                        x = ringRad * cos(theta)
                        y = (rng.nextFloat() - 0.5f) * 0.045f
                        z = ringRad * sin(theta)
                        if (rng.nextFloat() < 0.22f) {
                            r = 0.98f; g = 0.34f; b = 0.66f
                            kind = 1f
                            size = 1.7f + rng.nextFloat() * 1.9f
                        } else {
                            r = c1[0]; g = c1[1]; b = c1[2]
                            kind = if (rng.nextFloat() < 0.78f) 1f else 0f
                            size = 1.3f + rng.nextFloat() * 1.9f
                        }
                    }
                }
                VisualStyle.GALAXY_MERGER -> {
                    val roll = rng.nextFloat()
                    if (roll < 0.34f) {
                        // Dual colliding galactic nuclei
                        val isA = (i % 2 == 0)
                        val cx = if (isA) -0.22f else 0.24f
                        val cy = if (isA) 0.04f else -0.04f
                        val cz = if (isA) -0.10f else 0.12f
                        val rad = rng.nextFloat().let { it * it } * 0.20f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        x = cx + rad * sin(phi) * cos(theta)
                        y = cy + rad * cos(phi) * 0.58f
                        z = cz + rad * sin(phi) * sin(theta)
                        r = 1.0f; g = 0.86f; b = 0.62f
                        kind = if (rng.nextFloat() < 0.74f) 1f else 0f
                        size = 1.5f + rng.nextFloat() * 2.0f
                    } else {
                        // Swept twin tidal tails & connecting luminous bridge
                        val dir = if (i % 2 == 0) 1f else -1f
                        val t = rng.nextFloat() * 0.92f
                        x = dir * (-0.18f + t * 1.06f) + (rng.nextFloat() - 0.5f) * 0.14f
                        z = sin(x * 3.1f + 0.4f) * 0.36f + (rng.nextFloat() - 0.5f) * 0.14f
                        y = (rng.nextFloat() - 0.5f) * 0.11f
                        if (rng.nextFloat() < 0.24f) {
                            r = 0.98f; g = 0.34f; b = 0.66f
                            kind = 1f
                            size = 1.7f + rng.nextFloat() * 2.1f
                        } else {
                            val blend = t
                            r = c1[0] * (1f - blend) + c2[0] * blend
                            g = c1[1] * (1f - blend) + c2[1] * blend
                            b = c1[2] * (1f - blend) + c2[2] * blend
                            kind = if (rng.nextFloat() < 0.72f) 1f else 0f
                            size = 1.3f + rng.nextFloat() * 1.9f
                        }
                    }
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
                    if (isOpenCluster) {
                        // Loose open cluster (Hyades, Pleiades, Beehive): V-shaped / scattered associations,
                        // crisp resolved spectral stars without central core pileup or hazy blobs.
                        val group = i % 5
                        val gx = ((group * 37) % 10 - 5) * 0.095f
                        val gy = ((group * 53) % 10 - 5) * 0.085f
                        val gz = ((group * 71) % 10 - 5) * 0.095f
                        val u = rng.nextFloat()
                        val rad = 0.07f + u.pow(0.72f) * 0.78f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        x = gx + rad * sin(phi) * cos(theta)
                        y = gy + rad * cos(phi)
                        z = gz + rad * sin(phi) * sin(theta)
                        // Realistic B-V stellar color mix (blue-white O/B/A + warm K/G giants like Aldebaran/Hyades giants)
                        val roll = rng.nextFloat()
                        if (roll < 0.22f) {
                            r = 1.0f; g = 0.84f; b = 0.62f
                        } else if (roll < 0.65f) {
                            r = 0.84f; g = 0.91f; b = 1.0f
                        } else {
                            val blend = rng.nextFloat()
                            r = c1[0] * blend + c2[0] * (1f - blend)
                            g = c1[1] * blend + c2[1] * (1f - blend)
                            b = c1[2] * blend + c2[2] * (1f - blend)
                        }
                        kind = 1f
                        val mag = rng.nextFloat().let { it * it }
                        size = 1.25f + mag * 2.15f
                    } else {
                        // Plummer globular profile with minimum core floor so particles never stack onto (0,0,0)
                        val u = rng.nextFloat()
                        val rad = 0.055f + u.pow(1.38f) * 0.86f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        x = rad * sin(phi) * cos(theta)
                        y = rad * cos(phi)
                        z = rad * sin(phi) * sin(theta)
                        val blend = rng.nextFloat()
                        r = c1[0] * blend + c2[0] * (1f - blend)
                        g = c1[1] * blend + c2[1] * (1f - blend)
                        b = c1[2] * blend + c2[2] * (1f - blend)
                        kind = if (rng.nextFloat() < 0.93f) 1f else 0f
                        size = if (kind > 0.5f) 1.3f + (1f - rad) * 2.1f else 3.0f
                    }
                }
                VisualStyle.COSMIC_FILAMENT -> {
                    // Hierarchical Cosmic Web: curved attractor bridges + rich NFW galaxy cluster halos (no 6-spoke radial symmetry)
                    val nodeCount = 12
                    val nodeX = FloatArray(nodeCount)
                    val nodeY = FloatArray(nodeCount)
                    val nodeZ = FloatArray(nodeCount)
                    val nodeRng = Random(seed xor 0x3C6EF372L)
                    for (n in 0 until nodeCount) {
                        val theta = nodeRng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * nodeRng.nextFloat() - 1f)
                        val rNode = if (n == 0) 0.08f else 0.24f + nodeRng.nextFloat().pow(0.75f) * 0.66f
                        nodeX[n] = rNode * sin(phi) * cos(theta)
                        nodeY[n] = rNode * cos(phi) * 0.58f
                        nodeZ[n] = rNode * sin(phi) * sin(theta)
                    }

                    val roll = rng.nextFloat()
                    if (roll < 0.24f) {
                        // Virialized galaxy cluster node (elliptical/spiral members around attractor hubs)
                        val nIdx = if (rng.nextFloat() < 0.35f) 0 else (1 + (i % (nodeCount - 1)))
                        val localR = rng.nextFloat().let { it * it } * 0.14f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        x = nodeX[nIdx] + localR * sin(phi) * cos(theta)
                        y = nodeY[nIdx] + localR * cos(phi) * 0.78f
                        z = nodeZ[nIdx] + localR * sin(phi) * sin(theta)
                        val warmCore = 1f - (localR / 0.14f)
                        r = c2[0] * warmCore + c1[0] * (1f - warmCore)
                        g = c2[1] * warmCore + c1[1] * (1f - warmCore)
                        b = c2[2] * warmCore + c1[2] * (1f - warmCore)
                        kind = if (rng.nextFloat() < 0.72f) 1f else 2f
                        size = if (kind < 1.5f) 1.35f + warmCore * 1.9f else 3.2f + rng.nextFloat() * 2.2f
                    } else {
                        // Curved spline cosmic-web filament bridge connecting neighboring nodes
                        val nA = i % nodeCount
                        val nB = (nA + 1 + (i % 3)) % nodeCount
                        val t = rng.nextFloat()
                        val midOffX = sin((nA + 1) * 2.1f + (seed and 0xFF).toFloat()) * 0.14f
                        val midOffY = cos((nB + 1) * 1.7f) * 0.10f
                        val midOffZ = sin((nA + nB + 2) * 1.5f) * 0.14f
                        val arch = 4f * t * (1f - t)
                        val crossSpread = (0.025f + 0.045f * arch) * (rng.nextFloat() - 0.5f) * 2f
                        x = nodeX[nA] * (1f - t) + nodeX[nB] * t + midOffX * arch + crossSpread
                        y = nodeY[nA] * (1f - t) + nodeY[nB] * t + midOffY * arch + (rng.nextFloat() - 0.5f) * 0.06f
                        z = nodeZ[nA] * (1f - t) + nodeZ[nB] * t + midOffZ * arch + (rng.nextFloat() - 0.5f) * 0.06f
                        val nodeGlow = 1f - arch
                        r = c1[0] * (0.4f + 0.6f * arch) + c2[0] * (0.6f * nodeGlow)
                        g = c1[1] * (0.4f + 0.6f * arch) + c2[1] * (0.6f * nodeGlow)
                        b = c1[2] * (0.4f + 0.6f * arch) + c2[2] * (0.6f * nodeGlow)
                        kind = if (rng.nextFloat() < 0.58f) 1f else 2f
                        size = if (kind < 1.5f) 1.15f + rng.nextFloat() * 1.5f else 2.4f + rng.nextFloat() * 2.0f
                    }
                }
                VisualStyle.COSMIC_VOID -> {
                    // Cosmic Underdensity: sparse void interior surrounded by intersecting sheet/filament wall arcs
                    val wallNodes = 8
                    val wnRng = Random(seed xor 0x6A09E667L)
                    val wx = FloatArray(wallNodes)
                    val wy = FloatArray(wallNodes)
                    val wz = FloatArray(wallNodes)
                    for (n in 0 until wallNodes) {
                        val theta = wnRng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * wnRng.nextFloat() - 1f)
                        val rr = 0.78f + wnRng.nextFloat() * 0.20f
                        wx[n] = rr * sin(phi) * cos(theta)
                        wy[n] = rr * cos(phi)
                        wz[n] = rr * sin(phi) * sin(theta)
                    }
                    if (rng.nextFloat() < 0.06f) {
                        // Rare isolated void dwarf galaxy inside the underdensity
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        val rad = 0.12f + rng.nextFloat() * 0.45f
                        x = rad * sin(phi) * cos(theta)
                        y = rad * cos(phi)
                        z = rad * sin(phi) * sin(theta)
                        r = 0.55f; g = 0.68f; b = 0.88f
                        kind = 1f
                        size = 1.1f + rng.nextFloat() * 0.9f
                    } else {
                        // Peripheral bounding wall filament linking adjacent boundary nodes
                        val nA = i % wallNodes
                        val nB = (nA + 1 + (i % 2)) % wallNodes
                        val t = rng.nextFloat()
                        val bx = wx[nA] * (1f - t) + wx[nB] * t
                        val by = wy[nA] * (1f - t) + wy[nB] * t
                        val bz = wz[nA] * (1f - t) + wz[nB] * t
                        val norm = sqrt(bx * bx + by * by + bz * bz).coerceAtLeast(0.1f)
                        val wallR = 0.78f + rng.nextFloat() * 0.22f
                        x = (bx / norm) * wallR + (rng.nextFloat() - 0.5f) * 0.08f
                        y = (by / norm) * wallR + (rng.nextFloat() - 0.5f) * 0.08f
                        z = (bz / norm) * wallR + (rng.nextFloat() - 0.5f) * 0.08f
                        r = c2[0]; g = c2[1]; b = c2[2]
                        kind = if (rng.nextFloat() < 0.50f) 1f else 2f
                        size = if (kind < 1.5f) 1.1f + rng.nextFloat() * 1.4f else 2.2f + rng.nextFloat() * 1.8f
                    }
                }
                else -> {
                    val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                    val phi = acos(2f * rng.nextFloat() - 1f)
                    val rad = rng.nextFloat().pow(0.8f) * 0.75f
                    x = rad * sin(phi) * cos(theta)
                    y = rad * cos(phi)
                    z = rad * sin(phi) * sin(theta)
                    r = c1[0]; g = c1[1]; b = c1[2]
                    kind = 1f
                    size = 1.6f + rng.nextFloat() * 1.8f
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

    /**
     * Generates structured GPU-instanced billboards (H-II emission knots, young OB star associations,
     * and bright core/cluster beacons) rendered with glDrawArraysInstanced for rich deep-sky fidelity.
     */
    fun buildInstancedClusters(
        style: VisualStyle,
        primaryHex: Long,
        secondaryHex: Long,
        seed: Long,
        instanceCount: Int = 220,
        isOpenCluster: Boolean = false
    ): InstancedClusterMesh {
        val rng = Random(seed xor 0x5A17C3L)
        val c1 = hexToRgb(primaryHex)
        val c2 = hexToRgb(secondaryHex)
        val data = FloatArray(instanceCount * 8)
        var ptr = 0

        for (i in 0 until instanceCount) {
            var x = 0f
            var y = 0f
            var z = 0f
            var r = c1[0]
            var g = c1[1]
            var b = c1[2]
            var scale = 0.045f
            var kind = 0f // 0=OB association, 1=H-II knot, 2=Core/globular beacon

            when (style) {
                VisualStyle.GALAXY_SPIRAL, VisualStyle.GALAXY_BARRED -> {
                    val armCount = 2 + (kotlin.math.abs(seed % 3)).toInt()
                    val arm = i % armCount
                    val t = 0.14f + rng.nextFloat() * 0.80f
                    val barOff = if (style == VisualStyle.GALAXY_BARRED && t < 0.30f) 0.16f else 0f
                    val angle = arm * (2.0 * PI / armCount).toFloat() + ln(t + 0.10f) * 3.15f + barOff
                    val spread = (0.024f + t * 0.075f) * (rng.nextFloat() - 0.5f) * 2f
                    x = t * cos(angle) + spread
                    y = (0.028f * (1.0f - t * 0.7f)) * (rng.nextFloat() - 0.5f)
                    z = t * sin(angle) + spread
                    if (i < instanceCount * 0.14) {
                        x *= 0.25f; y *= 0.5f; z *= 0.25f
                        r = 1.0f; g = 0.88f; b = 0.66f
                        scale = 0.055f + rng.nextFloat() * 0.04f
                        kind = 2f
                    } else if (rng.nextFloat() < 0.44f) {
                        // Bright magenta H-II star-forming region
                        r = 1.0f; g = 0.32f; b = 0.66f
                        scale = 0.036f + rng.nextFloat() * 0.042f
                        kind = 1f
                    } else {
                        // Luminous blue OB association
                        r = 0.58f; g = 0.82f; b = 1.0f
                        scale = 0.028f + rng.nextFloat() * 0.034f
                        kind = 0f
                    }
                }
                VisualStyle.GALAXY_ELLIPTICAL -> {
                    val u = rng.nextFloat().let { it * it } * 0.65f
                    val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                    val phi = acos(2f * rng.nextFloat() - 1f)
                    x = u * sin(phi) * cos(theta)
                    y = u * cos(phi) * 0.72f
                    z = u * sin(phi) * sin(theta)
                    r = c2[0]; g = c2[1]; b = c2[2]
                    scale = 0.038f + (1f - u) * 0.042f
                    kind = 2f
                }
                VisualStyle.GALAXY_LENTICULAR -> {
                    val u = rng.nextFloat().let { it * it } * 0.72f
                    val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                    if (i < instanceCount * 0.32) {
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        x = u * 0.45f * sin(phi) * cos(theta)
                        y = u * 0.45f * cos(phi) * 0.52f
                        z = u * 0.45f * sin(phi) * sin(theta)
                        r = c1[0]; g = c1[1]; b = c1[2]
                        scale = 0.045f + (1f - u) * 0.038f
                        kind = 2f
                    } else {
                        x = u * cos(theta)
                        y = (rng.nextFloat() - 0.5f) * 0.06f
                        z = u * sin(theta)
                        r = c2[0]; g = c2[1]; b = c2[2]
                        scale = 0.026f + rng.nextFloat() * 0.028f
                        kind = 0f
                    }
                }
                VisualStyle.GALAXY_RING -> {
                    if (i < instanceCount * 0.16) {
                        val rad = rng.nextFloat().let { it * it } * 0.15f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        x = rad * sin(phi) * cos(theta)
                        y = rad * cos(phi) * 0.6f
                        z = rad * sin(phi) * sin(theta)
                        r = 1.0f; g = 0.86f; b = 0.58f
                        scale = 0.048f + rng.nextFloat() * 0.032f
                        kind = 2f
                    } else {
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val ringRad = 0.57f + (rng.nextFloat() - 0.5f) * 0.12f
                        x = ringRad * cos(theta)
                        y = (rng.nextFloat() - 0.5f) * 0.04f
                        z = ringRad * sin(theta)
                        if (rng.nextFloat() < 0.42f) {
                            r = 1.0f; g = 0.34f; b = 0.66f
                            scale = 0.034f + rng.nextFloat() * 0.038f
                            kind = 1f
                        } else {
                            r = c1[0]; g = c1[1]; b = c1[2]
                            scale = 0.028f + rng.nextFloat() * 0.032f
                            kind = 0f
                        }
                    }
                }
                VisualStyle.GALAXY_MERGER -> {
                    if (i < instanceCount * 0.22) {
                        val isA = (i % 2 == 0)
                        val cx = if (isA) -0.22f else 0.24f
                        val cy = if (isA) 0.04f else -0.04f
                        val cz = if (isA) -0.10f else 0.12f
                        val rad = rng.nextFloat().let { it * it } * 0.16f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        x = cx + rad * cos(theta)
                        y = cy + (rng.nextFloat() - 0.5f) * 0.08f
                        z = cz + rad * sin(theta)
                        r = 1.0f; g = 0.86f; b = 0.62f
                        scale = 0.052f + rng.nextFloat() * 0.035f
                        kind = 2f
                    } else {
                        val dir = if (i % 2 == 0) 1f else -1f
                        val t = rng.nextFloat() * 0.88f
                        x = dir * (-0.15f + t * 0.98f) + (rng.nextFloat() - 0.5f) * 0.12f
                        z = sin(x * 3.1f + 0.4f) * 0.36f + (rng.nextFloat() - 0.5f) * 0.12f
                        y = (rng.nextFloat() - 0.5f) * 0.09f
                        if (rng.nextFloat() < 0.48f) {
                            r = 1.0f; g = 0.34f; b = 0.66f
                            scale = 0.038f + rng.nextFloat() * 0.040f
                            kind = 1f
                        } else {
                            r = c1[0]; g = c1[1]; b = c1[2]
                            scale = 0.030f + rng.nextFloat() * 0.032f
                            kind = 0f
                        }
                    }
                }
                VisualStyle.GALAXY_IRREGULAR -> {
                    val clump = i % 5
                    val cx = ((clump * 37) % 10 - 5) * 0.10f
                    val cy = ((clump * 53) % 10 - 5) * 0.05f
                    val cz = ((clump * 71) % 10 - 5) * 0.10f
                    x = cx + (rng.nextFloat() - 0.5f) * 0.45f
                    y = cy + (rng.nextFloat() - 0.5f) * 0.28f
                    z = cz + (rng.nextFloat() - 0.5f) * 0.45f
                    if (rng.nextFloat() < 0.38f) {
                        r = 0.98f; g = 0.36f; b = 0.68f
                        scale = 0.034f + rng.nextFloat() * 0.038f
                        kind = 1f
                    } else {
                        r = c1[0]; g = c1[1]; b = c1[2]
                        scale = 0.028f + rng.nextFloat() * 0.034f
                        kind = 0f
                    }
                }
                VisualStyle.STAR_CLUSTER -> {
                    if (isOpenCluster) {
                        // Sparse, tiny crisp diffraction beacons for brightest open-cluster members
                        val rad = 0.14f + rng.nextFloat().pow(0.78f) * 0.74f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        x = rad * sin(phi) * cos(theta)
                        y = rad * cos(phi)
                        z = rad * sin(phi) * sin(theta)
                        val roll = rng.nextFloat()
                        if (roll < 0.25f) {
                            r = 1.0f; g = 0.84f; b = 0.62f
                        } else {
                            r = 0.84f; g = 0.91f; b = 1.0f
                        }
                        scale = 0.008f + rng.nextFloat() * 0.006f
                        kind = 0f
                    } else {
                        val rad = 0.08f + rng.nextFloat().pow(1.35f) * 0.78f
                        val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * rng.nextFloat() - 1f)
                        x = rad * sin(phi) * cos(theta)
                        y = rad * cos(phi)
                        z = rad * sin(phi) * sin(theta)
                        val blend = rng.nextFloat()
                        r = c1[0] * blend + c2[0] * (1f - blend)
                        g = c1[1] * blend + c2[1] * (1f - blend)
                        b = c1[2] * blend + c2[2] * (1f - blend)
                        scale = 0.012f + (1f - rad) * 0.014f
                        kind = 2f
                    }
                }
                VisualStyle.COSMIC_FILAMENT -> {
                    val nodeCount = 12
                    val nodeRng = Random(seed xor 0x3C6EF372L)
                    val nodeX = FloatArray(nodeCount)
                    val nodeY = FloatArray(nodeCount)
                    val nodeZ = FloatArray(nodeCount)
                    for (n in 0 until nodeCount) {
                        val theta = nodeRng.nextFloat() * (2.0 * PI).toFloat()
                        val phi = acos(2f * nodeRng.nextFloat() - 1f)
                        val rNode = if (n == 0) 0.08f else 0.24f + nodeRng.nextFloat().pow(0.75f) * 0.66f
                        nodeX[n] = rNode * sin(phi) * cos(theta)
                        nodeY[n] = rNode * cos(phi) * 0.58f
                        nodeZ[n] = rNode * sin(phi) * sin(theta)
                    }
                    val nA = i % nodeCount
                    val nB = (nA + 1 + (i % 3)) % nodeCount
                    val t = rng.nextFloat()
                    if (rng.nextFloat() < 0.35f) {
                        x = nodeX[nA] + (rng.nextFloat() - 0.5f) * 0.08f
                        y = nodeY[nA] + (rng.nextFloat() - 0.5f) * 0.08f
                        z = nodeZ[nA] + (rng.nextFloat() - 0.5f) * 0.08f
                        r = c2[0]; g = c2[1]; b = c2[2]
                        scale = 0.032f + rng.nextFloat() * 0.028f
                        kind = 2f
                    } else {
                        val arch = 4f * t * (1f - t)
                        x = nodeX[nA] * (1f - t) + nodeX[nB] * t + sin((nA + 1) * 2.1f) * 0.12f * arch
                        y = nodeY[nA] * (1f - t) + nodeY[nB] * t + cos((nB + 1) * 1.7f) * 0.09f * arch
                        z = nodeZ[nA] * (1f - t) + nodeZ[nB] * t + sin((nA + nB + 2) * 1.5f) * 0.12f * arch
                        r = c1[0]; g = c1[1]; b = c1[2]
                        scale = 0.018f + rng.nextFloat() * 0.020f
                        kind = 0f
                    }
                }
                VisualStyle.COSMIC_VOID -> {
                    val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                    val phi = acos(2f * rng.nextFloat() - 1f)
                    val rad = 0.80f + rng.nextFloat() * 0.18f
                    x = rad * sin(phi) * cos(theta)
                    y = rad * cos(phi)
                    z = rad * sin(phi) * sin(theta)
                    r = c2[0]; g = c2[1]; b = c2[2]
                    scale = 0.014f + rng.nextFloat() * 0.016f
                    kind = 0f
                }
                else -> {
                    val ang = rng.nextFloat() * (2.0 * PI).toFloat()
                    val rad = 0.12f + rng.nextFloat() * 0.68f
                    x = cos(ang) * rad + (rng.nextFloat() - 0.5f) * 0.25f
                    y = (rng.nextFloat() - 0.5f) * 0.45f
                    z = sin(ang) * rad + (rng.nextFloat() - 0.5f) * 0.25f
                    val roll = rng.nextFloat()
                    if (roll < 0.5f) {
                        r = c1[0]; g = c1[1]; b = c1[2]; kind = 1f
                    } else {
                        r = c2[0]; g = c2[1]; b = c2[2]; kind = 0f
                    }
                    scale = 0.034f + rng.nextFloat() * 0.045f
                }
            }

            data[ptr++] = x
            data[ptr++] = y
            data[ptr++] = z
            data[ptr++] = r
            data[ptr++] = g
            data[ptr++] = b
            data[ptr++] = scale
            data[ptr++] = kind
        }
        return InstancedClusterMesh(instanceCount, data)
    }
}

/**
 * Instanced galactic knots / OB star associations rendered via GL_TRIANGLE_STRIP + glDrawArraysInstanced.
 * Loc 0: vec2 aQuad (-1..1)
 * Instance attributes (8 floats = 32 bytes):
 *   loc 1: vec3 aLocalPos
 *   loc 2: vec3 aColor
 *   loc 3: float aScale
 *   loc 4: float aKind
 */
class InstancedClusterMesh(val instanceCount: Int, private val data: FloatArray) {
    private val vao = IntArray(1)
    private val quadVbo = IntArray(1)
    private val instanceVbo = IntArray(1)
    private var uploaded = false

    internal fun snapshotData(): FloatArray = data.copyOf()

    fun drawInstanced(maxInstances: Int = instanceCount) {
        val count = maxInstances.coerceIn(0, instanceCount)
        if (count == 0) return
        if (!uploaded) {
            val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
            val qBuf = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            qBuf.put(quad).position(0)

            val iBuf = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            iBuf.put(data).position(0)

            GLES30.glGenVertexArrays(1, vao, 0)
            GLES30.glGenBuffers(1, quadVbo, 0)
            GLES30.glGenBuffers(1, instanceVbo, 0)

            GLES30.glBindVertexArray(vao[0])
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo[0])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, qBuf, GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instanceVbo[0])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, iBuf, GLES30.GL_STATIC_DRAW)

            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 32, 0)
            GLES30.glVertexAttribDivisor(1, 1)

            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, 32, 12)
            GLES30.glVertexAttribDivisor(2, 1)

            GLES30.glEnableVertexAttribArray(3)
            GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, 32, 24)
            GLES30.glVertexAttribDivisor(3, 1)

            GLES30.glEnableVertexAttribArray(4)
            GLES30.glVertexAttribPointer(4, 1, GLES30.GL_FLOAT, false, 32, 28)
            GLES30.glVertexAttribDivisor(4, 1)

            GLES30.glBindVertexArray(0)
            uploaded = true
        }
        GLES30.glBindVertexArray(vao[0])
        GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, count)
        GLES30.glBindVertexArray(0)
    }
}
