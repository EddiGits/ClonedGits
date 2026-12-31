package com.usage.claudewidget.ui

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usage.claudewidget.R
import com.usage.claudewidget.alert.EndAlerts
import com.usage.claudewidget.auth.LoginActivity
import com.usage.claudewidget.data.AuthState
import com.usage.claudewidget.data.FetchResult
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.data.UsageRepository
import com.usage.claudewidget.lock.PhoneLock
import com.usage.claudewidget.services.Services
import com.usage.claudewidget.todo.TodoList
import com.usage.claudewidget.todo.Todos
import com.usage.claudewidget.update.Push
import com.usage.claudewidget.update.Updates
import com.usage.claudewidget.widget.DisplayMode
import com.usage.claudewidget.widget.LiveService
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    /** Goes up each time the user comes back, as from one of Android's settings. */
    private var visits by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        visits++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Push.listen(this)
        LiveService.sync(this)
        PhoneLock.dropAdmin(this)
        setContent {
            BlackTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SetupScreen(
                        first = when (intent?.action) {
                            ACTION_CHANNELS -> CHANNELS
                            ACTION_REMINDERS -> REMINDERS
                            else -> null
                        },
                        visits,
                    )
                }
            }
        }
    }

    companion object {
        /** Opens the app with the channels at the top, for the channels pop-up. */
        const val ACTION_CHANNELS = "com.usage.claudewidget.CHANNELS"
        /** The same with the reminders, for the to-do pop-up. */
        const val ACTION_REMINDERS = "com.usage.claudewidget.REMINDERS"
    }
}

private const val APPS = "apps"
private const val CLAUDE = "claude"
private const val CHANNELS = "channels"
private const val ROWS = "rows"
private const val BARS = "bars"
private const val PHONE = "phone"
private const val SEARCH = "search"
private const val LOCK = "lock"
private const val EDIT = "edit"
private const val TODO = "todo"
private const val ALERTS = "alerts"
private const val REMINDERS = "reminders"
private const val POPUPS = "popups"
private const val REFRESH = "refresh"
private const val CHANGES = "changes"

/** [first] is a section that opens at the top. */
@Composable
private fun SetupScreen(first: String?, visits: Int) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    // Bumped after every fetch or change, so that what is stored is read again.
    var version by remember { mutableIntStateOf(0) }
    // Survives a turn of the phone and a visit to a sign-in page; a fresh start has all closed.
    var opened by rememberSaveable { mutableStateOf(first.orEmpty()) }
    val open = opened.split(',').filter { it.isNotEmpty() }.toSet()
    val work = rememberCoroutineScope()
    val groups = remember(version, visits, opened) { groups(context, storage, first) }

    Column(
        modifier = Modifier.fillMaxSize()
            .glow(Glow.SETTINGS)
            .safeDrawingPadding() // clear of the system bars and the keyboard
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Header(context.getString(R.string.app_name), "Version ${Updates.installed(context)}")
        CompositionLocalProvider(LocalWork provides work) {
            Sections(groups, open, onToggle = { opened = (if (it in open) open - it else open + it).joinToString(",") }) { id ->
                when (id) {
                    APPS -> AppsSection(version + visits, onChanged = { version++ })
                    CLAUDE -> ClaudeSection(version, onChanged = { version++ })
                    CHANNELS -> ChannelsSection(signedIn = storage.isLoggedIn, lookNow = first == CHANNELS)
                    ROWS -> RowsSection(version)
                    BARS -> BarsSection()
                    PHONE -> PhoneSection()
                    SEARCH -> SearchSection()
                    EDIT -> EditSection(visits)
                    TODO -> TodoSection()
                    LOCK -> LockSection(visits)
                    REMINDERS -> ReminderSection(visits)
                    POPUPS -> PopupSection(visits)
                    ALERTS -> AlertSection(visits)
                    REFRESH -> RefreshSection(onChanged = { version++ })
                    CHANGES -> ChangeLog()
                    else -> Services.byId(id)?.let { ServiceSection(it, version, onChanged = { version++ }) }
                }
            }
        }
    }
}

