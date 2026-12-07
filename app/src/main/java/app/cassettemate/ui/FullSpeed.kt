package app.cassettemate.ui

import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/**
 * Runs [block]'s animations at the length they were written to be. Android's animation speed setting shortens them
 * (the R4 has it at 0.5×), and a tape going in or coming out is meant to be seen. Animations turned right off stay off.
 */
internal suspend fun atFullSpeed(block: suspend CoroutineScope.() -> Unit) {
    val set = currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f
    withContext(object : MotionDurationScale { override val scaleFactor = if (set == 0f) 0f else 1f }, block)
}
