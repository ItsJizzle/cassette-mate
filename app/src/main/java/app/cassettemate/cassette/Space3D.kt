package app.cassettemate.cassette

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Just enough 3D for the case: CSS's conventions (x right, y down, z towards you, angles in degrees, transforms
 * applied right to left), so the mock-up's transforms carry over number for number.
 */
class M4(val m: FloatArray = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)) {
    /** this × o: o is applied first. */
    operator fun times(o: M4): M4 {
        val r = FloatArray(16)
        for (i in 0..3) for (j in 0..3) {
            var s = 0f
            for (k in 0..3) s += m[i * 4 + k] * o.m[k * 4 + j]
            r[i * 4 + j] = s
        }
        return M4(r)
    }

    fun apply(x: Float, y: Float, z: Float = 0f): V3 = V3(
        m[0] * x + m[1] * y + m[2] * z + m[3],
        m[4] * x + m[5] * y + m[6] * z + m[7],
        m[8] * x + m[9] * y + m[10] * z + m[11],
    )

    /** Only the turning part (for which way a face points). */
    fun dir(x: Float, y: Float, z: Float): V3 = V3(m[0] * x + m[1] * y + m[2] * z, m[4] * x + m[5] * y + m[6] * z, m[8] * x + m[9] * y + m[10] * z)

    companion object {
        fun translate(x: Float, y: Float, z: Float = 0f) = M4(floatArrayOf(1f, 0f, 0f, x, 0f, 1f, 0f, y, 0f, 0f, 1f, z, 0f, 0f, 0f, 1f))
        fun scale(s: Float) = M4(floatArrayOf(s, 0f, 0f, 0f, 0f, s, 0f, 0f, 0f, 0f, s, 0f, 0f, 0f, 0f, 1f))
        private fun rad(d: Float) = d * PI.toFloat() / 180f
        fun rotX(d: Float): M4 { val c = cos(rad(d)); val s = sin(rad(d)); return M4(floatArrayOf(1f, 0f, 0f, 0f, 0f, c, -s, 0f, 0f, s, c, 0f, 0f, 0f, 0f, 1f)) }
        fun rotY(d: Float): M4 { val c = cos(rad(d)); val s = sin(rad(d)); return M4(floatArrayOf(c, 0f, s, 0f, 0f, 1f, 0f, 0f, -s, 0f, c, 0f, 0f, 0f, 0f, 1f)) }
        fun rotZ(d: Float): M4 { val c = cos(rad(d)); val s = sin(rad(d)); return M4(floatArrayOf(c, -s, 0f, 0f, s, c, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)) }

        /** A turn plus a move and an even scale, from a rotation (as a quaternion). */
        fun of(q: Quat, t: V3, s: Float): M4 {
            val (w, x, y, z) = q
            val r = floatArrayOf(
                1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w),
                2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w),
                2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y),
            )
            return M4(floatArrayOf(r[0] * s, r[1] * s, r[2] * s, t.x, r[3] * s, r[4] * s, r[5] * s, t.y, r[6] * s, r[7] * s, r[8] * s, t.z, 0f, 0f, 0f, 1f))
        }
    }
}

data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
    fun len() = sqrt(x * x + y * y + z * z)
}

