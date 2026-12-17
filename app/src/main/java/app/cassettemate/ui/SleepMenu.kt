package app.cassettemate.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cassettemate.playback.Sleep
import app.cassettemate.playback.SleepTimer
import app.cassettemate.playback.minutesLeft
import kotlinx.coroutines.delay

private val AMBER = Color(0xFFE8A83A)
private val CREAM = Color(0xFFF2E6CC)

/** The minutes left on a running timer, kept current; null when it isn't counting down. */
@Composable
internal fun rememberMinutesLeft(sleep: Sleep): Int? {
    val until = sleep as? Sleep.Until ?: return null
    var left by remember(until) { mutableStateOf(minutesLeft(until.endsAt, SystemClock.elapsedRealtime())) }
    LaunchedEffect(until) {
        while (true) {
            left = minutesLeft(until.endsAt, SystemClock.elapsedRealtime())
            delay(1000)
        }
    }
    return left
}

/**
 * The sleep timer's choices: pick one and the menu shuts. One slot is the listener's own: empty, it opens a picker to
 * make a time; after that it's a choice like the rest, with "change" in its corner.
 */
@Composable
fun SleepMenu(sleep: Sleep, upright: Boolean, onPick: (Sleep) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var custom by remember { mutableStateOf(SleepTimer.custom(ctx)) }
    var making by remember { mutableStateOf(false) }   // the picker for their own time is out
    BackHandler { if (making) making = false else onClose() }
    val left = rememberMinutesLeft(sleep)
    // each choice: its big word, its small one, what it sets, and whether that's what is set now
    val choices = buildList {
        add(Choice("Off", "no timer", Sleep.Off, sleep == Sleep.Off))
        val running = (sleep as? Sleep.Until)?.minutes
        for (m in SleepTimer.MINUTES) add(Choice("$m", "minutes", Sleep.Until(0, m), running == m))
        val own = custom
        if (own == null) add(Choice("+", "my own time", null, false))
        else add(Choice("$own", "my minutes", Sleep.Until(0, own), running == own && own !in SleepTimer.MINUTES, change = true))
        add(Choice("End", "of this track", Sleep.TrackEnd, sleep == Sleep.TrackEnd))
    }
    val cols = if (upright) 2 else 4
    Box(
        Modifier.fillMaxSize().testTag("sleepMenu").background(Color(0xF00B0B0D))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("SLEEP TIMER", color = CREAM, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            Text(
                when {
                    left != null -> "Pausing in $left min"
                    sleep == Sleep.TrackEnd -> "Pausing when this track ends"
                    else -> "Pauses the music for you"
                },
                color = if (sleep == Sleep.Off) Color(0x99F2E6CC) else AMBER, fontSize = 14.sp,
            )
            Spacer(Modifier.height(2.dp))
            if (making) Picker(custom ?: running(sleep) ?: 20) { minutes ->
                SleepTimer.setCustom(ctx, minutes)
                onPick(Sleep.Until(0, minutes))
            }
            else for (row in choices.chunked(cols)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (ch in row) Box(Modifier.weight(1f).height(72.dp)) {
                    Tile(ch.on, Modifier.fillMaxSize(), { if (ch.sets == null) making = true else onPick(ch.sets) }) {
                        Text(ch.big, color = if (ch.on) AMBER else CREAM, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text(ch.small, color = Color(0x99F2E6CC), fontSize = 12.sp, textAlign = TextAlign.Center)
                    }
                    if (ch.change) Box(
                        Modifier.align(Alignment.TopEnd).testTag("sleepChange").clip(RoundedCornerShape(10.dp))
                            .clickable { making = true }.padding(horizontal = 8.dp, vertical = 6.dp),
                    ) { Text("change", color = AMBER, fontSize = 11.sp) }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Tile(on: Boolean, modifier: Modifier, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.clip(shape).background(Color(0xFF1B1A18))
            .border(if (on) 3.dp else 1.dp, if (on) AMBER else Color(0x33FFFFFF), shape).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, content = content,
    )
}

private fun running(sleep: Sleep) = (sleep as? Sleep.Until)?.minutes

/** Makes a time of your own: the minutes, a step or ten either way, and Start. */
@Composable
private fun Picker(from: Int, onStart: (Int) -> Unit) {
    var minutes by remember { mutableIntStateOf(from.coerceIn(SleepTimer.CUSTOM)) }
    Column(
        Modifier.testTag("sleepPicker"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("$minutes", color = AMBER, fontSize = 48.sp, fontWeight = FontWeight.Bold)
        Text(if (minutes == 1) "minute" else "minutes", color = Color(0x99F2E6CC), fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (step in listOf(-10, -1, 1, 10)) Tile(false, Modifier.weight(1f).height(56.dp), { minutes = (minutes + step).coerceIn(SleepTimer.CUSTOM) }) {
                Text(if (step > 0) "+$step" else "−${-step}", color = CREAM, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        Tile(true, Modifier.fillMaxWidth().height(56.dp), { onStart(minutes) }) {
            Text("Start", color = AMBER, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private class Choice(val big: String, val small: String, val sets: Sleep?, val on: Boolean, val change: Boolean = false)
