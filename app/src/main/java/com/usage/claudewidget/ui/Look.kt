package com.usage.claudewidget.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usage.claudewidget.R
import kotlinx.coroutines.CoroutineScope

/** The settings screen is black by day and by night, as the widget's owner likes it. */
private val BLACK = darkColorScheme(
    primary = Color(0xFFE8896B),
    onPrimary = Color(0xFF1A1A19),
    primaryContainer = Color(0xFF4A2A20),
    onPrimaryContainer = Color(0xFFFFDBCF),
    secondaryContainer = Color(0xFF2C2C30),
    onSecondaryContainer = Color(0xFFF5F3EE),
    background = Color.Black,
    onBackground = Color(0xFFF5F3EE),
    surface = Color.Black,
    onSurface = Color(0xFFF5F3EE),
    surfaceVariant = Color(0xFF2C2C30),
    onSurfaceVariant = Color(0xFFA6A49C),
    surfaceContainer = Color(0xFF151517),
    surfaceContainerHigh = Color(0xFF1E1E21),
    surfaceContainerHighest = Color(0xFF2C2C30),
    outline = Color(0xFF55555A),
    outlineVariant = Color(0xFF2C2C30),
)

@Composable
internal fun BlackTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = BLACK, content = content)

private val POPUP_DARK = BLACK.copy(background = Color(0xFF101012), surface = Color(0xFF101012), onSurfaceVariant = Color(0xFFABA9A1))
private val POPUP_LIGHT = lightColorScheme(
    primary = Color(0xFFB0442A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBCF),
    onPrimaryContainer = Color(0xFF4A2A20),
    secondaryContainer = Color(0xFFE9E7E1),
    onSecondaryContainer = Color(0xFF1A1A19),
    background = Color.White,
    onBackground = Color(0xFF1A1A19),
    surface = Color.White,
    onSurface = Color(0xFF1A1A19),
    surfaceVariant = Color(0xFFE9E7E1),
    onSurfaceVariant = Color(0xFF62615C),
    surfaceContainer = Color(0xFFF4F3EF),
    surfaceContainerHigh = Color(0xFFF4F3EF),
    surfaceContainerHighest = Color(0xFFE4E2DB),
    outline = Color(0xFF98968F),
    outlineVariant = Color(0xFFE0DED7),
)

/** The pop-ups over the home screen are dark or light with the phone, as the widget is. */
@Composable
internal fun PopupTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) POPUP_DARK else POPUP_LIGHT, content = content)

@Composable
internal fun isDark(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** A soft light from the two upper corners; each screen has its own two colors. */
internal enum class Glow(val left: Color, val right: Color) {
    SETTINGS(Color(0xFF7C5CF0), Color(0xFF4C7DF0)),
    SESSIONS(Color(0xFF4C7DF0), Color(0xFF18A58A)),
    CHANNELS(Color(0xFFE8704F), Color(0xFFD34C8B)),
    TODO(Color(0xFF18A58A), Color(0xFF4C7DF0)),
    UPDATES(Color(0xFF18A58A), Color(0xFF4C7DF0)),
    ALERT(Color(0xFFE8704F), Color(0xFFE0A000)),
}

@Composable
internal fun Modifier.glow(glow: Glow): Modifier {
    val strength = if (isDark()) 0.34f else 0.28f
    return drawBehind {
        val reach = size.width * 0.75f
        // No higher than the light itself, so that a long screen has nothing more to draw.
        val lit = Size(size.width, minOf(size.height, reach))
        listOf(glow.left to size.width * 0.1f, glow.right to size.width * 0.95f).forEach { (color, x) ->
            drawRect(Brush.radialGradient(listOf(color.copy(alpha = strength), color.copy(alpha = 0f)), Offset(x, -10f), reach), size = lit)
        }
    }
}

/** Lets the light behind it through. */
@Composable
internal fun cardColor(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark()) 0.07f else 0.045f)

/** The bright colors of the dark screens, deep enough to read on a light one. */
@Composable
internal fun Color.onScreen(): Color = if (isDark()) this else lerp(this, Color.Black, 0.42f)

/** One section of the settings while it's closed: what it is, and in a few words how it stands. */
internal data class SectionInfo(
    val id: String,
    val title: String,
    val summary: String,
    val iconRes: Int,
    val color: Color,
    /** Something in it waits for the user, so the summary takes the accent color. */
    val waits: Boolean = false,
)

/** Work begun in a section goes on when the section is closed, and ends with the screen. */
internal val LocalWork = staticCompositionLocalOf<CoroutineScope> { error("No screen") }

internal data class SectionGroup(val title: String, val sections: List<SectionInfo>)

/** All sections, closed until a tap opens one. Only an open one draws, and runs, its [content]. */
@Composable
internal fun Sections(
    groups: List<SectionGroup>,
    open: Set<String>,
    onToggle: (String) -> Unit,
    content: @Composable (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    groups.forEach { group ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                group.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, top = 14.dp),
            )
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cardColor())) {
                group.sections.forEachIndexed { i, s ->
                    if (i > 0) Box(Modifier.padding(start = 70.dp, end = 18.dp).fillMaxWidth().height(1.dp).background(colors.onSurface.copy(alpha = 0.08f)))
                    Section(s, s.id in open, { onToggle(s.id) }) { content(s.id) }
                }
            }
        }
    }
}

@Composable
private fun Section(info: SectionInfo, open: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            IconTile(info.iconRes, info.color, 42.dp)
            Column(Modifier.weight(1f)) {
                Text(info.title, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = colors.onSurface)
                // Once open, the section itself says how things stand, and may just be changing it.
                if (!open) Text(
                    info.summary,
                    fontSize = 13.sp,
                    color = if (info.waits) colors.primary else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                painterResource(if (open) R.drawable.ic_collapse else R.drawable.ic_expand),
                contentDescription = if (open) "Close" else "Open",
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
        if (open) Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
    }
}

/** An icon on a tile that is lighter at its top. */
@Composable
internal fun IconTile(iconRes: Int, color: Color, size: Dp) {
    Box(
        Modifier.size(size).background(
            Brush.verticalGradient(listOf(color.copy(alpha = 0.38f), color.copy(alpha = 0.16f))), RoundedCornerShape(size * 0.34f),
        ),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(iconRes), contentDescription = null, tint = color, modifier = Modifier.size(size * 0.52f)) }
}

/** The name of a pop-up, on its top row. */
@Composable
internal fun PopupTitle(text: String, modifier: Modifier) = Text(
    text, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
    color = MaterialTheme.colorScheme.onSurface, modifier = modifier.padding(start = 8.dp),
)

/** Title of a part inside an open section. */
@Composable
internal fun PartTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 8.dp))
