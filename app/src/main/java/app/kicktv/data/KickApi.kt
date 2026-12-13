package app.kicktv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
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
        val details: ChannelDetails = ChannelDetails(),
    ) : ChannelResult

    data class Offline(val name: String, val details: ChannelDetails = ChannelDetails()) : ChannelResult
    data object NotFound : ChannelResult
    data class Failure(val reason: String) : ChannelResult
}

/** Foto, seguidores e verificado de um canal (para mostrar igual na busca e nos favoritos). */
data class ChannelDetails(
    val avatarUrl: String? = null,
    val followers: Int? = null,
    val verified: Boolean = false,
)

@Serializable
internal data class ChannelDto(
    val slug: String = "",
    @SerialName("followers_count") val followersCount: Int? = null,
    val verified: JsonElement? = null,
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
internal data class UserDto(
    val username: String? = null,
    val profilePic: String? = null,
    /** A API de canal usa "profile_pic"; a de busca, "profilePic". */
    @SerialName("profile_pic") val profilePicSnake: String? = null,
)

/** Um canal na lista de resultados da busca (ou nos favoritos). */
data class ChannelSummary(
    val slug: String,
    val name: String,
    val isLive: Boolean,
    val followers: Int? = null,
    val avatarUrl: String? = null,
    val verified: Boolean = false,
)

@Serializable
internal data class SearchDto(val channels: List<SearchChannelDto> = emptyList())

/** Resposta de search.kick.com (sugestões rápidas, aceita 1–2 letras). */
@Serializable
internal data class QuickSearchDto(val data: QuickSearchData = QuickSearchData())

@Serializable
internal data class QuickSearchData(val channels: List<QuickChannelDto> = emptyList())

@Serializable
internal data class QuickChannelDto(
    val slug: String = "",
    val username: String? = null,
    @SerialName("is_live") val isLive: Boolean = false,
    @SerialName("is_verified") val isVerified: Boolean = false,
    @SerialName("profile_picture") val profilePicture: String? = null,
)

@Serializable
internal data class SearchChannelDto(
    val slug: String = "",
    val isLive: Boolean = false,
    @SerialName("followers_count") val followersCount: Int? = null,
    val verified: JsonElement? = null,
    val user: UserDto? = null,
)

/**
 * Fala direto com a API publica (sem login) do Kick.
 * Nada de rastreamento: o unico servidor contatado e o do proprio Kick.
 */
class KickApi(
    private val client: OkHttpClient = defaultClient(),
    private val baseUrl: String = "https://kick.com",
    private val quickSearchUrl: String = "https://search.kick.com",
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
                    !response.isSuccessful -> ChannelResult.Failure("O Kick não respondeu agora (HTTP ${response.code}). Tente de novo em instantes.")
                    else -> parseChannel(response.body?.string().orEmpty())
                }
            }
        } catch (e: IOException) {
            ChannelResult.Failure("Sem conexão com o Kick. Confira a internet.")
        }
    }

    /**
     * Busca canais pelo começo do nome. Retorna null se a busca falhar
     * (para a tela distinguir "nenhum resultado" de "deu erro").
     */
    suspend fun search(query: String): List<ChannelSummary>? = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        // A busca completa do Kick exige 3+ letras; com 1–2 usa as sugestões rápidas.
        val short = q.length < FULL_SEARCH_MIN
        val url = if (short) {
            "$quickSearchUrl/api/v1/search".toHttpUrl().newBuilder().addQueryParameter("query", q).build()
        } else {
            "$baseUrl/api/search".toHttpUrl().newBuilder().addQueryParameter("searched_word", q).build()
        }
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                when {
                    !response.isSuccessful -> null
                    short -> parseQuickSearch(body, q)
                    else -> parseSearch(body, q)
                }
            }
        } catch (e: IOException) {
            null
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

        /**
         * Ordena: quem começa com o texto digitado primeiro, depois ao vivo, depois mais seguidores.
         * Retorna null se a resposta não for o JSON esperado.
         */
        internal fun parseSearch(body: String, query: String): List<ChannelSummary>? = try {
            val q = query.trim().lowercase()
            json.decodeFromString<SearchDto>(body).channels
                .filter { it.slug.isNotBlank() }
                .map {
                    ChannelSummary(
                        slug = it.slug,
                        name = it.user?.username?.takeIf { n -> n.isNotBlank() } ?: it.slug,
                        isLive = it.isLive,
                        followers = it.followersCount,
                        avatarUrl = safeImage(it.user?.profilePic),
                        verified = isVerified(it.verified),
                    )
                }
                .distinctBy { it.slug }
                .sortedWith(
                    compareByDescending<ChannelSummary> { it.slug.startsWith(q) }
                        .thenByDescending { it.isLive }
                        .thenByDescending { it.followers ?: 0 },
                )
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

        const val FULL_SEARCH_MIN = 3

        internal fun parseQuickSearch(body: String, query: String): List<ChannelSummary>? = try {
            val q = query.trim().lowercase()
            json.decodeFromString<QuickSearchDto>(body).data.channels
                .filter { it.slug.isNotBlank() }
                .map {
                    ChannelSummary(
                        slug = it.slug,
                        name = it.username?.takeIf { n -> n.isNotBlank() } ?: it.slug,
                        isLive = it.isLive,
                        avatarUrl = safeImage(it.profilePicture),
                        verified = it.isVerified,
                    )
                }
                .distinctBy { it.slug }
                .sortedWith(compareByDescending<ChannelSummary> { it.slug.startsWith(q) }.thenByDescending { it.isLive })
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

        /** Só aceita imagem por https. */
        private fun safeImage(url: String?): String? = url?.takeIf { it.startsWith("https://") }

        /** "verified" vem como objeto (verificado), true/false ou null. */
        private fun isVerified(v: JsonElement?): Boolean = when (v) {
            null, JsonNull -> false
            is JsonPrimitive -> v.content == "true"
            else -> true
        }

        /** O resto do nome do primeiro canal que começa com o texto digitado (para o autocompletar). */
        fun completion(query: String, results: List<ChannelSummary>): String? {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return null
            return results.firstOrNull { it.slug.startsWith(q) && it.slug.length > q.length }?.slug
        }

        internal fun parseChannel(body: String): ChannelResult = try {
            val dto = json.decodeFromString<ChannelDto>(body)
            val name = dto.user?.username?.takeIf { it.isNotBlank() } ?: dto.slug
            val live = dto.livestream
            val url = dto.playbackUrl
            val details = ChannelDetails(
                avatarUrl = safeImage(dto.user?.profilePicSnake ?: dto.user?.profilePic),
                followers = dto.followersCount,
                verified = isVerified(dto.verified),
            )
            if (live != null && !url.isNullOrBlank()) {
                ChannelResult.Live(name, live.sessionTitle.orEmpty(), live.viewerCount, url, details)
            } else {
                ChannelResult.Offline(name, details)
            }
        } catch (e: SerializationException) {
            ChannelResult.Failure("Resposta inesperada do Kick")
        } catch (e: IllegalArgumentException) {
            ChannelResult.Failure("Resposta inesperada do Kick")
        }
    }
}
