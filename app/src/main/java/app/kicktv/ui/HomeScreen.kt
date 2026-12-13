package app.kicktv.ui

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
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

private enum class Tab { FOLLOWING, SEARCH }

@Composable
fun HomeScreen(
    api: KickApi,
    favorites: FavoritesStore,
    settings: SettingsStore,
    onPlay: (live: ChannelResult.Live) -> Unit,
    onVideos: (name: String, channelId: Long, avatarUrl: String?) -> Unit,
    onImport: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(if (favorites.all().isEmpty()) Tab.SEARCH else Tab.FOLLOWING) }
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ChannelSummary>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchFailed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var favVersion by remember { mutableIntStateOf(0) }
    var favChannels by remember {
        mutableStateOf(favorites.all().map { ChannelSummary(slug = it, name = it, isLive = false) })
    }
    var favLive by remember { mutableStateOf<Map<String, ChannelResult.Live>>(emptyMap()) }
    var favLoaded by remember { mutableStateOf(false) }
    var favoriteSlugs by remember { mutableStateOf(favorites.all().toSet()) }
    var quality by remember { mutableStateOf(settings.quality) }
    val scope = rememberCoroutineScope()
    val firstKey = remember { FocusRequester() }
    val firstCard = remember { FocusRequester() }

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
        val gate = Semaphore(6)
        val checked = coroutineScope {
            slugs.map { slug -> async { gate.withPermit { slug to api.channel(slug) } } }.awaitAll()
        }
        favLive = checked.mapNotNull { (slug, r) -> (r as? ChannelResult.Live)?.let { slug to it } }.toMap()
        favChannels = checked.map { (slug, r) ->
            when (r) {
                is ChannelResult.Live -> r.details.toSummary(slug, r.name, live = r)
                is ChannelResult.Offline -> r.details.toSummary(slug, r.name, live = null)
                else -> ChannelSummary(slug, slug, isLive = false)
            }
        }.sortedByDescending { it.isLive }
        favLoaded = true
    }

    LaunchedEffect(Unit) {
        runCatching { if (tab == Tab.SEARCH) firstKey.requestFocus() else firstCard.requestFocus() }
    }

    // Avisos somem sozinhos depois de alguns segundos.
    LaunchedEffect(status) {
        if (status != null) {
            delay(3_500)
            status = null
        }
    }

    fun open(channel: ChannelSummary) {
        favLive[channel.slug]?.let {
            onPlay(it)
            return
        }
        status = "Abrindo ${channel.name}…"
        scope.launch {
            status = when (val r = api.channel(channel.slug)) {
                is ChannelResult.Live -> {
                    onPlay(r)
                    null
                }
                // Offline: abre os vídeos anteriores do canal.
                is ChannelResult.Offline -> r.details.channelId?.let { id ->
                    onVideos(r.name, id, r.details.avatarUrl)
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
        status = if (nowFavorite) "${channel.name} agora está em Seguindo" else "${channel.name} saiu de Seguindo"
        // Em Seguindo, o canal desfavoritado continua na tela (sem o coração) até a próxima
        // atualização: se ele sumisse, o foco pularia para outro lugar e o OK soltado agiria lá.
        if (tab == Tab.SEARCH || nowFavorite) favVersion++
    }

    val completion = KickApi.completion(query, results)

    // Atalhos do controle: ⏪ apaga, ⏩ completa, ⏯ abre o primeiro da lista.
    fun shortcut(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_REWIND -> if (tab == Tab.SEARCH) query = query.dropLast(1)
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if (tab == Tab.SEARCH) completion?.let { query = it }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY -> {
                val first = if (tab == Tab.SEARCH && query.isNotBlank()) {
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

    Box(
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
            .background(Kick.Bg),
    ) {
        Row(Modifier.fillMaxSize()) {
            // Barra lateral, como nos apps de TV do Kick.
            Column(
                modifier = Modifier.width(SAFE_X + 68.dp).fillMaxHeight().background(Kick.Bg).padding(start = SAFE_X, top = SAFE_Y, bottom = SAFE_Y),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KText("KICK", size = 18.sp, weight = FontWeight.Bold, color = Kick.Green)
                KText("TV", size = 11.sp, weight = FontWeight.Bold, color = Kick.TextSubtle)
                Spacer(Modifier.height(18.dp))
                RailItem(KickIcons.Search, "Buscar", selected = tab == Tab.SEARCH) { tab = Tab.SEARCH }
                RailItem(KickIcons.Heart, "Seguindo", selected = tab == Tab.FOLLOWING) {
                    tab = Tab.FOLLOWING
                }
                RailItem(KickIcons.QrCode, "Importar", selected = false, onClick = onImport)
                Spacer(Modifier.weight(1f))
                RailItem(KickIcons.LiveTv, quality.label, selected = false) {
                    quality = quality.next()
                    settings.quality = quality
                    status = "Qualidade: ${quality.label}"
                }
            }

            when (tab) {
                Tab.FOLLOWING -> FollowingPane(
                    channels = favChannels,
                    loaded = favLoaded,
                    favoriteSlugs = favoriteSlugs,
                    firstCard = firstCard,
                    onOpen = ::open,
                    onToggle = ::toggleFavorite,
                    onSearch = { tab = Tab.SEARCH },
                    onImport = onImport,
                )
                Tab.SEARCH -> Row(
                    modifier = Modifier.fillMaxSize().padding(start = 20.dp, end = SAFE_X - CARD_INSET, top = SAFE_Y),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    Column(Modifier.width(310.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        KText("Buscar", size = 26.sp, weight = FontWeight.Bold)
                        SearchField(query, completion)
                        TvKeyboard(
                            onChar = { if (query.length < 40) query += it },
                            onBackspace = { query = query.dropLast(1) },
                            onClear = { query = "" },
                            onComplete = completion?.let { c -> { query = c } },
                            firstKeyFocus = firstKey,
                        )
                        Hints(listOf("⏪" to "apaga", "⏩" to "completa", "⏯" to "abre o primeiro"))
                    }
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val title = when {
                            query.isBlank() -> "Digite o nome de um canal"
                            searching -> "Buscando…"
                            searchFailed -> "Não consegui buscar agora. Confira a internet."
                            results.isEmpty() -> "Nenhum canal com \"$query\""
                            else -> "Canais"
                        }
                        KText(title, size = 15.sp, color = Kick.TextSubtle, weight = FontWeight.Medium, modifier = Modifier.padding(top = 12.dp))
                        CardGrid(
                            channels = results,
                            columns = 2,
                            favoriteSlugs = favoriteSlugs,
                            firstCard = null,
                            onOpen = ::open,
                            onToggle = ::toggleFavorite,
                        )
                    }
                }
            }
        }

        status?.let { Toast(it, Modifier.align(Alignment.BottomCenter).padding(bottom = SAFE_Y)) }
    }
}

@Composable
private fun FollowingPane(
    channels: List<ChannelSummary>,
    loaded: Boolean,
    favoriteSlugs: Set<String>,
    firstCard: FocusRequester,
    onOpen: (ChannelSummary) -> Unit,
    onToggle: (ChannelSummary) -> Unit,
    onSearch: () -> Unit,
    onImport: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(start = 20.dp, end = SAFE_X - CARD_INSET, top = SAFE_Y),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KText("Seguindo", size = 26.sp, weight = FontWeight.Bold)
            val live = channels.count { it.isLive }
            val sub = when {
                !loaded && channels.isNotEmpty() -> "conferindo quem está ao vivo…"
                live == 1 -> "1 canal ao vivo"
                live > 1 -> "$live canais ao vivo"
                channels.isNotEmpty() -> "ninguém ao vivo agora"
                else -> null
            }
            sub?.let { KText(it, size = 15.sp, color = Kick.TextSubtle, modifier = Modifier.padding(bottom = 4.dp)) }
        }
        if (channels.isEmpty()) {
            Column(
                modifier = Modifier.padding(top = 40.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                KIcon(KickIcons.Heart, size = 48.dp, tint = Kick.TextMuted)
                KText("Você ainda não segue nenhum canal aqui", size = 20.sp, weight = FontWeight.SemiBold)
                KText("Busque um canal e segure OK nele, ou importe a lista pelo celular.", size = 15.sp, color = Kick.TextSubtle)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                    PillButton("Buscar canais", KickIcons.Search, primary = true, modifier = Modifier.focusRequester(firstCard), onClick = onSearch)
                    PillButton("Importar do celular", KickIcons.QrCode, onClick = onImport)
                }
            }
        } else {
            CardGrid(channels, columns = 3, favoriteSlugs = favoriteSlugs, firstCard = firstCard, onOpen = onOpen, onToggle = onToggle)
        }
    }
}

@Composable
private fun CardGrid(
    channels: List<ChannelSummary>,
    columns: Int,
    favoriteSlugs: Set<String>,
    firstCard: FocusRequester?,
    onOpen: (ChannelSummary) -> Unit,
    onToggle: (ChannelSummary) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            // Folga para o cartão focado crescer e mostrar a borda verde sem ser cortado.
            .padding(start = CARD_INSET, end = CARD_INSET, top = CARD_INSET, bottom = 80.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        channels.chunked(columns).forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEachIndexed { i, channel ->
                    key(channel.slug) {
                        val mod = if (firstCard != null && rowIndex == 0 && i == 0) Modifier.focusRequester(firstCard) else Modifier
                        ChannelCard(
                            channel = channel,
                            isFavorite = channel.slug in favoriteSlugs,
                            onClick = { onOpen(channel) },
                            onLongClick = { onToggle(channel) },
                            modifier = mod.weight(1f),
                        )
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (channels.isNotEmpty()) {
            Hints(listOf("OK" to "assistir (offline: vídeos)", "Segurar OK" to "seguir / deixar de seguir"))
        }
    }
}

@Composable
private fun SearchField(query: String, completion: String?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Kick.Surface, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KIcon(KickIcons.Search, size = 22.dp, tint = Kick.TextSubtle)
        Text(
            text = buildAnnotatedString {
                if (query.isEmpty()) {
                    withStyle(SpanStyle(color = Kick.TextMuted)) { append("Buscar canal") }
                } else {
                    append(query)
                    withStyle(SpanStyle(color = Kick.Green)) { append("|") }
                    if (completion != null) {
                        withStyle(SpanStyle(color = Kick.TextMuted)) { append(completion.removePrefix(query.lowercase())) }
                    }
                }
            },
            fontFamily = Inter,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            color = Kick.Text,
            maxLines = 1,
        )
    }
}

@Composable
private fun RailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onFocus: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.width(68.dp).onFocusChanged { if (it.isFocused) onFocus?.invoke() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Kick.Surface else Kick.Bg,
            contentColor = if (selected) Kick.Green else Kick.TextSubtle,
            focusedContainerColor = Kick.SurfaceHigh,
            focusedContentColor = if (selected) Kick.Green else Kick.Text,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            KIcon(icon, size = 24.dp, tint = LocalContentColor.current)
            KText(label, size = 11.sp, weight = FontWeight.Medium, color = LocalContentColor.current, maxLines = 1)
        }
    }
}

@Composable
fun PillButton(
    label: String,
    icon: ImageVector? = null,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) Kick.Green else Kick.SurfaceHigh,
            contentColor = if (primary) Kick.OnGreen else Kick.Text,
            focusedContainerColor = if (primary) Kick.Green else Kick.Text,
            focusedContentColor = Kick.OnGreen,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            icon?.let { KIcon(it, size = 20.dp, tint = LocalContentColor.current) }
            KText(label, size = 15.sp, weight = FontWeight.SemiBold, color = LocalContentColor.current)
        }
    }
}

