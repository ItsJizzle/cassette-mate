package app.cassettemate

import app.cassettemate.cassette.EjectFlight
import app.cassettemate.cassette.Tape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ejected tape's flight: it starts exactly where the seated one is and ends right off the screen. */
class EjectTest {
    private val s = Tape.fitScale(1334f, 750f)
    private val flight = EjectFlight(s, 750f)

    @Test fun startsSeated() {
        val q = flight.corners(0f)!!
        val w = Tape.W * s / 2; val h = Tape.H * s / 2
        floatArrayOf(-w, -h, w, -h, w, h, -w, h).forEachIndexed { i, v -> assertEquals(v, q[i], .5f) }
    }

    @Test fun endsOffTheTop() {
        val q = flight.corners(1f)!!
        for (i in 1..7 step 2) assertTrue("corner at ${q[i]}", q[i] < -375f)
    }
}
