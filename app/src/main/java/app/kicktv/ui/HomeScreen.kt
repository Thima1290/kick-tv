package app.kicktv.ui

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.kicktv.data.ChannelDetails
import app.kicktv.data.ChannelResult
import app.kicktv.data.ChannelSummary
import app.kicktv.data.FavoritesStore
import app.kicktv.data.KickApi
import app.kicktv.data.SettingsStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private const val SEARCH_DELAY_MS = 300L

private val SHORTCUT_KEYS = setOf(
    KeyEvent.KEYCODE_MEDIA_REWIND,
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
    KeyEvent.KEYCODE_MEDIA_PLAY,
)

@Composable
fun HomeScreen(
    api: KickApi,
    favorites: FavoritesStore,
    settings: SettingsStore,
    onPlay: (name: String, playbackUrl: String, channelId: Long?) -> Unit,
    onVideos: (name: String, channelId: Long) -> Unit,
    onImport: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ChannelSummary>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchFailed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var favVersion by remember { mutableIntStateOf(0) }
    var favChannels by remember { mutableStateOf<List<ChannelSummary>>(emptyList()) }
    var favLive by remember { mutableStateOf<Map<String, ChannelResult.Live>>(emptyMap()) }
    var favoriteSlugs by remember { mutableStateOf(favorites.all().toSet()) }
    var quality by remember { mutableStateOf(settings.quality) }
    val scope = rememberCoroutineScope()
    val firstKey = remember { FocusRequester() }

    // Busca enquanto digita: espera uma pausa curta e cancela a busca anterior sozinho.
    LaunchedEffect(query) {
        if (query.isBlank()) {
            results = emptyList()
            searching = false
            searchFailed = false
            return@LaunchedEffect
        }
        searching = true
        delay(SEARCH_DELAY_MS)
        val found = api.search(query)
        searchFailed = found == null
        results = found.orEmpty()
        searching = false
    }

    // Favoritos: confere quem está ao vivo (até 6 consultas ao mesmo tempo).
    LaunchedEffect(favVersion) {
        val slugs = favorites.all()
        favChannels = slugs.map { ChannelSummary(slug = it, name = it, isLive = false) }
        val gate = Semaphore(6)
        val checked = coroutineScope {
            slugs.map { slug -> async { gate.withPermit { slug to api.channel(slug) } } }.awaitAll()
        }
        favLive = checked.mapNotNull { (slug, r) -> (r as? ChannelResult.Live)?.let { slug to it } }.toMap()
        favChannels = checked.map { (slug, r) ->
            when (r) {
                is ChannelResult.Live -> r.details.toSummary(slug, r.name, isLive = true)
                is ChannelResult.Offline -> r.details.toSummary(slug, r.name, isLive = false)
                else -> ChannelSummary(slug, slug, isLive = false)
            }
        }.sortedByDescending { it.isLive }
    }

    LaunchedEffect(Unit) { firstKey.requestFocus() }

    fun open(channel: ChannelSummary) {
        favLive[channel.slug]?.let {
            onPlay(it.name, it.playbackUrl, it.details.channelId)
            return
        }
        status = "Abrindo ${channel.name}…"
        scope.launch {
            status = when (val r = api.channel(channel.slug)) {
                is ChannelResult.Live -> {
                    onPlay(r.name, r.playbackUrl, r.details.channelId)
                    null
                }
                // Offline: abre os vídeos anteriores do canal.
                is ChannelResult.Offline -> r.details.channelId?.let { id ->
                    onVideos(r.name, id)
                    null
                } ?: "${r.name} está offline agora."
                ChannelResult.NotFound -> "Canal não encontrado."
                is ChannelResult.Failure -> r.reason
            }
        }
    }

    fun toggleFavorite(channel: ChannelSummary) {
        val nowFavorite = favorites.toggle(channel.slug)
        favoriteSlugs = favorites.all().toSet()
        status = if (nowFavorite) "★ ${channel.name} adicionado aos favoritos" else "${channel.name} removido dos favoritos"
        // Na lista de favoritos, o canal desfavoritado continua na tela (sem a estrela) até a próxima
        // atualização: se ele sumisse, o foco pularia para o teclado e o OK soltado digitaria "a".
        if (query.isNotBlank() || nowFavorite) favVersion++
    }

    val completion = KickApi.completion(query, results)

    // Atalhos do controle: ⏪ apaga, ⏩ completa, ⏯ abre o primeiro da lista.
    fun shortcut(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_REWIND -> query = query.dropLast(1)
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> completion?.let { query = it }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY -> {
                val first = if (query.isNotBlank()) {
                    // Nome exato primeiro; depois o que o autocompletar sugere; senão o primeiro da lista.
                    results.firstOrNull { it.slug == query.trim().lowercase() }
                        ?: results.firstOrNull { it.slug == completion }
                        ?: results.firstOrNull()
                } else {
                    favChannels.firstOrNull { it.isLive } ?: favChannels.firstOrNull()
                }
                first?.let { open(it) }
            }
            else -> return false
        }
        return true
    }

    Row(
        modifier = Modifier
            .onPreviewKeyEvent { e ->
                val code = e.nativeKeyEvent.keyCode
                when (e.type) {
                    KeyEventType.KeyDown -> shortcut(code)
                    // Também segura o "soltar" desses botões para ninguém mais reagir a ele.
                    else -> code in SHORTCUT_KEYS
                }
            }
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 48.dp, vertical = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp),
    ) {
        // Coluna da esquerda: texto digitado + teclado + ajustes.
        Column(
            modifier = Modifier.width(340.dp).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Kick TV", fontSize = 28.sp, color = MaterialTheme.colorScheme.primary)
            Text(
                text = buildAnnotatedString {
                    if (query.isEmpty()) {
                        withStyle(SpanStyle(color = Color.Gray)) { append("Buscar canal…") }
                    } else {
                        append(query)
                        if (completion != null) {
                            withStyle(SpanStyle(color = Color(0xFF6B7A66))) { append(completion.removePrefix(query.lowercase())) }
                        }
                    }
                },
                fontSize = 24.sp,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
            TvKeyboard(
                onChar = { if (query.length < 40) query += it },
                onBackspace = { query = query.dropLast(1) },
                onClear = { query = "" },
                onComplete = completion?.let { c -> { query = c } },
                firstKeyFocus = firstKey,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = {
                    quality = quality.next()
                    settings.quality = quality
                }) { Text("Qualidade: ${quality.label}", fontSize = 15.sp) }
                Button(onClick = onImport) { Text("Importar", fontSize = 15.sp) }
            }
        }

        // Coluna da direita: resultados enquanto digita, ou favoritos.
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val showingSearch = query.isNotBlank()
            val title = when {
                !showingSearch -> if (favChannels.isEmpty()) "Favoritos" else "Favoritos (${favChannels.size})"
                searching -> "Buscando \"$query\"…"
                searchFailed -> "Não consegui buscar agora. Confira a internet."
                results.isEmpty() -> "Nenhum canal com \"$query\""
                else -> "Resultados para \"$query\""
            }
            Text(title, fontSize = 20.sp, color = MaterialTheme.colorScheme.onBackground)
            status?.let { Text(it, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary) }

            val list = if (showingSearch) results else favChannels
            if (!showingSearch && list.isEmpty()) {
                Text(
                    "Ainda não há favoritos.\nBusque um canal e segure OK nele para favoritar,\nou use \"Importar\" para mandar a lista pelo celular.",
                    fontSize = 17.sp,
                    color = Color(0xFFADADB8),
                    lineHeight = 26.sp,
                )
            }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.dp, horizontal = 6.dp),
            ) {
                items(list, key = { it.slug }) { channel ->
                    ChannelCard(
                        channel = channel,
                        isFavorite = channel.slug in favoriteSlugs,
                        subtitle = favLive[channel.slug]?.title?.takeIf { it.isNotBlank() && !showingSearch },
                        onClick = { open(channel) },
                        onLongClick = { toggleFavorite(channel) },
                    )
                }
            }
            if (list.isNotEmpty()) {
                Text(
                    "OK: assistir (offline: vídeos anteriores) · Segurar OK: favoritar\n⏪ apaga · ⏩ completa · ⏯ abre o primeiro",
                    fontSize = 14.sp,
                    color = Color(0xFF7D7D88),
                    lineHeight = 20.sp,
                )
            }
        }
    }
}

private fun ChannelDetails.toSummary(slug: String, name: String, isLive: Boolean) = ChannelSummary(
    slug = slug,
    name = name,
    isLive = isLive,
    followers = followers,
    avatarUrl = avatarUrl,
    verified = verified,
)
