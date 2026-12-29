package com.usage.claudewidget.services

import android.content.Context
import com.usage.claudewidget.R
import com.usage.claudewidget.data.Storage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * A usage source shown under Claude's own rows. To add one: implement this, add a parser to
 * [ServiceParsers], and list it in [Services.ALL]. The app screen, the background refresh and
 * the widget all follow that list.
 */
interface UsageService {
    /** Stable key for storage. */
    val id: String
    val title: String
    val barColorRes: Int
    /** Opened when a row of this service is tapped. */
    val usageUrl: String
    val connect: Connect

    fun isConnected(storage: Storage): Boolean
    fun disconnect(context: Context)
    /** Called on a background thread. */
    suspend fun fetch(context: Context, storage: Storage): ServiceResult
}

sealed interface Connect {
    /** The user pastes a key into the app. */
    data class ApiKey(val hint: String, val keyPageUrl: String) : Connect
    /** The user signs in on the service's own page inside the app. */
    data class WebLogin(val hint: String) : Connect
}

object Services {
    val ALL: List<UsageService> = listOf(ChatGptService, ManusService, ElevenLabsService)

    fun byId(id: String): UsageService? = ALL.firstOrNull { it.id == id }

    /** Fetches one service and stores the outcome. */
    suspend fun refresh(context: Context, service: UsageService): ServiceResult {
        val storage = Storage.get(context)
        val result = try {
            service.fetch(context, storage)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Class name only: messages could echo parts of a response.
            ServiceResult.Soft(e.javaClass.simpleName)
        }
        when (result) {
            is ServiceResult.Success -> {
                storage.setServiceNeedsAuth(service.id, false)
                storage.saveServiceSnapshot(service.id, result.snapshot)
            }
            is ServiceResult.NeedsAuth -> storage.setServiceNeedsAuth(service.id, true)
            is ServiceResult.Soft -> Unit
        }
        return result
    }

    /** Fetches every connected service side by side; one failing never holds up another. */
    suspend fun refreshConnected(context: Context): Map<UsageService, ServiceResult> = coroutineScope {
        val storage = Storage.get(context)
        ALL.filter { it.isConnected(storage) }
            .map { s -> async { s to refresh(context, s) } }
            .awaitAll()
            .toMap()
    }
}

internal object Http {
    private val client = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false) // never carry a key to another address
        .build()

    class Reply(val code: Int, val body: String)

    fun get(url: String, headers: Map<String, String>): Reply {
        val req = Request.Builder().url(url).header("Accept", "application/json")
        headers.forEach { (k, v) -> req.header(k, v) }
        return client.newCall(req.build()).execute().use { Reply(it.code, it.body?.string().orEmpty()) }
    }
}

/** Shared behaviour of the services that take a pasted key. */
abstract class ApiKeyService : UsageService {
    override fun isConnected(storage: Storage) = !storage.serviceSecret(id).isNullOrBlank()
    override fun disconnect(context: Context) = Storage.get(context).clearService(id)
}

object ElevenLabsService : ApiKeyService() {
    override val id = "elevenlabs"
    override val title = "ElevenLabs"
    override val barColorRes = R.color.bar_elevenlabs
    override val usageUrl = "https://elevenlabs.io/app/developers/usage"
    override val connect = Connect.ApiKey(
        hint = "Create a key that has only the User: Read permission, then paste it here.",
        keyPageUrl = "https://elevenlabs.io/app/settings/api-keys",
    )

    override suspend fun fetch(context: Context, storage: Storage): ServiceResult {
        val key = storage.serviceSecret(id) ?: return ServiceResult.NeedsAuth("No key saved")
        val r = Http.get("https://api.elevenlabs.io/v1/user/subscription", mapOf("xi-api-key" to key))
        return when {
            r.code == 200 ->
                ServiceResult.Success(ServiceParsers.elevenLabs(r.body, System.currentTimeMillis()))
            r.code == 401 || r.code == 403 -> ServiceResult.NeedsAuth(
                if ("permission" in ServiceParsers.elevenLabsErrorCode(r.body)) {
                    "This key needs the User: Read permission"
                } else "ElevenLabs refused this key"
            )
            else -> ServiceResult.Soft("ElevenLabs error ${r.code}")
        }
    }
}

object ManusService : ApiKeyService() {
    override val id = "manus"
    override val title = "Manus"
    override val barColorRes = R.color.bar_manus
    override val usageUrl = "https://manus.im/app"
    override val connect = Connect.ApiKey(
        hint = "In Manus, open Settings, then Developers, create an API key and paste it here.",
        keyPageUrl = "https://manus.im/app#settings/developers",
    )

    override suspend fun fetch(context: Context, storage: Storage): ServiceResult {
        val key = storage.serviceSecret(id) ?: return ServiceResult.NeedsAuth("No key saved")
        val r = Http.get("https://api.manus.ai/v2/usage.availableCredits", mapOf("x-manus-api-key" to key))
        return when (r.code) {
            200 -> ServiceResult.Success(ServiceParsers.manus(r.body, System.currentTimeMillis()))
            401, 403 -> ServiceResult.NeedsAuth("Manus refused this key")
            else -> ServiceResult.Soft("Manus error ${r.code}")
        }
    }
}
