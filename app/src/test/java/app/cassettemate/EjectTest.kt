package app.cassettemate

import app.cassettemate.cassette.EjectFlight
import app.cassettemate.cassette.Tape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ejected tape's move: seated, then the top edge up on its bottom hinge, then off the top of the screen. */
class EjectTest {
    private val s = Tape.fitScale(1334f, 750f)
    private val flight = EjectFlight(s, 750f)
    private val w = Tape.W * s / 2
    private val h = Tape.H * s / 2

    @Test fun startsSeated() {
        val q = flight.corners(0f)!!
        floatArrayOf(-w, -h, w, -h, w, h, -w, h).forEachIndexed { i, v -> assertEquals(v, q[i], .5f) }
    }

    @Test fun liftsFromTheTopFirst() {
        val q = flight.corners(.36f)!!
        assertEquals(h, q[5], .5f)           // the bottom edge hasn't moved
        assertEquals(h, q[7], .5f)
        assertTrue("top edge comes towards you, so it looks wider", q[2] - q[0] > 2 * w + 50f)
    }

    @Test fun endsOffTheTop() {
        val q = flight.corners(1f)!!
        for (i in 1..7 step 2) assertTrue("corner at ${q[i]}", q[i] < -375f)
    }
}
