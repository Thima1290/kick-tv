package app.kicktv.ui

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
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
import androidx.tv.material3.Button
import androidx.tv.material3.Text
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
    // Mostra o texto de cima por alguns segundos depois de cada ação.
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
        flash("Ao vivo")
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
    }

    fun onKey(keyCode: Int, repeat: Int): Boolean {
        val step = if (repeat == 0) JUMP_MS else HOLD_JUMP_MS
        return when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                when {
                    isVideo || rewinding -> jump(-step)
                    repeat == 0 -> startRewind()
                }
                true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                if (isVideo || rewinding) jump(step)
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
        if (error != null) retryFocus.requestFocus()
    }

    DisposableEffect(player) {
        var attempts = 0
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                videoHeight = size.height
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
                val code = e.nativeKeyEvent.keyCode
                if (e.type == KeyEventType.KeyDown) onKey(code, e.nativeKeyEvent.repeatCount)
                else code == KeyEvent.KEYCODE_MEDIA_REWIND || code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
            },
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = true
                    controllerShowTimeoutMs = 3000
                    keepScreenOn = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    isFocusable = true
                    isFocusableInTouchMode = true
                    descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
                    requestFocus()
                }
            },
        )
        // Faixa de cima: o que está tocando.
        val top = when {
            rewinding && showInfo ->
                "⏺ GRAVAÇÃO · ${formatClock(duration - position)} atrás · ⏪ ⏩ pulam 30 s (segure para ir rápido) · Voltar = ao vivo"
            rewinding -> "⏺ GRAVAÇÃO"
            isVideo && duration > 0 && showInfo ->
                "$videoTitle · ${formatClock(position)} / ${formatClock(duration)} · ⏪ ⏩ pulam 30 s (segure para ir rápido)"
            showQuality && !isVideo -> {
                val now = if (videoHeight > 0) " · tocando ${videoHeight}p" else ""
                "$channelName · Qualidade: ${quality.label}$now  (☰ troca · ⏪ volta na live)"
            }
            else -> null
        }
        top?.let { Bubble(it, Modifier.align(Alignment.TopStart).padding(24.dp)) }
        if (showQuality && (rewinding || isVideo)) {
            val now = if (videoHeight > 0) " · tocando ${videoHeight}p" else ""
            Bubble("Qualidade: ${quality.label}$now", Modifier.align(Alignment.TopEnd).padding(24.dp))
        }
        val center = notice ?: if (buffering && error == null) "Carregando…" else null
        if (center != null && error == null) {
            Bubble(center, Modifier.align(Alignment.Center))
        }
        error?.let { message ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0xDD000000), RoundedCornerShape(12.dp))
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(message, color = Color.White, fontSize = 20.sp)
                Row(
                    modifier = Modifier.padding(top = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Button(onClick = { restart() }, modifier = Modifier.focusRequester(retryFocus)) {
                        Text("Tentar de novo")
                    }
                    if (rewinding) Button(onClick = { goLive() }) { Text("Ao vivo") }
                    Button(onClick = onExit) { Text("Sair") }
                }
            }
        }
    }
}

private fun hls(url: String): MediaItem = MediaItem.Builder()
    .setUri(url)
    .setMimeType(MimeTypes.APPLICATION_M3U8)
    .build()

@Composable
private fun Bubble(text: String, modifier: Modifier) {
    Text(
        text,
        color = Color.White,
        fontSize = 18.sp,
        modifier = modifier
            .background(Color(0xAA000000), RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
