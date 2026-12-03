package app.cassettemate

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import app.cassettemate.ui.ArtViewer
import app.cassettemate.ui.ViewerZoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.rules.ExternalResource
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import org.junit.Rule
import org.robolectric.Shadows
import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The art viewer's touches: pinch zooms, a drag looks around while zoomed, a plain tap closes it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w667dp-h375dp")
class ArtViewerTest {
    /** The compose test host activity, made known to Robolectric before the compose rule starts it, so these run in release builds too (CI runs those). */
    @get:Rule(order = 0) val host = object : ExternalResource() {
        override fun before() {
            val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
            val cn = ComponentName(ctx.packageName, ComponentActivity::class.java.name)
            Shadows.shadowOf(ctx.packageManager).apply {
                addOrUpdateActivity(ActivityInfo().apply { name = cn.className; packageName = cn.packageName })
                addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            }
        }
    }
    @get:Rule(order = 1) val rule = createComposeRule()
    private val art = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)

    @Test fun pinchZoomsAroundTheFingers_dragPans_tapCloses() {
        val z = ViewerZoom()
        var closed = 0
        rule.setContent { ArtViewer(art, z) { closed++ } }
        val v = rule.onNodeWithTag("artViewer")

        v.performTouchInput { pinch(start0 = center - Offset(40f, 0f), end0 = center - Offset(160f, 0f), start1 = center + Offset(40f, 0f), end1 = center + Offset(160f, 0f)) }
        rule.waitForIdle()
        assertEquals("fingers 4× further apart: 4× zoom", 4f, z.zoom, .3f)
        assertEquals("pinching didn't close it", 0, closed)
        val tx = z.tx

        v.performTouchInput { swipe(center, center + Offset(100f, 0f), 200) }
        rule.waitForIdle()
        assertTrue("dragged right while zoomed", z.tx > tx)
        assertEquals(0, closed)

        v.performTouchInput { click(center) }
        rule.waitForIdle()
        assertEquals("a tap closes it", 1, closed)
    }

    @Test fun cannotZoomOutPastFit_orDragWhenNotZoomed() {
        val z = ViewerZoom()
        rule.setContent { ArtViewer(art, z) {} }
        val v = rule.onNodeWithTag("artViewer")
        v.performTouchInput { pinch(start0 = center - Offset(160f, 0f), end0 = center - Offset(20f, 0f), start1 = center + Offset(160f, 0f), end1 = center + Offset(20f, 0f)) }
        v.performTouchInput { swipe(center, center + Offset(150f, 80f), 200) }
        rule.waitForIdle()
        assertEquals(1f, z.zoom, 0f)
        assertEquals(0f, z.tx, 0f); assertEquals(0f, z.ty, 0f)
    }

    @Test fun zoomIsCappedAtEight_andThePictureNeverLeavesTheScreen() {
        val z = ViewerZoom()
        repeat(10) { z.step(1000f, 500f, 2f, Offset(900f, 450f), Offset.Zero) }
        assertEquals(8f, z.zoom, 0f)
        z.step(1000f, 500f, 1f, null, Offset(100000f, 100000f))
        assertEquals(0f, z.tx, 0f); assertEquals(0f, z.ty, 0f)
        z.step(1000f, 500f, 1f, null, Offset(-100000f, -100000f))
        assertEquals(1000f * (1 - 8f), z.tx, .01f); assertEquals(500f * (1 - 8f), z.ty, .01f)
        assertFalse(z.zoom > 8f)
    }
}
