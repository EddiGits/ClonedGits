package com.usage.claudewidget.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.usage.claudewidget.R

/** Stands for the app's name in a line. */
private const val APP = "%app"

/** Newest first. Add a version here with each release. */
private val CHANGES = listOf(
    "1.25" to listOf(
        "Works with EddiDo: with both apps on the same list, only EddiDo brings up its items, so nothing comes twice",
        "EddiDo can take over the connection to your sender from here, with nothing to type",
        "A note sent to your phone is called a note",
    ),
    "1.24" to listOf("A new app icon, a glowing ring like the widget's own, also in one color for Android's themed icons"),
    "1.23" to listOf(
        "Reminders in the settings name each reminder found in your calendar with its time, and say how the phone's own calendar sync stands",
        "Choose the account of your reminders once, and Look now fetches that calendar first",
    ),
    "1.22" to listOf(
        "When a reminder from your calendar is missing, the app says why: the to-do pop-up in a line, and Reminders in the settings with how many events it read from each calendar",
        "Reminders in a calendar that is hidden in Google Calendar count too",
    ),
    "1.21" to listOf(
        "Your coming reminders and a to-do list behind one button on the widget. Add, tick, edit and drag what is on the list; one with a time comes up as a reminder",
        "Each new version of your apps comes up once as a pop-up, with Install and Later",
        "With your sender connected, any of your Claude sessions can see that list and change it when you ask",
        "A lower widget ends its rows on a whole one; the others are a swipe away",
    ),
    "1.20" to listOf(
        "A new look for the widget, the sessions, the channels, the settings and the update pop-up: soft light at the top, brighter lines and rings, round buttons",
        "The pop-ups are dark or light with the phone",
        "On a high widget the rows use all the room above the battery",
    ),
    "1.19" to listOf(
        "Your reminders pop up over any app and over the lock screen, with Done and Snooze. Allow the calendar once, under Reminders",
        "Your Claude sessions can show a pop-up here when they are done, wait on you or need an answer, through your own sender",
    ),
    "1.18" to listOf(
        "The battery and the ring volume turn all red when they are low, and the ring volume also on vibrate or silent",
        "The search bar, the settings and the lock are on a last row of their own",
        "A pencil opens the chat in which you change this widget; the first tap asks which one",
        "The sessions pop-up takes your groups from Claude; what you move stays where you put it",
    ),
    "1.17" to listOf(
        "The lock on the widget no longer asks for the PIN: your fingerprint opens the phone again. Switch it on once in Android's accessibility list",
        "Alert Bars is started when the ring volume gets low or the phone is on vibrate or silent; there is a switch under Battery and ring volume",
    ),
    "1.16" to listOf(
        "Rows without words: the service's icon, one line for the time, the days left and a ring with the percent used",
        "A stroke for each day on the line; pick strokes, dots or nothing under Look of the rows",
        "Tap the Claude or ElevenLabs icon for its details; Edit under Rows and names takes your own icon",
        "Your channels are behind their own button beside the sessions menu, by name and in your order",
        "A lock beside the settings locks the phone; Android wants your okay once",
    ),
    "1.15" to listOf(
        "New Claude Code pop-up: hold a session or a group and drag it to any place",
        "Hold one and keep still for its options: move, pin, hide, archive, rename, color and more",
        "Make groups and move several sessions at once; Undo takes back the last change",
        "Paste a whole list with its groups, or load a My Sessions backup; names without a link get it later",
    ),
    "1.14" to listOf(
        "A tap on the battery opens the phone's battery settings",
        "A tap on the ring volume also shows the phone's volume bar",
        "The label under the ring volume isn't cut off any more",
    ),
    "1.13" to listOf(
        "Battery and ring volume as round gauges, side by side",
        "A full search bar beside the refresh button",
    ),
    "1.12" to listOf("Nothing new: a test of instant updates"),
    "1.11" to listOf(
        "Black settings with a new look; every section opens and closes with a tap",
        "All your own apps in the settings, with check and update; a key opens the private ones",
        "A gap between the channel icons and the line below them",
    ),
    "1.10" to listOf(
        "New name: $APP",
        "Updates of your other apps show on the widget by name; a tap opens them in a pop-up",
        "Live battery and ring volume lines, red when low as in Alert Bars; each has a switch and a limit",
        "A tap on the ring volume line sets it to 80%",
        "The arrows open and close faster",
        "With the time bar alone, each row shows the days and the percent used too",
        "Time bars fill toward the end, in their service's color, and turn red in the last 10%, which you can change",
        "A pop-up when credit is left and its time ends soon; allow it once under Alerts",
        "Search button that opens Nova's search; pick it once from Nova's list",
    ),
    "1.9" to listOf(
        "The Update button shows as soon as a new version is out; every refresh still looks too",
    ),
    "1.8" to listOf(
        "Drag your Claude Duet channels into any order; the widget follows at once",
        "Refresh button beside the last check; every refresh button also looks for a new version",
    ),
    "1.7" to listOf(
        "ElevenLabs has an arrow on the widget that opens all its credits",
        "An open arrow shows only that service; close it to see them all",
        "Looks for a new version at every refresh, about each 15 minutes, and shows it on the widget",
    ),
    "1.6" to listOf(
        "Claude API credit shows the plan's credit from the Console, not the bought balance",
        "ChatGPT API credit counts from what was granted, as the first month can be smaller",
        "Both say when there's no credit yet, and why",
    ),
    "1.5" to listOf(
        "Three modes: usage, time left, or both",
        "One Claude row, with an arrow for All models and Fable",
        "Pop-up with your Claude Code sessions in groups, and a search over sessions and channels",
        "Channels in one row, with icons, own names and a plus",
        "Manus and ElevenLabs as percent used or number left",
        "ElevenLabs counts 2 million a month; all credits are in the app",
        "API credits of Claude and ChatGPT",
        "Choose and rename what the widget shows",
        "Update button in the app, and on the widget when a new version is out",
        "Slim last line with the last check, sessions and settings",
    ),
    "1.4" to listOf(
        "Yellow and red bars, and a green time when a reset is near",
        "Channel lookup, and no title bar",
    ),
)

@Composable
internal fun ChangeLog() {
    val name = LocalContext.current.getString(R.string.app_name)
    CHANGES.forEach { (version, lines) ->
        PartTitle(version)
        lines.forEach { Quiet("• ${it.replace(APP, name)}") }
    }
}