@Composable
internal fun Header(name: String, line: String) {
    Column(Modifier.padding(start = 6.dp, bottom = 4.dp)) {
        Text(name, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
        Text(line, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Every section with how it stands now. The channels come first where their pop-up asked for them. */
private fun groups(context: Context, s: Storage, first: String?): List<SectionGroup> {
    // The night colors, as the screen is black by day too.
    val night = Configuration(context.resources.configuration).apply {
        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
    }.let(context::createConfigurationContext)
    fun color(res: Int) = Color(night.getColor(res))
    val gray = Color(0xFFB9B7B0)
    val channels = SectionInfo(
        CHANNELS, "Claude Duet channels", s.channels.size.let { if (it == 0) "None chosen yet" else "$it behind the widget's channels button" },
        R.drawable.ic_chat, color(R.color.accent),
    )
    val (updates, waits) = appsSummary(context)
    val shown = Services.ALL.count { it.isShown(s) } + if (s.shownChoice(UsageWidget.CLAUDE) != false) 1 else 0
    val alertsWait = s.endAlerts && !Settings.canDrawOverlays(context) && !EndAlerts.canNotify(context)
    return listOf(
        SectionGroup(
            "Apps",
            listOf(SectionInfo(APPS, "Your apps", updates, R.drawable.ic_apps, color(R.color.accent), waits)),
        ),
        SectionGroup(
            "AI services",
            listOf(
                SectionInfo(
                    CLAUDE, "Claude",
                    if (!s.isLoggedIn || s.authState == AuthState.NEEDS_LOGIN) "Tap to sign in"
                    else if (s.hasSnapshot) "${s.sevenDayUtil.toInt()}% of the week used" else "Signed in",
                    R.drawable.ic_usage, color(R.color.accent), waits = !s.isLoggedIn || s.authState == AuthState.NEEDS_LOGIN,
                )
            ) + Services.ALL.map { service ->
                val meter = s.serviceSnapshot(service.id)?.meters?.firstOrNull()
                val connected = service.isConnected(s)
                val broken = connected && s.serviceNeedsAuth(service.id)
                SectionInfo(
                    service.id, service.title,
                    when {
                        broken -> "Needs a new sign-in or key"
                        !connected -> "Not connected"
                        meter == null -> "Waiting for the first figures"
                        else -> listOfNotNull(meter.usedPct?.let { "${it.roundToInt()}% used" }, meter.value).joinToString(" · ")
                    },
                    R.drawable.ic_usage, color(service.barColorRes), broken,
                )
            },
        ),
        SectionGroup(
            "On the widget",
            listOf(
                SectionInfo(ROWS, "Rows and names", "$shown rows shown", R.drawable.ic_rows, gray),
                SectionInfo(
                    BARS, "Look of the rows",
                    when (s.displayMode) {
                        DisplayMode.USAGE -> "Names and a usage bar"
                        DisplayMode.TIME -> "Names and a time bar"
                        DisplayMode.BOTH -> "Icons, a time line and a ring"
                    },
                    R.drawable.ic_usage, gray,
                ),
                SectionInfo(
                    PHONE, "Battery and ring volume",
                    when {
                        s.batteryBar && s.ringLine -> "Both on"
                        s.batteryBar -> "Battery on"
                        s.ringLine -> "Ring volume on"
                        else -> "Off"
                    },
                    R.drawable.ic_battery, color(R.color.reset_soon),
                ),
                SectionInfo(
                    TODO, "Reminders and to-do list",
                    TodoList.open(s.todos).size.let { if (it == 0) "Nothing left" else "$it left" } + if (Todos.isShared(context)) ", shared with Claude" else "",
                    R.drawable.ic_todo, color(R.color.button_todo),
                ),
                SectionInfo(SEARCH, "Search bar", if (s.searchShortcut == null) "Pick Nova's search once" else "Opens Nova's search", R.drawable.ic_search, gray),
                SectionInfo(
                    EDIT, "Edit button",
                    if (!s.editButton) "Off" else editChatName(s)?.let { "Opens $it" } ?: "Asks once which chat it opens",
                    R.drawable.ic_edit, gray,
                ),
                SectionInfo(LOCK, "Lock button", if (PhoneLock.isAllowed(context)) "Locks the phone" else "Off", R.drawable.ic_lock, gray),
            ),
        ),
        SectionGroup(
            "More",
            listOf(
                reminderSummary(context, s).let { (line, waits) -> SectionInfo(REMINDERS, "Reminders", line, R.drawable.ic_bell, color(R.color.accent), waits) },
                popupSummary(context).let { (line, waits) -> SectionInfo(POPUPS, "Pop-ups from Claude", line, R.drawable.ic_chat, color(R.color.accent), waits) },
                SectionInfo(
                    ALERTS, "Alerts",
                    if (!s.endAlerts) "Off" else if (alertsWait) "Android wants your okay" else "When credit is left and ends soon",
                    R.drawable.ic_bell, gray, alertsWait,
                ),
                SectionInfo(REFRESH, "Refresh and test", "Every 15 minutes, by itself", R.drawable.ic_refresh, gray),
                SectionInfo(CHANGES, "What's new", "In version ${Updates.installed(context)}", R.drawable.ic_info, gray),
            ),
        ),
    ).let { all ->
        if (first == CHANNELS) listOf(SectionGroup("Channels", listOf(channels))) + all
        else all.map { if (it.title == "On the widget") it.copy(sections = listOf(channels) + it.sections) else it }
    }.let { all ->
        if (first != REMINDERS) all else {
            val (top, rest) = all.flatMap { it.sections }.partition { it.id == REMINDERS }
            listOf(SectionGroup("From your calendar", top)) + all.map { it.copy(sections = it.sections.filter { s -> s in rest }) }
        }
    }
}

@Composable
private fun ClaudeSection(version: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val status = remember(version) { describe(storage) }
    val login = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onChanged() }
    Text(status, style = MaterialTheme.typography.bodyMedium)
    Button(onClick = { login.launch(Intent(context, LoginActivity::class.java)) }) {
        Text(if (storage.isLoggedIn) "Re-sign in" else "Sign in")
    }
}

@Composable
private fun RefreshSection(onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = LocalWork.current
    var debug by remember { mutableStateOf("") }
    Quiet("Android can hold the refresh back to save battery, unless that is switched off for this app.")
    OutlinedButton(onClick = { requestBatteryExemption(context) }) { Text("Disable battery optimization") }
    OutlinedButton(onClick = {
        scope.launch {
            debug = "Fetching…"
            debug = when (val r = UsageRepository(context).refresh()) {
                is FetchResult.Success -> {
                    UsageWidget.updateAll(context)
                    buildString {
                        r.snapshot.fiveHour?.let { append("5-hour: ${it.utilization}%   ") }
                        append("weekly: ${r.snapshot.sevenDay.utilization}%")
                        r.snapshot.extras.forEach {
                            append("\n${it.label}: ${it.window.utilization}%")
                        }
                        append("\nkeys: ${r.snapshot.topLevelKeys.joinToString(", ")}")
                        // Raw value per key, so unexpected window shapes are visible.
                        runCatching {
                            val root = org.json.JSONObject(r.snapshot.rawBody)
                            r.snapshot.topLevelKeys.forEach { k ->
                                append("\n$k = ${root.opt(k).toString().take(1500)}")
                            }
                        }
                    }
                }
                is FetchResult.NeedsLogin -> "Session expired. Sign in again."
                is FetchResult.Soft -> "Transient: ${r.reason}"
            }
            Services.refreshConnected(context)
            UsageWidget.updateAll(context)
            onChanged()
        }
    }) { Text("Test fetch now") }
    if (debug.isNotBlank()) SelectionContainer { Quiet(debug) }
}

private fun describe(s: Storage): String = buildString {
    append(if (s.isLoggedIn) "Signed in ✓" else "Not signed in")
    append("\norg: ").append(s.orgId ?: "-")
    if (s.hasSnapshot) {
        append("\nlast:")
        if (s.fiveHourUtil >= 0f) append(" 5-hour ").append(s.fiveHourUtil.toInt()).append("% ")
        append(" weekly ").append(s.sevenDayUtil.toInt()).append("%")
    }
}

private fun requestBatteryExemption(context: Context) {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    if (!pm.isIgnoringBatteryOptimizations(context.packageName)) {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(intent)
    }
}
