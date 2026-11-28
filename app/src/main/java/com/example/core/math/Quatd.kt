package com.example.core.math

import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 64-bit Double quaternion for gimbal-lock-free 6-DOF camera orientation and planetary axial tilt.
 */
data class Quatd(
    val w: Double = 1.0,
    val x: Double = 0.0,
    val y: Double = 0.0,
    val z: Double = 0.0
) {
    fun normalized(): Quatd {
        val len = sqrt(w * w + x * x + y * y + z * z)
        return if (len > 1e-18) Quatd(w / len, x / len, y / len, z / len) else IDENTITY
    }

    operator fun times(other: Quatd): Quatd = Quatd(
        w * other.w - x * other.x - y * other.y - z * other.z,
        w * other.x + x * other.w + y * other.z - z * other.y,
        w * other.y - x * other.z + y * other.w + z * other.x,
        w * other.z + x * other.y - y * other.x + z * other.w
    )

    fun conjugate(): Quatd = Quatd(w, -x, -y, -z)

    fun rotate(v: Vec3d): Vec3d {
        val qv = Vec3d(x, y, z)
        val t = qv.cross(v) * 2.0
        return v + t * w + qv.cross(t)
    }

    fun forward(): Vec3d = rotate(Vec3d(0.0, 0.0, -1.0)).normalized()
    fun up(): Vec3d = rotate(Vec3d(0.0, 1.0, 0.0)).normalized()
    fun right(): Vec3d = rotate(Vec3d(1.0, 0.0, 0.0)).normalized()

    /**
     * Writes an OpenGL column-major 4x4 view rotation matrix (camera-relative, zero translation)
     * into [outMatrix] starting at index 0.
     */
    fun toViewRotationMatrix(outMatrix: FloatArray) {
        val r = right()
        val u = up()
        val f = forward()
        // OpenGL view matrix columns are basis vectors transposed (world -> camera)
        outMatrix[0] = r.x.toFloat();  outMatrix[4] = r.y.toFloat();  outMatrix[8]  = r.z.toFloat();  outMatrix[12] = 0f
        outMatrix[1] = u.x.toFloat();  outMatrix[5] = u.y.toFloat();  outMatrix[9]  = u.z.toFloat();  outMatrix[13] = 0f
        outMatrix[2] = -f.x.toFloat(); outMatrix[6] = -f.y.toFloat(); outMatrix[10] = -f.z.toFloat(); outMatrix[14] = 0f
        outMatrix[3] = 0f;             outMatrix[7] = 0f;             outMatrix[11] = 0f;             outMatrix[15] = 1f
    }

    companion object {
        val IDENTITY = Quatd(1.0, 0.0, 0.0, 0.0)

        fun fromAxisAngle(axis: Vec3d, angleRadians: Double): Quatd {
            val n = axis.normalized()
            val half = angleRadians * 0.5
            val s = sin(half)
            return Quatd(cos(half), n.x * s, n.y * s, n.z * s).normalized()
        }

        fun lookAt(forwardDir: Vec3d, upHint: Vec3d = Vec3d.UNIT_Y): Quatd {
            val f = forwardDir.normalized()
            if (f.lengthSquared() < 1e-12) return IDENTITY
            val safeUp = if (kotlin.math.abs(f.dot(upHint.normalized())) > 0.999) {
                Vec3d.UNIT_Z
            } else {
                upHint.normalized()
            }
            val r = f.cross(safeUp).normalized()
            val u = r.cross(f).normalized()
            // Build rotation matrix where -Z = f, +Y = u, +X = r
            val m00 = r.x; val m01 = u.x; val m02 = -f.x
            val m10 = r.y; val m11 = u.y; val m12 = -f.y
            val m20 = r.z; val m21 = u.z; val m22 = -f.z
            val trace = m00 + m11 + m22
            return when {
                trace > 0.0 -> {
                    val s = sqrt(trace + 1.0) * 2.0
                    Quatd(0.25 * s, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s)
                }
                m00 > m11 && m00 > m22 -> {
                    val s = sqrt(1.0 + m00 - m11 - m22) * 2.0
                    Quatd((m21 - m12) / s, 0.25 * s, (m01 + m10) / s, (m02 + m20) / s)
                }
                m11 > m22 -> {
                    val s = sqrt(1.0 + m11 - m00 - m22) * 2.0
                    Quatd((m02 - m20) / s, (m01 + m10) / s, 0.25 * s, (m12 + m21) / s)
                }
                else -> {
                    val s = sqrt(1.0 + m22 - m00 - m11) * 2.0
                    Quatd((m10 - m01) / s, (m02 + m20) / s, (m12 + m21) / s, 0.25 * s)
                }
            }.normalized()
        }

        fun slerp(a: Quatd, b: Quatd, t: Double): Quatd {
            var dot = a.w * b.w + a.x * b.x + a.y * b.y + a.z * b.z
            var bAdj = b
            if (dot < 0.0) {
                bAdj = Quatd(-b.w, -b.x, -b.y, -b.z)
                dot = -dot
            }
            if (dot > 0.9995) {
                return Quatd(
                    a.w + t * (bAdj.w - a.w),
                    a.x + t * (bAdj.x - a.x),
                    a.y + t * (bAdj.y - a.y),
                    a.z + t * (bAdj.z - a.z)
                ).normalized()
            }
            val theta0 = acos(dot.coerceIn(-1.0, 1.0))
            val theta = theta0 * t
            val sinTheta = sin(theta)
            val sinTheta0 = sin(theta0)
            val s0 = cos(theta) - dot * sinTheta / sinTheta0
            val s1 = sinTheta / sinTheta0
            return Quatd(
                s0 * a.w + s1 * bAdj.w,
                s0 * a.x + s1 * bAdj.x,
                s0 * a.y + s1 * bAdj.y,
                s0 * a.z + s1 * bAdj.z
            ).normalized()
        }
    }
}
