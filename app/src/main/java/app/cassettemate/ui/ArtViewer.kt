package app.cassettemate.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag

private const val MAX_ZOOM = 8f

/** How far the viewer is zoomed in ([zoom]) and where the zoomed picture's top-left corner sits ([tx], [ty]). */
class ViewerZoom {
    var zoom by mutableFloatStateOf(1f)
    var tx by mutableFloatStateOf(0f)
    var ty by mutableFloatStateOf(0f)

    /** A step of a gesture on a [w] × [h] screen: zoom by [z] around [centre], then drag by [pan] (only while zoomed in). */
    fun step(w: Float, h: Float, z: Float, centre: Offset?, pan: Offset) {
        if (z != 1f && centre != null) {
            val nz = (zoom * z).coerceIn(1f, MAX_ZOOM)
            tx = centre.x - (centre.x - tx) * nz / zoom
            ty = centre.y - (centre.y - ty) * nz / zoom
            zoom = nz
        }
        if (zoom > 1f) { tx += pan.x; ty += pan.y }
        // keep the picture covering the screen it started in: no dragging it off into the black
        tx = tx.coerceIn(w * (1 - zoom), 0f)
        ty = ty.coerceIn(h * (1 - zoom), 0f)
    }
}

/**
 * The album art full screen on black, uncropped (as the mock-up's viewer). Pinch to zoom (up to 8×) around your
 * fingers, drag to look around while zoomed, and a tap without moving closes it, as does Back.
 */
@Composable
fun ArtViewer(art: Bitmap, state: ViewerZoom = remember { ViewerZoom() }, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val close by rememberUpdatedState(onClose)
    val slop = with(LocalDensity.current) { 6f * density }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        Image(
            art.asImageBitmap(), contentDescription = "Album art",
            contentScale = ContentScale.Fit, filterQuality = FilterQuality.High,
            modifier = Modifier.fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = state.zoom; scaleY = state.zoom; translationX = state.tx; translationY = state.ty
                },
        )
        // touches are read on the unzoomed screen, so the picture moving under the fingers doesn't shift them
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().testTag("artViewer").pointerInput(w, h) {
            awaitEachGesture {
                val down = awaitFirstDown()
                var moved = false
                var fingers = 1
                while (true) {
                    val ev = awaitPointerEvent()
                    val pressed = ev.changes.count { it.pressed }
                    fingers = maxOf(fingers, pressed)
                    if (pressed == 0) break
                    val c = ev.changes.firstOrNull { it.id == down.id }
                    if (c != null && (c.position - down.position).getDistance() > slop) moved = true
                    // pinch: zoom around the point between the fingers; one or two fingers drag while zoomed in
                    val ctr = if (pressed >= 2) ev.calculateCentroid(useCurrent = true).takeIf { it != Offset.Unspecified } else null
                    state.step(w, h, if (pressed >= 2) ev.calculateZoom() else 1f, ctr, ev.calculatePan())
                    ev.changes.forEach { it.consume() }
                }
                if (!moved && fingers == 1) close()
            }
        })
    }
}
