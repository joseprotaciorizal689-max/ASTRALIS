package com.example.core.math

import kotlin.math.sqrt

/**
 * Immutable-style 64-bit double-precision 3D vector for astronomical coordinate math.
 * Prevents single-precision jitter across planetary, interstellar, and intergalactic scales.
 */
data class Vec3d(
    val x: Double = 0.0,
    val y: Double = 0.0,
    val z: Double = 0.0
) {
    operator fun plus(other: Vec3d): Vec3d = Vec3d(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3d): Vec3d = Vec3d(x - other.x, y - other.y, z - other.z)
    operator fun times(scalar: Double): Vec3d = Vec3d(x * scalar, y * scalar, z * scalar)
    operator fun div(scalar: Double): Vec3d = Vec3d(x / scalar, y / scalar, z / scalar)
    operator fun unaryMinus(): Vec3d = Vec3d(-x, -y, -z)

    fun dot(other: Vec3d): Double = x * other.x + y * other.y + z * other.z

    fun cross(other: Vec3d): Vec3d = Vec3d(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x
    )

    fun lengthSquared(): Double = x * x + y * y + z * z

    fun length(): Double = sqrt(lengthSquared())

    fun normalized(): Vec3d {
        val len = length()
        return if (len > 1e-18) Vec3d(x / len, y / len, z / len) else ZERO
    }

    fun distanceTo(other: Vec3d): Double = (this - other).length()

    fun lerp(target: Vec3d, t: Double): Vec3d = Vec3d(
        x + (target.x - x) * t,
        y + (target.y - y) * t,
        z + (target.z - z) * t
    )

    companion object {
        val ZERO = Vec3d(0.0, 0.0, 0.0)
        val UNIT_X = Vec3d(1.0, 0.0, 0.0)
        val UNIT_Y = Vec3d(0.0, 1.0, 0.0)
        val UNIT_Z = Vec3d(0.0, 0.0, 1.0)
    }
}
