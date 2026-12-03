package app.cassettemate

import app.cassettemate.cassette.Camera
import app.cassettemate.cassette.M4
import app.cassettemate.cassette.Pose
import app.cassettemate.cassette.Quat
import app.cassettemate.cassette.V3
import app.cassettemate.cassette.facesYou
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class Space3DTest {
    private val cam = Camera(2400f, 375f, 667f)
    private val centre = M4.translate(375f, 667f)
    private val bw = 560f; private val bh = 872f; private val bt = 136f

    // the case's faces, as the renderer places them
    private fun front(p: Pose) = centre * p.matrix() * M4.translate(0f, 0f, bt / 2)
    private fun back(p: Pose) = centre * p.matrix() * M4.rotY(180f) * M4.translate(0f, 0f, bt / 2)
    private fun spine(p: Pose) = centre * p.matrix() * M4.rotY(-90f) * M4.translate(0f, 0f, bw / 2)

    private fun shows(m: M4, w: Float, h: Float) = cam.quad(m, w, h)?.let { facesYou(it) } == true

    @Test fun `upright case shows its front, not its back`() {
        assertTrue(shows(front(Pose()), bw, bh))
        assertFalse(shows(back(Pose()), bw, bh))
    }

    @Test fun `the pull-out starts with the spine facing you, lying sideways like in the rack`() {
        val start = Pose(rz = 90f, ry = 90f, scale = .3f)
        assertTrue(shows(spine(start), bt, bh))
        assertFalse(shows(front(start), bw, bh))
        // lying down: the spine's long side runs across the screen
        val q = cam.quad(spine(start), bt, bh)!!
        val across = abs(q[2] - q[4]) + abs(q[0] - q[6]); val down = abs(q[3] - q[5]) + abs(q[1] - q[7])
        assertTrue("spine should lie across, got across=$across down=$down", across > down * 3)
    }

    @Test fun `flipping the case shows the back`() {
        val flipped = Pose(ry = 180f + 14f, rx2 = 3f)
        assertTrue(shows(back(flipped), bw, bh))
        assertFalse(shows(front(flipped), bw, bh))
    }

    @Test fun `rest pose turns a little but still faces you`() {
        assertTrue(shows(front(Pose(ry = 24f, rx2 = 4f)), bw, bh))
    }

    @Test fun `quaternion round trip and slerp ends`() {
        val m = M4.rotX(28f) * M4.rotZ(90f) * M4.rotY(30f)
        val q = Quat.of(m, 1f)
        val back = M4.of(q, V3(0f, 0f, 0f), 1f)
        for (i in listOf(0, 1, 2, 4, 5, 6, 8, 9, 10)) assertEquals(m.m[i], back.m[i], 1e-4f)
        val a = Quat.of(M4.rotZ(0f), 1f); val b = Quat.of(M4.rotZ(90f), 1f)
        assertEquals(a, Quat.slerp(a, b, 0f).let { Quat(it.w, it.x, it.y, it.z) })
        val half = M4.of(Quat.slerp(a, b, .5f), V3(0f, 0f, 0f), 1f)
        val expect = M4.rotZ(45f)
        for (i in listOf(0, 1, 4, 5)) assertEquals(expect.m[i], half.m[i], 1e-4f)
    }

    @Test fun `faces behind the camera are dropped`() {
        assertNotNull(cam.quad(M4.translate(0f, 0f, 100f), 10f, 10f))
        assertEquals(null, cam.quad(M4.translate(0f, 0f, 2390f), 10f, 10f))
    }
}
