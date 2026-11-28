package com.example.renderer

import android.opengl.GLES30
import android.util.Log

class GlProgram(vertexSrc: String, fragmentSrc: String) {
    val programId: Int

    val isValid: Boolean
        get() = programId != 0

    init {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSrc)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES30.glDeleteShader(vs)
            if (fs != 0) GLES30.glDeleteShader(fs)
            programId = 0
        } else {
            val prog = GLES30.glCreateProgram()
            GLES30.glAttachShader(prog, vs)
            GLES30.glAttachShader(prog, fs)
            GLES30.glLinkProgram(prog)

            val linkStatus = IntArray(1)
            GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, linkStatus, 0)
            if (linkStatus[0] == 0) {
                val log = GLES30.glGetProgramInfoLog(prog)
                Log.e("AstralisGL", "Program link failed: $log")
                GLES30.glDeleteProgram(prog)
                programId = 0
            } else {
                programId = prog
            }
            GLES30.glDeleteShader(vs)
            GLES30.glDeleteShader(fs)
        }
    }

    fun use(): Boolean {
        if (programId == 0) return false
        GLES30.glUseProgram(programId)
        return true
    }

    fun uniform(name: String): Int =
        if (programId != 0) GLES30.glGetUniformLocation(programId, name) else -1

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            val label = if (type == GLES30.GL_VERTEX_SHADER) "VERT" else "FRAG"
            Log.e("AstralisGL", "Shader compile failed ($label): $log")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}
