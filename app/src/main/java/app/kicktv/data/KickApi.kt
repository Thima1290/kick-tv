package app.kicktv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Resultado de buscar um canal no Kick. */
sealed interface ChannelResult {
    data class Live(
        val name: String,
        val title: String,
        val viewers: Int?,
        val playbackUrl: String,
    ) : ChannelResult

    data class Offline(val name: String) : ChannelResult
    data object NotFound : ChannelResult
    data class Failure(val reason: String) : ChannelResult
}

@Serializable
internal data class ChannelDto(
    val slug: String = "",
    @SerialName("playback_url") val playbackUrl: String? = null,
    val livestream: LivestreamDto? = null,
    val user: UserDto? = null,
)

@Serializable
internal data class LivestreamDto(
    @SerialName("session_title") val sessionTitle: String? = null,
    @SerialName("viewer_count") val viewerCount: Int? = null,
)

@Serializable
internal data class UserDto(val username: String? = null)

/**
 * Fala direto com a API publica (sem login) do Kick.
 * Nada de rastreamento: o unico servidor contatado e o do proprio Kick.
 */
class KickApi(
    private val client: OkHttpClient = defaultClient(),
    private val baseUrl: String = "https://kick.com",
) {
    suspend fun channel(input: String): ChannelResult = withContext(Dispatchers.IO) {
        val slug = normalizeSlug(input) ?: return@withContext ChannelResult.NotFound
        val request = Request.Builder()
            .url("$baseUrl/api/v2/channels/$slug")
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        try {
            client.newCall(request).execute().use { response ->
                when {
                    response.code == 404 -> ChannelResult.NotFound
                    !response.isSuccessful -> ChannelResult.Failure("O Kick respondeu HTTP ${response.code}")
                    else -> parseChannel(response.body?.string().orEmpty())
                }
            }
        } catch (e: IOException) {
            ChannelResult.Failure("Sem conexão com o Kick (${e.message ?: e.javaClass.simpleName})")
        }
    }

    companion object {
        const val USER_AGENT = "KickTV-pessoal/0.1 (Android TV)"

        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
        }

        private val SLUG = Regex("[a-z0-9_-]{1,64}")

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        /** Aceita "Gaules", "kick.com/gaules" ou o link completo. Retorna null se nao parecer um canal. */
        fun normalizeSlug(input: String): String? {
            val slug = input.trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .removePrefix("www.")
                .removePrefix("kick.com/")
                .substringBefore('?')
                .trim('/')
                .lowercase()
            return slug.takeIf { SLUG.matches(it) }
        }

        internal fun parseChannel(body: String): ChannelResult = try {
            val dto = json.decodeFromString<ChannelDto>(body)
            val name = dto.user?.username?.takeIf { it.isNotBlank() } ?: dto.slug
            val live = dto.livestream
            val url = dto.playbackUrl
            if (live != null && !url.isNullOrBlank()) {
                ChannelResult.Live(name, live.sessionTitle.orEmpty(), live.viewerCount, url)
            } else {
                ChannelResult.Offline(name)
            }
        } catch (e: SerializationException) {
            ChannelResult.Failure("Resposta inesperada do Kick")
        } catch (e: IllegalArgumentException) {
            ChannelResult.Failure("Resposta inesperada do Kick")
        }
    }
}
