package com.example.renderer

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class SphereMesh(stacks: Int = 48, slices: Int = 64) {
    private val vao = IntArray(1)
    private val vbo = IntArray(1)
    private val ibo = IntArray(1)
    val indexCount: Int

    init {
        val vertexFloats = (stacks + 1) * (slices + 1) * 6
        val vertices = FloatArray(vertexFloats)
        val indexCountTotal = stacks * slices * 6
        val indices = ShortArray(indexCountTotal)

        var vPtr = 0
        for (i in 0..stacks) {
            val phi = PI * i / stacks
            val y = cos(phi).toFloat()
            val sinPhi = sin(phi).toFloat()
            for (j in 0..slices) {
                val theta = 2.0 * PI * j / slices
                val x = (sinPhi * cos(theta)).toFloat()
                val z = (sinPhi * sin(theta)).toFloat()
                // position
                vertices[vPtr++] = x
                vertices[vPtr++] = y
                vertices[vPtr++] = z
                // normal
                vertices[vPtr++] = x
                vertices[vPtr++] = y
                vertices[vPtr++] = z
            }
        }

        var iPtr = 0
        val row = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = (i * row + j).toShort()
                val b = ((i + 1) * row + j).toShort()
                val c = ((i + 1) * row + j + 1).toShort()
                val d = (i * row + j + 1).toShort()
                // Counter-clockwise outward winding: (d - a) x (b - a) points along outward normal
                indices[iPtr++] = a
                indices[iPtr++] = d
                indices[iPtr++] = b
                indices[iPtr++] = d
                indices[iPtr++] = c
                indices[iPtr++] = b
            }
        }
        indexCount = indexCountTotal

        val vBuf = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vBuf.put(vertices).position(0)

        val iBuf = ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        iBuf.put(indices).position(0)

        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, vbo, 0)
        GLES30.glGenBuffers(1, ibo, 0)

        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo[0])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, iBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12)
        GLES30.glBindVertexArray(0)
    }

    fun draw() {
        GLES30.glBindVertexArray(vao[0])
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_SHORT, 0)
        GLES30.glBindVertexArray(0)
    }
}

class RingMesh(segments: Int = 144) {
    private val vao = IntArray(1)
    private val vbo = IntArray(1)
    private val vertexCount = (segments + 1) * 2

    init {
        val verts = FloatArray(vertexCount * 4)
        var ptr = 0
        for (i in 0..segments) {
            val angle = 2.0 * PI * i / segments
            val cx = cos(angle).toFloat()
            val sz = sin(angle).toFloat()
            // Inner vertex (radialT = 0)
            verts[ptr++] = cx; verts[ptr++] = 0f; verts[ptr++] = sz; verts[ptr++] = 0f
            // Outer vertex (radialT = 1)
            verts[ptr++] = cx; verts[ptr++] = 0f; verts[ptr++] = sz; verts[ptr++] = 1f
        }
        val vBuf = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vBuf.put(verts).position(0)

        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, vbo, 0)
        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, 16, 12)
        GLES30.glBindVertexArray(0)
    }

    fun draw() {
        GLES30.glBindVertexArray(vao[0])
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, vertexCount)
        GLES30.glBindVertexArray(0)
    }
}

class QuadMesh {
    private val vao = IntArray(1)
    private val vbo = IntArray(1)

    init {
        val data = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val buf = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(data).position(0)

        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, vbo, 0)
        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)
    }

    fun draw() {
        GLES30.glBindVertexArray(vao[0])
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }
}

class DynamicLineBatch(maxVertices: Int = 8192) {
    private val vao = IntArray(1)
    private val vbo = IntArray(1)
    private val maxFloats = maxVertices * 3
    private val buffer: FloatBuffer = ByteBuffer.allocateDirect(maxFloats * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    init {
        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, vbo, 0)
        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, maxFloats * 4, null, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0)
        GLES30.glBindVertexArray(0)
    }

    fun drawLineStrip(points: FloatArray, vertexCount: Int) {
        if (vertexCount < 2) return
        val count = vertexCount.coerceAtMost(maxFloats / 3)
        buffer.clear()
        buffer.put(points, 0, count * 3)
        buffer.position(0)

        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, count * 12, buffer)
        GLES30.glDrawArrays(GLES30.GL_LINE_STRIP, 0, count)
        GLES30.glBindVertexArray(0)
    }

    fun drawLines(points: FloatArray, vertexCount: Int) {
        if (vertexCount < 2) return
        val count = vertexCount.coerceAtMost(maxFloats / 3)
        buffer.clear()
        buffer.put(points, 0, count * 3)
        buffer.position(0)

        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, count * 12, buffer)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, count)
        GLES30.glBindVertexArray(0)
    }
}

/**
 * GPU-instanced star billboard / warp-streak batch using OpenGL ES 3.0 glDrawArraysInstanced.
 * Quad attribute loc 0: vec2(across [-1..1], alongTail [0..1])
 * Instance attributes (7 floats = 28 bytes):
 *   loc 1: vec3 aStarPos
 *   loc 2: vec3 aStarColor
 *   loc 3: float aStarSize
 */
class StarStreakMesh(maxStars: Int = 7000) {
    private val vao = IntArray(1)
    private val quadVbo = IntArray(1)
    private val instanceVbo = IntArray(1)
    private val maxFloats = maxStars * 7
    private var uploadedCount = 0

    init {
        val quad = floatArrayOf(
            -1f, 0f,
             1f, 0f,
            -1f, 1f,
             1f, 1f
        )
        val qBuf = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        qBuf.put(quad).position(0)

        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, quadVbo, 0)
        GLES30.glGenBuffers(1, instanceVbo, 0)

        GLES30.glBindVertexArray(vao[0])

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, qBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instanceVbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, maxFloats * 4, null, GLES30.GL_DYNAMIC_DRAW)

        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 28, 0)
        GLES30.glVertexAttribDivisor(1, 1)

        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, 28, 12)
        GLES30.glVertexAttribDivisor(2, 1)

        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, 28, 24)
        GLES30.glVertexAttribDivisor(3, 1)

        GLES30.glBindVertexArray(0)
    }

    fun uploadInstances(starData: FloatBuffer, count: Int) {
        val clamped = count.coerceIn(0, maxFloats / 7)
        uploadedCount = clamped
        if (clamped == 0) return
        starData.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instanceVbo[0])
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, clamped * 28, starData)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun drawInstanced(count: Int = uploadedCount) {
        val drawCount = count.coerceIn(0, uploadedCount)
        if (drawCount <= 0) return
        GLES30.glBindVertexArray(vao[0])
        GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, drawCount)
        GLES30.glBindVertexArray(0)
    }
}

