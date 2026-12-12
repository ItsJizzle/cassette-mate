package app.cassettemate

import android.content.pm.ActivityInfo
import app.cassettemate.cassette.Design
import app.cassettemate.cassette.DisplayProfile
import app.cassettemate.cassette.PictureAxis
import app.cassettemate.ui.Hold
import app.cassettemate.ui.deckEnds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** How the app meets screens that aren't the HiBy R4's: scale, shape, which way round, and the lids' fit. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DisplayTest {
    private val eps = .001f

    @Test fun r4IsTheDesignCanvasExactly() {
        assertEquals(1f, Design.flow(1334f, 750f), eps)
        assertEquals(1f, Design.fit(1334f, 750f), eps)
        // whichever way round it is held
        assertEquals(1f, Design.fit(750f, 1334f), eps)
    }

    @Test fun longerScreensKeepTheShortSideScale() {
        // a 20:9 phone: more room along the length, nothing smaller
        assertEquals(1080f / 750f, Design.fit(2400f, 1080f), eps)
        assertEquals(Design.flow(3200f, 1440f), Design.fit(3200f, 1440f), eps)
    }

    @Test fun squarerScreensShrinkSoTheWholeSceneFits() {
        // 4:3 tablet and a foldable's inner screen: the 1334-wide canvas would overflow at the short-side scale
        val fit = Design.fit(2048f, 1536f)
        assertEquals(2048f / 1334f, fit, eps)
        assertTrue(fit < Design.flow(2048f, 1536f))
        assertTrue(Design.LONG * fit <= 2048f + .5f)
        assertTrue(Design.SHORT * fit <= 1536f + .5f)
    }

    @Test fun theProfileNamesTheKindAndShape() {
        val r4 = DisplayProfile(1334, 750, 320, false)
        assertEquals(DisplayProfile.Kind.HANDHELD, r4.kind)
        assertEquals(DisplayProfile.Shape.SAME, r4.shape)
        val phone = DisplayProfile(2400, 1080, 420, false)
        assertEquals(DisplayProfile.Shape.LONGER, phone.shape)
        assertEquals(DisplayProfile.Kind.HANDHELD, phone.kind)
        val tablet = DisplayProfile(2560, 1600, 320, true)
        assertEquals(DisplayProfile.Kind.TABLET, tablet.kind)
        assertEquals(DisplayProfile.Shape.SQUARER, DisplayProfile(2048, 1536, 320, true).shape)
        // the same screen either way up
        assertEquals(phone.fit, DisplayProfile(1080, 2400, 420, false).fit, eps)
    }

    @Test fun naturalOrientationIsWorkedOutFromSizeAndRotation() {
        assertEquals(false, Hold.naturalLandscapeOf(1080, 2400, 0))     // a phone upright
        assertEquals(false, Hold.naturalLandscapeOf(2400, 1080, 90))    // the same phone on its side
        assertEquals(false, Hold.naturalLandscapeOf(2400, 1080, 270))
        assertEquals(true, Hold.naturalLandscapeOf(2560, 1600, 0))      // a tablet, wide at rotation 0
        assertEquals(true, Hold.naturalLandscapeOf(1600, 2560, 90))     // the same tablet upright
        assertEquals(true, Hold.naturalLandscapeOf(2560, 1600, 180))
    }

    @Test fun landscapeTurnsFollowTheNaturalOrientation() {
        assertEquals(listOf(90, 270), listOf(0, 90, 180, 270).filter { Hold.isLandscape(it, natural = false) })
        assertEquals(listOf(0, 180), listOf(0, 90, 180, 270).filter { Hold.isLandscape(it, natural = true) })
    }

    @Test fun theOrientationAskedForGivesAScreenTurnedThatWay() {
        val landscape = setOf(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE)
        for (natural in listOf(false, true)) for (r in listOf(0, 90, 180, 270)) {
            val asked = Hold.orientationFor(r, natural)
            assertEquals("rotation $r, natural landscape $natural", Hold.isLandscape(r, natural), asked in landscape)
        }
        // a phone's usual pair, and a tablet's
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Hold.orientationFor(90, false))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE, Hold.orientationFor(270, false))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Hold.orientationFor(0, true))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE, Hold.orientationFor(180, true))
        // each of the four turns asks for a different orientation
        assertEquals(4, listOf(0, 90, 180, 270).map { Hold.orientationFor(it, true) }.toSet().size)
        assertEquals(4, listOf(0, 90, 180, 270).map { Hold.orientationFor(it, false) }.toSet().size)
    }

    @Test fun aLidPictureBiggerThanItsDoorIsCroppedEvenly() {
        val a = PictureAxis(door = 100f, pic = 120f, edge = 1.8f, band = 2.2f)
        assertEquals(-10f, a.map(0f), eps)
        assertEquals(110f, a.map(120f), eps)
        assertEquals(50f, a.map(60f), eps)
    }

    @Test fun aLidPictureSmallerThanItsDoorGrowsOnlyInItsBands() {
        val pic = 119.4f; val door = 148f
        val a = PictureAxis(door, pic, edge = 1.8f, band = 2.2f)
        assertEquals(0f, a.map(0f), eps)
        assertEquals(door, a.map(pic), eps)
        assertEquals(door / 2, a.map(pic / 2), eps)                 // the middle stays in the middle
        // the ends are kept as they were
        assertEquals(1.8f, a.map(1.8f), eps)
        assertEquals(door - 1.8f, a.map(pic - 1.8f), eps)
        // and between the bands the picture is 1:1, only shifted
        assertEquals(a.map(40f) - a.map(30f), 10f, eps)
        // it never runs backwards
        val xs = a.breaks().toList()
        assertTrue(xs.zipWithNext().all { (p, q) -> a.map(q) > a.map(p) })
    }

    @Test fun `a turned deck finds the screen edges at its own two ends`() {
        assertEquals("left" to "right", deckEnds(0, "left", "top", "right", "bottom"))
        assertEquals("top" to "bottom", deckEnds(90, "left", "top", "right", "bottom"))
        assertEquals("bottom" to "top", deckEnds(270, "left", "top", "right", "bottom"))
    }
}
