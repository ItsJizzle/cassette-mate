package app.cassettemate.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import kotlin.math.ceil

private val AMBER = Color(0xFFE8A83A)

/**
 * How many columns the lids sit in: the fewest that still show every tile without scrolling (so each is as big as it
 * can be), or [fallback] when even the most don't fit.
 */
internal fun lidColumns(count: Int, width: Dp, height: Dp, aspect: Float, fallback: Int): Int {
    val pad = 12f; val head = 56f; val label = 26f
    for (cols in 2..7) {
        val tileW = (width.value - pad * (cols + 1)) / cols
        val rows = ceil(count / cols.toFloat())
        if (rows * (tileW / aspect + label + pad) + head + pad <= height.value) return cols
    }
    return fallback
}

/**
 * The lids to choose from, each shown as it would look on this player: tap one to fit it. [names] are in the same
 * order as [thumbs] (the first is no lid), [selected] is the one on now, and a thumbnail still being drawn is null.
 */
@Composable
fun LidMenu(
    names: List<String>, thumbs: List<Bitmap?>, selected: Int, aspect: Float, upright: Boolean,
    onPick: (Int) -> Unit, onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    BoxWithConstraints(
        Modifier.fillMaxSize().testTag("lidMenu").background(Color(0xF00B0B0D))
            .clickable(interactionSource = remember0(), indication = null, onClick = onClose),
    ) {
        val cols = lidColumns(names.size, maxWidth, maxHeight, aspect, if (upright) 2 else 4)
        // what's left over once the tiles are all in goes above them, so they sit in the middle of the screen
        val rows = ceil(names.size / cols.toFloat())
        val tileH = (maxWidth.value - 12f * (cols + 1)) / cols / aspect + 26f
        val spare = ((maxHeight.value - 56f - 24f - rows * (tileH + 12f)) / 2f).coerceAtLeast(0f)
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("LIDS", color = Color(0xFFF2E6CC), fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                Text("  tap one to fit it", color = Color(0x99F2E6CC), fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("CLOSE", color = Color(0xCCF2E6CC), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            }
            LazyVerticalGrid(
                GridCells.Fixed(cols), Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = spare.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(names) { i, name ->
                    val on = i == selected
                    Column(Modifier.clickable(interactionSource = remember0(), indication = null) { onPick(i) }) {
                        val shape = RoundedCornerShape(10.dp)
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(aspect).clip(shape).background(Color(0xFF1B1A18))
                                .border(if (on) 3.dp else 1.dp, if (on) AMBER else Color(0x33FFFFFF), shape),
                        ) {
                            thumbs.getOrNull(i)?.takeIf { !it.isRecycled }?.let {
                                Image(it.asImageBitmap(), name, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.Medium)
                            }
                        }
                        Text(
                            name, color = if (on) AMBER else Color(0xFFE9E0CF), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable private fun remember0() = androidx.compose.runtime.remember { MutableInteractionSource() }
