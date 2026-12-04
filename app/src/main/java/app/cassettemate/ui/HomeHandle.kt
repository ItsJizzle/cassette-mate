package app.cassettemate.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

object HomeBar {
    /** Set while something else needs that edge (the keys tray, whose rail buttons sit there when it's out). */
    val blocked = androidx.compose.runtime.mutableStateOf(false)
}

/**
 * Android's home bar sits along the bottom of the screen as drawn, which is a side edge when the player is held upright
 * over the landscape deck. This draws a thin bar like it along the player's real bottom edge instead: swipe in from it
 * to go to the home screen. It shows only when the two bottoms differ ([Hold.turn] isn't 0).
 */
@Composable
fun BoxScope.HomeHandle() {
    val turn = Hold.turn.intValue
    if (turn == 0 || HomeBar.blocked.value) return
    val ctx = LocalContext.current
    var pull by remember { mutableFloatStateOf(0f) }    // how far it's been dragged in, in px
    val side = turn != 180                                // on a side edge of the screen (else the top)
    val align = when (turn) { 90 -> Alignment.CenterStart; 270 -> Alignment.CenterEnd; else -> Alignment.TopCenter }
    val long = 150.dp; val deep = 22.dp
    Box(
        Modifier.align(align).size(if (side) deep else long, if (side) long else deep)
            .systemGestureExclusion()                     // the side edges' back gesture stays out of it
            .pointerInput(turn) {
                val goAt = 40.dp.toPx()
                detectDragGestures(
                    onDragEnd = { if (pull > goAt) goHome(ctx); pull = 0f },
                    onDragCancel = { pull = 0f },
                ) { ch, d ->
                    ch.consume()
                    val inward = when (turn) { 90 -> d.x; 270 -> -d.x; else -> d.y }
                    pull = (pull + inward).coerceAtLeast(0f)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // the bar, 4 dp thick, 6 dp in from the edge, following the finger a little way in
            val t = 4.dp.toPx(); val len = 108.dp.toPx(); val gap = 6.dp.toPx() + minOf(pull * .25f, 14.dp.toPx())
            val (tl, sz) = when (turn) {
                90 -> Offset(gap, (size.height - len) / 2) to Size(t, len)
                270 -> Offset(size.width - gap - t, (size.height - len) / 2) to Size(t, len)
                else -> Offset((size.width - len) / 2, gap) to Size(len, t)
            }
            val r = CornerRadius(t / 2)
            // a faint dark edge so it shows on light pictures too
            drawRoundRect(Color(0x59000000), tl - Offset(1.dp.toPx(), 1.dp.toPx()), Size(sz.width + 2.dp.toPx(), sz.height + 2.dp.toPx()), CornerRadius(t / 2 + 1.dp.toPx()))
            drawRoundRect(Color(0xD9FFFFFF), tl, sz, r)
        }
    }
}

private fun goHome(ctx: Context) {
    ctx.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
