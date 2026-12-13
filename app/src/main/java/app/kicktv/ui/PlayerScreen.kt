package app.kicktv.ui

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import app.kicktv.data.KickApi
import app.kicktv.data.Quality
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Quantas vezes tenta reconectar sozinho antes de mostrar o erro. */
private const val MAX_RETRIES = 4

/** Quanto ⏪ e ⏩ pulam na gravação (um toque). */
private const val JUMP_MS = 30_000L

/** Segurando ⏪ ou ⏩, cada repetição pula este tanto (segurar 5 s volta mais de 1 hora). */
private const val HOLD_JUMP_MS = 60_000L

/** Quanto ◀ e ▶ do direcional pulam na gravação. */
private const val ARROW_JUMP_MS = 10_000L

/** Ao entrar na gravação, começa este tanto antes do fim dela. */
private const val REWIND_START_MS = 30_000L

/** O que fazer com cada tipo de erro do player. */
internal enum class ErrorKind { BEHIND_LIVE, NETWORK, ENDED, OTHER }

internal fun classify(code: Int): ErrorKind = when (code) {
    PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> ErrorKind.BEHIND_LIVE
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
    PlaybackException.ERROR_CODE_TIMEOUT,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> ErrorKind.NETWORK
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> ErrorKind.ENDED
    else -> ErrorKind.OTHER
}

/** Espera antes de cada nova tentativa: 2 s, 4 s, 8 s, 8 s. */
internal fun retryDelayMs(attempt: Int): Long = 2_000L shl (attempt - 1).coerceIn(0, 2)

/** 3725000 ms -> "1:02:05"; 65000 -> "1:05". */
internal fun formatClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** O que mostrar na barra de baixo do player. */
data class PlayerInfo(
    val avatarUrl: String? = null,
    val title: String = "",
    val viewers: Int? = null,
    val category: String? = null,
    val verified: Boolean = false,
)

