package com.usage.claudewidget.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.usage.claudewidget.services.ServiceSnapshot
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

    val foundChannelsAt: Long get() = secure.getLong("channels_found_at", 0L)

    /** The icon bar at the bottom of the widget. */
    var bottomBar: Boolean
        get() = snapshot.getBoolean("bottom_bar", true)
        set(v) = snapshot.edit().putBoolean("bottom_bar", v).apply()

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
