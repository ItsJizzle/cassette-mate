package app.cassettemate.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One app icon the user can pick: an `<activity-alias>` of MainActivity, with the icon's own background and foreground. */
internal data class AppIcon(val alias: String, val label: String, @DrawableRes val fg: Int, val bg: Long)

/**
 * The launcher icon is whichever alias is switched on. Switching turns the picked one on and every other off; the
 * launcher catches up in a few seconds, and a copy of the old icon on the home screen may be taken away by it.
 */
internal object AppIcons {
    private fun component(ctx: Context, a: AppIcon) = ComponentName(ctx.packageName, "app.cassettemate.${a.alias}")

    fun current(ctx: Context): AppIcon {
        val pm = ctx.packageManager
        return APP_ICONS.firstOrNull { a ->
            when (pm.getComponentEnabledSetting(component(ctx, a))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> a == APP_ICONS.first()   // as the manifest has it
                else -> false
            }
        } ?: APP_ICONS.first()
    }

    fun set(ctx: Context, pick: AppIcon) {
        val pm = ctx.packageManager
        // the new one on before the old one off, so the app always has a way in from the launcher
        pm.setComponentEnabledSetting(component(ctx, pick), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        for (a in APP_ICONS) if (a != pick)
            pm.setComponentEnabledSetting(component(ctx, a), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
    }
}

/** The icon as a launcher shows it: the middle 72 of the adaptive icon's 108, in a rounded square. */
@Composable
internal fun AppIconImage(a: AppIcon, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * .23f)).background(Color(a.bg)),
        contentAlignment = Alignment.Center,
    ) { Image(painterResource(a.fg), null, Modifier.requiredSize(size * 1.5f)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppIconPicker() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(AppIcons.current(ctx)) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Pick the icon on your home screen and app drawer. The launcher can take a few seconds to show it, and may " +
            "take a copy of the old icon off your home screen: add the new one back from the app drawer.", color = Dim, fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (a in APP_ICONS) {
                val picked = a == on
                AppIconImage(
                    a, 64.dp,
                    Modifier
                        .semantics { contentDescription = a.label; selected = picked }
                        .clickable { if (!picked) { AppIcons.set(ctx, a); on = a } }
                        .border(3.dp, if (picked) Accent else Color.Transparent, RoundedCornerShape(64.dp * .23f + 5.dp))
                        .padding(5.dp),
                )
            }
        }
        Text("Now: ${on.label}", color = Dim, fontSize = 13.sp)
    }
}