/**
 * Player em tela cheia.
 * - [liveUrl] preenchido: começa no ao vivo; ⏪ entra na gravação da live (se [channelId] for conhecido).
 * - [videoUrl] preenchido (e [liveUrl] null): toca um vídeo gravado.
 * [qualityChanges] aumenta toda vez que o usuário aperta o botão de menu.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    api: KickApi,
    channelName: String,
    info: PlayerInfo,
    liveUrl: String?,
    videoUrl: String?,
    videoTitle: String,
    channelId: Long?,
    quality: Quality,
    qualityChanges: Int,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isVideo = liveUrl == null
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var buffering by remember { mutableStateOf(true) }
    var paused by remember { mutableStateOf(false) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var showQuality by remember { mutableStateOf(true) }
    var retryJob by remember { mutableStateOf<Job?>(null) }
    var noticeJob by remember { mutableStateOf<Job?>(null) }
    // Assistindo a gravação de uma live (voltou no tempo).
    var rewinding by remember { mutableStateOf(false) }
    var pendingFromEnd by remember { mutableStateOf<Long?>(null) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    val retryFocus = remember { FocusRequester() }
    val screenFocus = remember { FocusRequester() }
    // Mostra a barra de baixo por alguns segundos depois de cada ação.
    var infoTick by remember { mutableIntStateOf(0) }
    var showInfo by remember { mutableStateOf(true) }

    val player = remember(liveUrl, videoUrl) {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(KickApi.USER_AGENT)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .build()
            .apply {
                setMediaItem(hls(liveUrl ?: videoUrl.orEmpty()))
                playWhenReady = true
                prepare()
            }
    }

    fun flash(text: String) {
        noticeJob?.cancel()
        notice = text
        noticeJob = scope.launch {
            delay(3_000)
            notice = null
        }
    }

    /** Recomeça depois de um erro: no ao vivo volta para o ponto atual; na gravação mantém onde estava. */
    fun restart() {
        error = null
        if (!isVideo && !rewinding) player.seekToDefaultPosition()
        player.prepare()
        player.play()
    }

    fun goLive() {
        if (liveUrl == null) return
        rewinding = false
        pendingFromEnd = null
        error = null
        player.setMediaItem(hls(liveUrl))
        player.prepare()
        player.play()
        infoTick++
        flash("De volta ao ao vivo")
    }

    fun startRewind() {
        val id = channelId
        if (id == null) {
            flash("Não deu para voltar nesta live.")
            return
        }
        notice = "Abrindo a gravação da live…"
        scope.launch {
            val url = api.liveRecordingUrl(id)
            if (url == null) {
                flash("Não achei a gravação desta live.")
                return@launch
            }
            notice = null
            rewinding = true
            infoTick++
            pendingFromEnd = REWIND_START_MS
            player.setMediaItem(hls(url))
            player.prepare()
            player.play()
        }
    }

    fun jump(deltaMs: Long) {
        infoTick++
        val dur = player.duration
        val target = player.currentPosition + deltaMs
        if (rewinding && deltaMs > 0 && dur != C.TIME_UNSET && target >= dur - 5_000) {
            goLive() // passou do fim da gravação: volta ao ao vivo
            return
        }
        val max = if (dur == C.TIME_UNSET) Long.MAX_VALUE else dur
        player.seekTo(target.coerceIn(0, max))
        position = player.currentPosition
    }

    fun togglePause() {
        infoTick++
        if (player.playWhenReady) player.pause() else player.play()
    }

    fun onKey(keyCode: Int, repeat: Int): Boolean {
        val seekable = isVideo || rewinding
        val step = if (repeat == 0) JUMP_MS else HOLD_JUMP_MS
        return when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                when {
                    seekable -> jump(-step)
                    repeat == 0 -> startRewind()
                }
                true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                if (seekable) jump(step)
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (seekable) jump(-ARROW_JUMP_MS * (if (repeat == 0) 1 else 3)) else infoTick++
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (seekable) jump(ARROW_JUMP_MS * (if (repeat == 0) 1 else 3)) else infoTick++
                true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                if (repeat == 0) togglePause()
                true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                infoTick++
                true
            }
            else -> false
        }
    }

    // Na gravação, Voltar leva de volta ao ao vivo (em vez de sair do player).
    BackHandler(enabled = rewinding) { goLive() }

    // Aplica o limite de qualidade (e mostra o aviso por alguns segundos).
    LaunchedEffect(player, quality, qualityChanges) {
        val params = player.trackSelectionParameters.buildUpon()
        val max = quality.maxHeight
        if (max == null) params.clearVideoSizeConstraints() else params.setMaxVideoSize(Int.MAX_VALUE, max)
        player.trackSelectionParameters = params.build()
        showQuality = true
        delay(3_000)
        showQuality = false
    }

    // Relógio da gravação / do vídeo.
    LaunchedEffect(player, rewinding, isVideo) {
        while (rewinding || isVideo) {
            position = player.currentPosition
            duration = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            delay(500)
        }
    }

    LaunchedEffect(infoTick) {
        showInfo = true
        delay(4_000)
        showInfo = false
    }

    LaunchedEffect(error) {
        runCatching { if (error != null) retryFocus.requestFocus() else screenFocus.requestFocus() }
    }

    DisposableEffect(player) {
        var attempts = 0
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                videoHeight = size.height
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                paused = !playWhenReady
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    attempts = 0
                    retryJob?.let { notice = null }
                    retryJob = null
                    pendingFromEnd?.let { back ->
                        pendingFromEnd = null
                        val dur = player.duration
                        if (dur != C.TIME_UNSET) player.seekTo((dur - back).coerceAtLeast(0))
                    }
                }
                if (state == Player.STATE_ENDED) {
                    when {
                        rewinding -> goLive()
                        isVideo -> error = "O vídeo terminou."
                        else -> error = "A live de $channelName terminou."
                    }
                }
            }

            override fun onPlayerError(e: PlaybackException) {
                when (classify(e.errorCode)) {
                    // Ficou para trás do que o Kick ainda guarda: pula para o ao vivo.
                    ErrorKind.BEHIND_LIVE -> if (rewinding || isVideo) restart() else {
                        error = null
                        player.seekToDefaultPosition()
                        player.prepare()
                    }
                    ErrorKind.NETWORK -> {
                        if (attempts < MAX_RETRIES) {
                            attempts++
                            notice = "Conexão instável. Reconectando… ($attempts/$MAX_RETRIES)"
                            retryJob?.cancel()
                            retryJob = scope.launch {
                                delay(retryDelayMs(attempts))
                                restart()
                            }
                        } else {
                            notice = null
                            error = "Sem conexão. Confira a internet e tente de novo."
                        }
                    }
                    ErrorKind.ENDED -> error = if (isVideo || rewinding) {
                        "Não deu para abrir a gravação."
                    } else {
                        "A live de $channelName terminou ou ficou indisponível."
                    }
                    ErrorKind.OTHER -> error = "Não deu para tocar (${e.errorCodeName})."
                }
            }
        }
        player.addListener(listener)
        onDispose {
            retryJob?.cancel()
            noticeJob?.cancel()
            player.removeListener(listener)
            player.release()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { e ->
                if (error != null) return@onPreviewKeyEvent false
                val code = e.nativeKeyEvent.keyCode
                if (e.type == KeyEventType.KeyDown) onKey(code, e.nativeKeyEvent.repeatCount)
                else code in PLAYER_KEYS
            }
            .focusRequester(screenFocus)
            .focusable(),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    keepScreenOn = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    isFocusable = false
                }
            },
        )

        val panelVisible = (showInfo || paused) && error == null

        // Canto de cima: onde você está (ao vivo, gravação ou vídeo).
        if (panelVisible || rewinding) {
            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(horizontal = SAFE_X, vertical = SAFE_Y),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    rewinding -> {
                        StatusPill("GRAVAÇÃO", KickIcons.History, Kick.Text, Kick.Bg)
                        KText(
                            "${formatClock(duration - position)} atrás do ao vivo",
                            size = 14.sp,
                            weight = FontWeight.Medium,
                            modifier = Modifier.background(Kick.ScrimLight, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    isVideo -> StatusPill("VÍDEO", KickIcons.VideoLibrary, Kick.Text, Kick.Bg)
                    else -> StatusPill("AO VIVO", null, Kick.OnGreen, Kick.Green)
                }
            }
        }
        if (showQuality && error == null) {
            KText(
                "Qualidade ${quality.label}" + if (videoHeight > 0) " · ${videoHeight}p" else "",
                size = 14.sp,
                weight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(horizontal = SAFE_X, vertical = SAFE_Y)
                    .background(Kick.ScrimLight, RoundedCornerShape(6.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }

        // Meio: carregando, avisos e pausa.
        val center = notice ?: if (buffering && error == null) "Carregando…" else null
        when {
            error != null -> Unit
            center != null -> Toast(center, Modifier.align(Alignment.Center))
            paused -> Box(
                modifier = Modifier.align(Alignment.Center).size(84.dp).clip(CircleShape).background(Kick.ScrimLight),
                contentAlignment = Alignment.Center,
            ) { KIcon(KickIcons.Play, size = 52.dp) }
        }

        if (panelVisible) {
            BottomPanel(
                channelName = channelName,
                info = info,
                videoTitle = videoTitle,
                isVideo = isVideo,
                rewinding = rewinding,
                paused = paused,
                position = position,
                duration = duration,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        error?.let { message ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 520.dp)
                    .background(Kick.Surface, RoundedCornerShape(14.dp))
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                KIcon(KickIcons.Error, size = 40.dp, tint = Kick.Danger)
                KText(message, size = 19.sp, weight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PillButton("Tentar de novo", KickIcons.Refresh, primary = true, modifier = Modifier.focusRequester(retryFocus)) { restart() }
                    if (rewinding) PillButton("Ao vivo", KickIcons.LiveTv) { goLive() }
                    PillButton("Sair", KickIcons.Close, onClick = onExit)
                }
            }
        }
    }
}

private val PLAYER_KEYS = setOf(
    KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
)

/** Barra de baixo: canal, título, espectadores, progresso (gravação/vídeo) e os botões do controle. */
@Composable
private fun BottomPanel(
    channelName: String,
    info: PlayerInfo,
    videoTitle: String,
    isVideo: Boolean,
    rewinding: Boolean,
    paused: Boolean,
    position: Long,
    duration: Long,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Kick.Scrim)
            .padding(start = SAFE_X, end = SAFE_X, top = 18.dp, bottom = SAFE_Y),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if ((isVideo || rewinding) && duration > 0) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                KText(formatClock(position), size = 13.sp, weight = FontWeight.Medium)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0x33FFFFFF)),
                ) {
                    val fraction = (position.toFloat() / duration).coerceIn(0f, 1f)
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Kick.Green),
                    )
                }
                KText(if (rewinding) "ao vivo" else formatClock(duration), size = 13.sp, weight = FontWeight.Medium, color = Kick.TextSubtle)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(info.avatarUrl, channelName, size = 48.dp, live = !isVideo)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    KText(channelName, size = 17.sp, weight = FontWeight.Bold, maxLines = 1)
                    if (info.verified) KIcon(KickIcons.Verified, size = 16.dp, tint = Kick.Green)
                }
                val title = if (isVideo) videoTitle else info.title
                if (title.isNotBlank()) KText(title, size = 14.sp, color = Kick.TextSubtle, maxLines = 1)
                if (!isVideo) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        info.viewers?.let {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(Kick.Green))
                                KText("${formatCount(it)} assistindo", size = 13.sp, weight = FontWeight.Medium)
                            }
                        }
                        info.category?.let { Tag(it) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val seekable = isVideo || rewinding
                ControlHint(KickIcons.Replay30, if (seekable) null else "voltar")
                ControlHint(if (paused) KickIcons.Play else KickIcons.Pause, null, big = true)
                if (seekable) ControlHint(KickIcons.Forward30, null)
                Spacer(Modifier.width(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    when {
                        rewinding -> Hints(listOf("Voltar" to "ao vivo"))
                        isVideo -> Hints(listOf("Voltar" to "sair"))
                        else -> Hints(listOf("⏪" to "voltar na live"))
                    }
                    Hints(listOf("☰" to "qualidade"))
                }
            }
        }
    }
}

/** Ícone redondo que mostra o que cada botão do controle faz (não é focável). */
@Composable
private fun ControlHint(icon: ImageVector, label: String?, big: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            modifier = Modifier
                .size(if (big) 50.dp else 42.dp)
                .clip(CircleShape)
                .background(if (big) Kick.Text else Kick.SurfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            KIcon(icon, size = if (big) 30.dp else 24.dp, tint = if (big) Kick.Bg else Kick.Text)
        }
        label?.let { KText(it, size = 11.sp, color = Kick.TextSubtle) }
    }
}

@Composable
private fun StatusPill(text: String, icon: ImageVector?, fg: Color, bg: Color) {
    Row(
        modifier = Modifier.background(bg, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        icon?.let { KIcon(it, size = 16.dp, tint = fg) }
        KText(text, size = 13.sp, weight = FontWeight.Bold, color = fg)
    }
}

private fun hls(url: String): MediaItem = MediaItem.Builder()
    .setUri(url)
    .setMimeType(MimeTypes.APPLICATION_M3U8)
    .build()
