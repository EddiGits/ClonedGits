package com.usage.claudewidget.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    groups.forEach { group ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                group.title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, top = 12.dp),
            )
            group.sections.forEach { s -> Section(s, s.id in open, { onToggle(s.id) }) { content(s.id) } }
        }
    }
}

@Composable
private fun Section(info: SectionInfo, open: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainer)
            .animateContentSize()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier.size(40.dp).background(info.color.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(info.iconRes), contentDescription = null, tint = info.color, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(info.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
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

/** Title of a part inside an open section. */
@Composable
internal fun PartTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 8.dp))
