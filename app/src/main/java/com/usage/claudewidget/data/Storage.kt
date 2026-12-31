package com.usage.claudewidget.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.usage.claudewidget.alert.ReminderMark
import com.usage.claudewidget.services.ServiceSnapshot
import com.usage.claudewidget.todo.ListDuty
import com.usage.claudewidget.todo.Todo
import com.usage.claudewidget.todo.TodoChange
import com.usage.claudewidget.todo.TodoList
import com.usage.claudewidget.widget.Battery
import com.usage.claudewidget.widget.DayMarks
import com.usage.claudewidget.widget.DisplayMode
import com.usage.claudewidget.widget.RingVolume
import com.usage.claudewidget.widget.TimeFmt
import org.json.JSONArray
import org.json.JSONObject

/**
 * Two-tier storage:
 *  - [secure]   EncryptedSharedPreferences for credentials (sessionKey, cf_clearance, UA, orgId).
 *  - [snapshot] Plain prefs for the non-secret usage snapshot the widget renders on every frame.
 */
class Storage private constructor(
    private val secure: SharedPreferences,
    private val snapshot: SharedPreferences,
) {
    // ---- credentials (encrypted) ----
    var sessionKey: String?
        get() = secure.getString("sessionKey", null)
        set(v) = secure.edit().putString("sessionKey", v).apply()

    var cfClearance: String?
        get() = secure.getString("cf_clearance", null)
        set(v) = secure.edit().putString("cf_clearance", v).apply()

    var userAgent: String?
        get() = secure.getString("user_agent", null)
        set(v) = secure.edit().putString("user_agent", v).apply()

    var orgId: String?
        get() = secure.getString("org_id", null)
        set(v) = secure.edit().putString("org_id", v).apply()

    val isLoggedIn: Boolean get() = !sessionKey.isNullOrBlank()

    fun clearCredentials() {
        secure.edit().clear().apply()
    }

    /** The user's read-only key for the private install files of their own apps. */
    var appsKey: String?
        get() = secure.getString("apps_key", null)
        set(v) = secure.edit().putString("apps_key", v).apply()

    // ---- other services: keys and tokens (encrypted), last figures (plain) ----
    fun serviceSecret(id: String): String? = secure.getString("svc_$id", null)

    fun setServiceSecret(id: String, value: String) =
        secure.edit().putString("svc_$id", value).apply()

    fun serviceSnapshot(id: String): ServiceSnapshot? =
        ServiceSnapshot.fromJson(snapshot.getString("svc_$id", null))

    fun saveServiceSnapshot(id: String, s: ServiceSnapshot) =
        snapshot.edit().putString("svc_$id", s.toJson()).apply()

    fun serviceNeedsAuth(id: String): Boolean = snapshot.getBoolean("svc_${id}_auth", false)

    fun setServiceNeedsAuth(id: String, value: Boolean) =
        snapshot.edit().putBoolean("svc_${id}_auth", value).apply()

    fun clearService(id: String) {
        secure.edit().remove("svc_$id").apply()
        snapshot.edit().remove("svc_$id").remove("svc_${id}_auth").apply()
    }

    /** Channel shortcuts, kept as the pasted lines. Encrypted, since the addresses are private. */
    var channels: List<ChannelLink>
        get() = ChannelLinks.parse(secure.getString("channels", null).orEmpty()).links
        set(v) = secure.edit().putString("channels", ChannelLinks.format(v)).apply()

    /** Channels last read from claude.ai, for the user to pick from. */
    var foundChannels: List<ChannelLink>
        get() = ChannelLinks.parse(secure.getString("channels_found", null).orEmpty(), Int.MAX_VALUE).links
        set(v) = secure.edit().putString("channels_found", ChannelLinks.format(v))
            .putLong("channels_found_at", System.currentTimeMillis()).apply()

    /** Names the user gave channels, kept also for the ones that are switched off. */
    var knownChannels: List<ChannelLink>
        get() = ChannelLinks.parse(secure.getString("channels_known", null).orEmpty(), Int.MAX_VALUE).links
        set(v) = secure.edit().putString("channels_known", ChannelLinks.format(v)).apply()

    /** Addresses of all channels, on the widget or not, in the order the user gave them. */
    var channelOrder: List<String>
        get() = secure.getString("channel_order", null).orEmpty().lines().filter { it.isNotEmpty() }
        set(v) = secure.edit().putString("channel_order", v.joinToString("\n")).apply()

    /** Icon of each channel by its address: an emoji, or a picture kept by [ChannelImages]. */
    var channelIcons: Map<String, String>
        get() = try {
            val o = JSONObject(secure.getString("channel_icons", null) ?: "{}")
            o.keys().asSequence().associateWith { o.getString(it) }
        } catch (_: Exception) {
            emptyMap()
        }
        set(v) = secure.edit().putString("channel_icons", JSONObject(v).toString()).apply()

    val foundChannelsAt: Long get() = secure.getLong("channels_found_at", 0L)

    /** The icon bar at the bottom of the widget. */
    var bottomBar: Boolean
        get() = snapshot.getBoolean("bottom_bar", true)
        set(v) = snapshot.edit().putBoolean("bottom_bar", v).apply()

    /** The phone's battery on the widget, kept live. */
    var batteryBar: Boolean
        get() = snapshot.getBoolean("battery_bar", true)
        set(v) = snapshot.edit().putBoolean("battery_bar", v).apply()

    /** The ring volume on the widget, kept live. */
    var ringLine: Boolean
        get() = snapshot.getBoolean("ring_line", true)
        set(v) = snapshot.edit().putBoolean("ring_line", v).apply()

    /** The battery line turns red below this percent. */
    var batteryLow: Int
        get() = snapshot.getInt("battery_low", Battery.DEFAULT_LOW)
        set(v) = snapshot.edit().putInt("battery_low", v).apply()

    /** The ring volume line turns orange below this percent. */
    var ringLow: Int
        get() = snapshot.getInt("ring_low", RingVolume.DEFAULT_LOW)
        set(v) = snapshot.edit().putInt("ring_low", v).apply()

    /** The time bars turn red, and the alert comes, in this last percent of the period. */
    var timeRed: Int
        get() = snapshot.getInt("time_red", TimeFmt.DEFAULT_RED)
        set(v) = snapshot.edit().putInt("time_red", v).apply()

    /** A pop-up when credit is left and its time is nearly over. */
    var endAlerts: Boolean
        get() = snapshot.getBoolean("end_alerts", true)
        set(v) = snapshot.edit().putBoolean("end_alerts", v).apply()

    /** Wakes the owner's Alert Bars app when the ring volume is low or muted. */
    var startsAlertBars: Boolean
        get() = snapshot.getBoolean("alert_bars", true)
        set(v) = snapshot.edit().putBoolean("alert_bars", v).apply()

    /** This phone's key for pop-ups from Claude, made here; null while it isn't connected. */
    var popupKey: String?
        get() = secure.getString("popup_key", null)
        set(v) = secure.edit().putString("popup_key", v).apply()

    /** The address of the user's own sender of them. */
    var popupSender: String?
        get() = secure.getString("popup_sender", null)
        set(v) = secure.edit().putString("popup_sender", v).apply()

    /** The user's to-do list. Encrypted, as it is theirs alone. */
    var todos: List<Todo>
        get() = TodoList.fromJson(secure.getString("todos", null))
        set(v) = secure.edit().putString("todos", TodoList.toJson(v)).apply()

    /** Changes to it that the user's sender doesn't have yet, in their order. */
    var todoWaiting: List<TodoChange>
        get() = runCatching {
            JSONArray(secure.getString("todo_waiting", null) ?: "[]").let { all -> (0 until all.length()).mapNotNull { TodoChange.fromJson(all.getJSONObject(it)) } }
        }.getOrDefault(emptyList())
        set(v) = secure.edit().putString("todo_waiting", JSONArray(v.map { it.toJson() }).toString()).apply()

    /** The widget's button for that list. */
    var todoButton: Boolean
        get() = snapshot.getBoolean("todo_button", true)
        set(v) = snapshot.edit().putBoolean("todo_button", v).apply()

    /** Pop-ups for the reminders in the phone's calendar and for what is on the list with a time. */
    var reminders: Boolean
        get() = snapshot.getBoolean("reminders", true)
        set(v) = snapshot.edit().putBoolean("reminders", v).apply()

    /** The Google account that holds them, once the user has picked it for this app; empty until then. */
    var calendarAccount: String
        get() = snapshot.getString("calendar_account", null).orEmpty()
        set(v) = snapshot.edit().putString("calendar_account", v).apply()

    /** Whether this app or EddiDo brings up what is on the to-do list. */
    var listDuty: ListDuty
        get() = ListDuty(snapshot.getBoolean("list_rings_in_eddido", false), snapshot.getLong("list_since", 0L))
        set(v) = snapshot.edit().putBoolean("list_rings_in_eddido", v.theirs).putLong("list_since", v.since).apply()

    /** When they were switched on; none from before comes up. */
    var remindersSince: Long
        get() = snapshot.getLong("reminders_since", 0L)
        set(v) = snapshot.edit().putLong("reminders_since", v).apply()

    /** What became of each reminder, by its key; the calendar itself is never changed. */
    var reminderMarks: Map<String, ReminderMark>
        get() = try {
            val o = JSONObject(snapshot.getString("reminder_marks", null) ?: "{}")
            o.keys().asSequence().associateWith { key -> o.getJSONArray(key).let { ReminderMark(it.getLong(0), it.getInt(1)) } }
        } catch (_: Exception) {
            emptyMap()
        }
        set(v) = snapshot.edit().putString(
            "reminder_marks",
            JSONObject().apply { v.forEach { (key, m) -> put(key, JSONArray().put(m.until).put(m.shown)) } }.toString(),
        ).apply()

    /** The end that each service's last alert was about. */
    var alertedEnds: Map<String, Long>
        get() = try {
            val o = JSONObject(snapshot.getString("alerted_ends", null) ?: "{}")
            o.keys().asSequence().associateWith { o.getLong(it) }
        } catch (_: Exception) {
            emptyMap()
        }
        set(v) = snapshot.edit().putString("alerted_ends", JSONObject(v).toString()).apply()

    /** What the search button opens, as the launcher handed it out; null until the user picked it. */
    var searchShortcut: String?
        get() = snapshot.getString("search_shortcut", null)
        set(v) = snapshot.edit().putString("search_shortcut", v).apply()

    /** The pencil on the widget, which opens the chat at [editChat]. */
    var editButton: Boolean
        get() = snapshot.getBoolean("edit_button", true)
        set(v) = snapshot.edit().putBoolean("edit_button", v).apply()

    /** Address of the channel in which the user has the widget changed; null until they picked one. */
    var editChat: String?
        get() = secure.getString("edit_chat", null)
        set(v) = secure.edit().putString("edit_chat", v).apply()

    /** The one service whose details the widget shows, with all others hidden; null shows them all. */
    var opened: String?
        get() = snapshot.getString("opened", null)
        set(v) = snapshot.edit().putString("opened", v).apply()

    /** Whether a credits service shows the number left instead of the percent used. */
    fun showsNumber(id: String): Boolean = snapshot.getBoolean("number_$id", false)

    fun setShowsNumber(id: String, value: Boolean) =
        snapshot.edit().putBoolean("number_$id", value).apply()

    /** The user's choice of what the widget shows; null while there is none. */
    fun shownChoice(id: String): Boolean? =
        if (snapshot.contains("show_$id")) snapshot.getBoolean("show_$id", true) else null

    fun setShown(id: String, value: Boolean) =
        snapshot.edit().putBoolean("show_$id", value).apply()

    /** Name the user gave a service's rows; null while it has its own. */
    fun rowName(id: String): String? = snapshot.getString("name_$id", null)

    fun setRowName(id: String, value: String?) =
        snapshot.edit().putString("name_$id", value).apply()

    var displayMode: DisplayMode
        get() = DisplayMode.entries.getOrElse(snapshot.getInt("mode", 0)) { DisplayMode.USAGE }
        set(v) = snapshot.edit().putInt("mode", v.ordinal).apply()

    /** How the time line shows its days. */
    var dayMarks: DayMarks
        get() = DayMarks.entries.getOrElse(snapshot.getInt("day_marks", 0)) { DayMarks.STROKES }
        set(v) = snapshot.edit().putInt("day_marks", v.ordinal).apply()

    /** The user's own picture for a service's rows, kept by [ChannelImages]; null for its app's icon. */
    fun rowIcon(id: String): String? = snapshot.getString("icon_$id", null)

    fun setRowIcon(id: String, value: String?) =
        snapshot.edit().putString("icon_$id", value).apply()

    /** The user's Claude Code sessions in their groups. Encrypted, since the addresses are private. */
    var sessions: SessionBook
        get() = SessionBook.fromJson(secure.getString("sessions", null))
        set(v) = secure.edit().putString("sessions", v.toJson()).apply()

    var sessionsLookedAt: Long
        get() = snapshot.getLong("sessions_looked", 0L)
        set(v) = snapshot.edit().putLong("sessions_looked", v).apply()

    /** Whether the sessions were looked up since the app can read their groups too. */
    var groupsLookedUp: Boolean
        get() = snapshot.getBoolean("groups_looked", false)
        set(v) = snapshot.edit().putBoolean("groups_looked", v).apply()

    /** Newest version seen on GitHub, as Release writes it. */
    var newestRelease: String?
        get() = snapshot.getString("newest_release", null)
        set(v) = snapshot.edit().putString("newest_release", v).apply()

    /** The newest version of each other app, as AppRelease writes them, one to a line. */
    var appReleases: String?
        get() = snapshot.getString("app_releases", null)
        set(v) = snapshot.edit().putString("app_releases", v).apply()

    /** The version of each app that already came up as a pop-up. */
    var shownUpdates: Map<String, String>
        get() = texts("shown_updates")
        set(v) = snapshot.edit().putString("shown_updates", JSONObject(v).toString()).apply()

    /** What is new in the version that waits, for each app: the version in the first line. */
    var updateNotes: Map<String, String>
        get() = texts("update_notes")
        set(v) = snapshot.edit().putString("update_notes", JSONObject(v).toString()).apply()

    private fun texts(name: String): Map<String, String> = try {
        val o = JSONObject(snapshot.getString(name, null) ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    } catch (_: Exception) {
        emptyMap()
    }

    /** What GitHub said about [appsKey] last time, in words; null when it was fine. */
    var appsKeyProblem: String?
        get() = snapshot.getString("apps_key_problem", null)
        set(v) = snapshot.edit().putString("apps_key_problem", v).apply()

    /** Apps the user took off the list of their own ones. */
    var hiddenApps: Set<String>
        get() = snapshot.getStringSet("hidden_apps", null).orEmpty().toSet()
        set(v) = snapshot.edit().putStringSet("hidden_apps", v).apply()

    var updateCheckedAt: Long
        get() = snapshot.getLong("update_checked", 0L)
        set(v) = snapshot.edit().putLong("update_checked", v).apply()

    /** This phone is signed up to be told when a new version is out. */
    var pushOn: Boolean
        get() = snapshot.getBoolean("update_push", false)
        set(v) = snapshot.edit().putBoolean("update_push", v).apply()

    /** When a service was last asked, whether or not it answered. */
    fun serviceTriedAt(id: String): Long = snapshot.getLong("svc_${id}_tried", 0L)

    fun setServiceTriedAt(id: String, at: Long) =
        snapshot.edit().putLong("svc_${id}_tried", at).apply()

    // ---- usage snapshot (plain, read by the widget) ----
    var fiveHourUtil: Float
        get() = snapshot.getFloat("fh_util", -1f)
        set(v) = snapshot.edit().putFloat("fh_util", v).apply()

    var fiveHourReset: Long
        get() = snapshot.getLong("fh_reset", 0L)
        set(v) = snapshot.edit().putLong("fh_reset", v).apply()

    var sevenDayUtil: Float
        get() = snapshot.getFloat("wk_util", -1f)
        set(v) = snapshot.edit().putFloat("wk_util", v).apply()

    var sevenDayReset: Long
        get() = snapshot.getLong("wk_reset", 0L)
        set(v) = snapshot.edit().putLong("wk_reset", v).apply()

    var fetchedAt: Long
        get() = snapshot.getLong("fetched_at", 0L)
        set(v) = snapshot.edit().putLong("fetched_at", v).apply()

    /** Extra windows (e.g. a model-specific weekly limit), JSON-serialized. */
    val extras: List<LabeledWindow>
        get() = decodeExtras(snapshot.getString("extras", null))

    /** AuthState ordinal; widget shows "Tap to sign in" when NEEDS_LOGIN. */
    var authState: AuthState
        get() = AuthState.entries.getOrElse(snapshot.getInt("auth_state", 0)) { AuthState.OK }
        set(v) = snapshot.edit().putInt("auth_state", v.ordinal).apply()

    val hasSnapshot: Boolean get() = sevenDayUtil >= 0f

    fun saveSnapshot(s: UsageSnapshot) {
        snapshot.edit()
            .putFloat("fh_util", s.fiveHour?.utilization ?: -1f)
            .putLong("fh_reset", s.fiveHour?.resetsAtEpochMs ?: 0L)
            .putFloat("wk_util", s.sevenDay.utilization)
            .putLong("wk_reset", s.sevenDay.resetsAtEpochMs)
            .putLong("fetched_at", s.fetchedAtEpochMs)
            .putString("extras", encodeExtras(s.extras))
            .apply()
    }

    private fun encodeExtras(list: List<LabeledWindow>): String = JSONArray().apply {
        list.forEach {
            put(
                JSONObject()
                    .put("key", it.key)
                    .put("util", it.window.utilization.toDouble())
                    .put("reset", it.window.resetsAtEpochMs)
                    .putOpt("label", it.labelOverride)
            )
        }
    }.toString()

    private fun decodeExtras(raw: String?): List<LabeledWindow> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                LabeledWindow(
                    key = o.getString("key"),
                    window = Window(
                        utilization = o.getDouble("util").toFloat(),
                        resetsAtEpochMs = o.getLong("reset"),
                    ),
                    labelOverride = if (o.isNull("label")) null else o.optString("label"),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        @Volatile private var instance: Storage? = null

        fun get(context: Context): Storage = instance ?: synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }

        private fun build(app: Context): Storage {
            val masterKey = MasterKey.Builder(app)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            val secure = EncryptedSharedPreferences.create(
                app,
                "claude_secure",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
            val snapshot = app.getSharedPreferences("claude_usage", Context.MODE_PRIVATE)
            return Storage(secure, snapshot)
        }
    }
}

enum class AuthState { OK, NEEDS_LOGIN }