/** Botões do controle que aparecem como ícone nas dicas. */
private val HINT_ICONS = mapOf(
    "⏪" to KickIcons.Rewind,
    "⏩" to KickIcons.FastForward,
    "⏯" to KickIcons.PlayPause,
    "☰" to KickIcons.Menu,
)

/** Linha de dicas: "[OK] assistir  [Segurar OK] seguir". Os botões ⏪ ⏩ ⏯ ☰ viram ícones. */
@Composable
fun Hints(items: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEach { (keyLabel, text) ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val icon = HINT_ICONS[keyLabel]
                if (icon != null) {
                    Box(Modifier.background(Kick.SurfaceHigh, RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 2.dp)) {
                        KIcon(icon, size = 16.dp)
                    }
                } else {
                    KText(
                        keyLabel,
                        size = 12.sp,
                        weight = FontWeight.SemiBold,
                        color = Kick.Text,
                        modifier = Modifier.background(Kick.SurfaceHigh, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                KText(text, size = 13.sp, color = Kick.TextSubtle)
            }
        }
    }
}

/** Aviso curto que aparece embaixo e some sozinho. */
@Composable
fun Toast(text: String, modifier: Modifier = Modifier) {
    KText(
        text,
        size = 16.sp,
        weight = FontWeight.Medium,
        modifier = modifier
            .background(Kick.SurfaceHigh, RoundedCornerShape(10.dp))
            .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}

private fun ChannelDetails.toSummary(slug: String, name: String, live: ChannelResult.Live?) = ChannelSummary(
    slug = slug,
    name = name,
    isLive = live != null,
    followers = followers,
    avatarUrl = avatarUrl,
    verified = verified,
    title = live?.title,
    viewers = live?.viewers,
    category = category,
    thumbnailUrl = liveThumbnailUrl,
)
