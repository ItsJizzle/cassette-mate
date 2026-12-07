package app.cassettemate

import app.cassettemate.ui.emptySlots
import org.junit.Assert.assertEquals
import org.junit.Test

/** The rack is always a full rack: gaps after a few tapes, and never a half-built last shelf. */
class RackTest {
    @Test fun gapsFillTheRack() {
        assertEquals(9, emptySlots(1, 1, 10))     // upright artist drawer with one tape
        assertEquals(9, emptySlots(1, 2, 5))      // on its side
        assertEquals(0, emptySlots(10, 1, 10))
    }

    @Test fun anOverflowingRackOnlyFinishesItsLastShelf() {
        assertEquals(0, emptySlots(23, 1, 11))
        assertEquals(1, emptySlots(23, 2, 6))
        assertEquals(0, emptySlots(24, 2, 6))
    }
}