data class Quat(val w: Float, val x: Float, val y: Float, val z: Float) {
    companion object {
        /** From a matrix that only turns and scales evenly by [s]. */
        fun of(m: M4, s: Float): Quat {
            val a = m.m
            val m00 = a[0] / s; val m01 = a[1] / s; val m02 = a[2] / s
            val m10 = a[4] / s; val m11 = a[5] / s; val m12 = a[6] / s
            val m20 = a[8] / s; val m21 = a[9] / s; val m22 = a[10] / s
            val tr = m00 + m11 + m22
            return when {
                tr > 0 -> { val k = sqrt(tr + 1f) * 2; Quat(.25f * k, (m21 - m12) / k, (m02 - m20) / k, (m10 - m01) / k) }
                m00 > m11 && m00 > m22 -> { val k = sqrt(1f + m00 - m11 - m22) * 2; Quat((m21 - m12) / k, .25f * k, (m01 + m10) / k, (m02 + m20) / k) }
                m11 > m22 -> { val k = sqrt(1f + m11 - m00 - m22) * 2; Quat((m02 - m20) / k, (m01 + m10) / k, .25f * k, (m12 + m21) / k) }
                else -> { val k = sqrt(1f + m22 - m00 - m11) * 2; Quat((m10 - m01) / k, (m02 + m20) / k, (m12 + m21) / k, .25f * k) }
            }
        }

        /** The shortest turn from [a] to [b], [t] of the way. */
        fun slerp(a: Quat, b0: Quat, t: Float): Quat {
            var b = b0
            var d = a.w * b.w + a.x * b.x + a.y * b.y + a.z * b.z
            if (d < 0) { b = Quat(-b.w, -b.x, -b.y, -b.z); d = -d }
            if (d > .9995f) {
                val r = Quat(a.w + (b.w - a.w) * t, a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)
                val n = sqrt(r.w * r.w + r.x * r.x + r.y * r.y + r.z * r.z)
                return Quat(r.w / n, r.x / n, r.y / n, r.z / n)
            }
            val th = kotlin.math.acos(d)
            val s = sin(th)
            val ka = sin((1 - t) * th) / s; val kb = sin(t * th) / s
            return Quat(a.w * ka + b.w * kb, a.x * ka + b.x * kb, a.y * ka + b.y * kb, a.z * ka + b.z * kb)
        }
    }
}

/** A perspective camera like CSS's `perspective`: [d] away, looking at ([ox], [oy]). */
class Camera(val d: Float, val ox: Float, val oy: Float) {
    fun project(p: V3): Pair<Float, Float> {
        val k = d / (d - p.z)
        return (ox + (p.x - ox) * k) to (oy + (p.y - oy) * k)
    }

    /**
     * The four screen corners of a [w] × [h] face whose top-left is at its local (−w/2, −h/2) and which [m] puts in
     * the world: TL, TR, BR, BL as x, y pairs. Null if the face is edge-on or behind the camera.
     */
    fun quad(m: M4, w: Float, h: Float): FloatArray? {
        val out = FloatArray(8)
        val xs = floatArrayOf(-w / 2, w / 2, w / 2, -w / 2)
        val ys = floatArrayOf(-h / 2, -h / 2, h / 2, h / 2)
        for (i in 0..3) {
            val p = m.apply(xs[i], ys[i])
            if (p.z >= d * .95f) return null
            val (sx, sy) = project(p)
            out[i * 2] = sx; out[i * 2 + 1] = sy
        }
        return out
    }
}

/** True when the face's front is towards you (its corners run clockwise on screen, y down). */
fun facesYou(q: FloatArray): Boolean {
    var a = 0f
    for (i in 0..3) {
        val j = (i + 1) % 4
        a += q[i * 2] * q[j * 2 + 1] - q[j * 2] * q[i * 2 + 1]
    }
    return a > 0
}

/** A case pose, as the mock-up's transform list: translate, rotateX, rotateZ, rotateY, rotateX, scale. Tweens part by part, as CSS does. */
data class Pose(val tx: Float = 0f, val ty: Float = 0f, val rx: Float = 0f, val rz: Float = 0f, val ry: Float = 0f, val rx2: Float = 0f, val scale: Float = 1f) {
    fun matrix(): M4 = M4.translate(tx, ty) * M4.rotX(rx) * M4.rotZ(rz) * M4.rotY(ry) * M4.rotX(rx2) * M4.scale(scale)

    fun lerp(o: Pose, t: Float) = Pose(
        tx + (o.tx - tx) * t, ty + (o.ty - ty) * t, rx + (o.rx - rx) * t, rz + (o.rz - rz) * t,
        ry + (o.ry - ry) * t, rx2 + (o.rx2 - rx2) * t, scale + (o.scale - scale) * t,
    )
}
