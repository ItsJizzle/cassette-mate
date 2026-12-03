package app.cassettemate

import app.cassettemate.cassette.Tape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelMathTest {
    @Test fun leftStartsFullRightStartsEmpty() {
        assertEquals(Tape.RF, Tape.rLeft(0f), 1e-4f)
        assertEquals(Tape.RH, Tape.rRight(0f), 1e-4f)
    }

    @Test fun leftEndsEmptyRightEndsFull() {
        assertEquals(Tape.RH, Tape.rLeft(1f), 1e-4f)
        assertEquals(Tape.RF, Tape.rRight(1f), 1e-4f)
    }

    @Test fun packsAreEqualHalfWay() = assertEquals(Tape.rLeft(.5f), Tape.rRight(.5f), 1e-4f)

    @Test fun totalTapeIsConserved() {
        // the area of tape on both packs together never changes
        for (p in listOf(0f, .2f, .5f, .8f, 1f)) {
            val a = Tape.rLeft(p) * Tape.rLeft(p) + Tape.rRight(p) * Tape.rRight(p)
            assertEquals(Tape.RF * Tape.RF + Tape.RH * Tape.RH, a, 1e-2f)
        }
    }

    @Test fun reelsTurnAtTapeSpeedOverRadius() {
        // the angle step over a short time matches SPEED / r for each reel
        val dur = 240_000L
        for (pos in listOf(1_000L, 60_000L, 120_000L, 200_000L)) {
            val (l0, r0) = Tape.reelAngles(pos, dur)
            val (l1, r1) = Tape.reelAngles(pos + 100, dur)
            val p = pos.toFloat() / dur
            assertEquals(Tape.SPEED / Tape.rLeft(p) * .1f, l1 - l0, 2e-3f)
            assertEquals(Tape.SPEED / Tape.rRight(p) * .1f, r1 - r0, 2e-3f)
        }
    }

    @Test fun smallReelSpinsFaster() {
        val (l, r) = Tape.reelAngles(10_000, 240_000)
        assertTrue("near the start the right (empty) reel has turned further", r > l)
    }

    @Test fun anglesStayPutWithoutADuration() = assertEquals(0f to 0f, Tape.reelAngles(5_000, 0))
}
