package com.usage.claudewidget.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usage.claudewidget.R
import com.usage.claudewidget.alert.Pill
import com.usage.claudewidget.update.Offer

/**
 * A new version that came up by itself, in the look of the messages: one app large, or several as a list.
 * [free] while nothing is being installed; [needsOkay] where Android's setting for installs is still off.
 */
@Composable
internal fun NewVersions(
    offers: List<Offer>, steps: Map<String, Step>, free: Boolean, needsOkay: Boolean, icon: (String) -> ImageBitmap?,
    onInstall: (Offer) -> Unit, onAllow: () -> Unit, close: () -> Unit,
) {
    if (offers.isEmpty()) return
    val glow = with(LocalDensity.current) { 140.dp.toPx() }
    Column(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(GREEN.copy(alpha = 0.26f), Color.Transparent), startY = 0f, endY = glow))
            .animateContentSize().padding(22.dp),
    ) {
        val one = offers.singleOrNull()
        if (one != null) One(one, steps[one.packageName], icon) else {
            Text("${offers.size} updates are ready", fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Column(
                Modifier.padding(top = 16.dp).weight(1f, fill = false).clip(RoundedCornerShape(20.dp)).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { offers.forEach { InList(it, steps[it.packageName], free, icon, onInstall) } }
        }
        if (needsOkay) {
            Words("Android needs your okay once: allow Eddi Station to install apps, then come back here.", Modifier.padding(top = 16.dp))
            Pill("Open the setting", Modifier.padding(top = 12.dp).fillMaxWidth(), GREEN.onScreen(), onTap = onAllow)
        }
        val step = one?.let { steps[it.packageName] }
        Row(Modifier.padding(top = if (one == null) 14.dp else 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val ends = when {
                !free -> "Cancel"
                offers.all { steps[it.packageName] is Step.Done } -> "Close"
                else -> "Later"
            }
            Pill(ends, Modifier.weight(1f), onTap = close)
            if (one != null && free && step !is Step.Done) {
                Pill(if (step is Step.Failed) "Try again" else "Install", Modifier.weight(1f), GREEN.onScreen()) { onInstall(one) }
            }
        }
    }
}

@Composable
private fun ColumnScope.One(offer: Offer, step: Step?, icon: (String) -> ImageBitmap?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Face(offer, 52.dp, icon)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(offer.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
            Row(Modifier.padding(top = 2.dp)) {
                Text("Update", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = GREEN.onScreen())
                Text(" · you have ${offer.installed}", fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Text(
        if (step is Step.Done) "Version ${offer.version} is installed" else "Version ${offer.version} is ready",
        fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 20.dp),
    )
    if (offer.notes.isNotEmpty() && step !is Step.Done) Column(
        Modifier.padding(top = 10.dp).weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { offer.notes.forEach { Words(it) } }
    Progress(step, Modifier.padding(top = 16.dp))
}

@Composable
private fun InList(offer: Offer, step: Step?, free: Boolean, icon: (String) -> ImageBitmap?, onInstall: (Offer) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cardColor()).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Face(offer, 40.dp, icon)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(offer.name, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                Text("${offer.installed} → ${offer.version}", fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                step is Step.Done -> Icon(painterResource(R.drawable.ic_check), "Updated", Modifier.padding(end = 8.dp).size(22.dp), tint = GREEN.onScreen())
                free -> Pill(if (step is Step.Failed) "Try again" else "Install", Modifier.width(92.dp), GREEN.onScreen(), height = 40.dp) { onInstall(offer) }
            }
        }
        if (step == null) offer.notes.forEach { Words(it, Modifier.padding(top = 6.dp), 14) }
        Progress(step, Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun Progress(step: Step?, modifier: Modifier) {
    when (step) {
        is Step.Busy -> Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (step.percent != null) LinearProgressIndicator(
                progress = { step.percent / 100f }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = GREEN.onScreen(), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            Words(step.message, size = 14)
        }
        is Step.Failed -> Text(step.reason, modifier, fontSize = 14.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.error)
        else -> Unit
    }
}

@Composable
private fun Words(text: String, modifier: Modifier = Modifier, size: Int = 16) =
    Text(text, modifier, fontSize = size.sp, lineHeight = (size * 1.38f).sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** The app's own icon, or its first letter. */
@Composable
private fun Face(offer: Offer, size: Dp, icon: (String) -> ImageBitmap?) {
    val picture = icon(offer.packageName)
    if (picture != null) Image(picture, contentDescription = null, modifier = Modifier.size(size))
    else Box(Modifier.size(size).background(GREEN, CircleShape), contentAlignment = Alignment.Center) {
        Text(offer.name.take(1).uppercase(), fontSize = (size.value * 0.46f).sp, fontWeight = FontWeight.Bold, color = Color(0xFF101012))
    }
}
