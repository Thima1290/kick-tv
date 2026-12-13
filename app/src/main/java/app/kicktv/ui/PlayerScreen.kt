package app.kicktv.ui

import android.view.ViewGroup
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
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

/**
 * Player em tela cheia. [qualityChanges] aumenta toda vez que o usuário aperta o botão de menu,
 * e a qualidade atual vem em [quality].
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    url: String,
    channelName: String,
    quality: Quality,
    qualityChanges: Int,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var buffering by remember { mutableStateOf(true) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var showQuality by remember { mutableStateOf(true) }
    var retryJob by remember { mutableStateOf<Job?>(null) }
    val retryFocus = remember { FocusRequester() }

    val player = remember(url) {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(KickApi.USER_AGENT)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .build()
            .apply {
                setMediaItem(
                    MediaItem.Builder()
                        .setUri(url)
                        .setMimeType(MimeTypes.APPLICATION_M3U8)
                        .build(),
                )
                playWhenReady = true
                prepare()
            }
    }

    /** Volta para o ponto ao vivo e recomeça a tocar. */
    fun restart() {
        error = null
        player.seekToDefaultPosition()
        player.prepare()
        player.play()
    }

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
                    notice = null
                }
                if (state == Player.STATE_ENDED) {
                    error = "A live de $channelName terminou."
                }
            }

            override fun onPlayerError(e: PlaybackException) {
                when (classify(e.errorCode)) {
                    // Ficou para trás do que o Kick ainda guarda: pula para o ao vivo.
                    ErrorKind.BEHIND_LIVE -> restart()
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
                    ErrorKind.ENDED -> error = "A live de $channelName terminou ou ficou indisponível."
                    ErrorKind.OTHER -> error = "Não deu para tocar esta live (${e.errorCodeName})."
                }
            }
        }
        player.addListener(listener)
        onDispose {
            retryJob?.cancel()
            player.removeListener(listener)
            player.release()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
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
        if (showQuality) {
            val now = if (videoHeight > 0) " · tocando ${videoHeight}p" else ""
            Bubble(
                "$channelName · Qualidade: ${quality.label}$now  (☰ troca)",
                Modifier.align(Alignment.TopStart).padding(24.dp),
            )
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
                    Button(onClick = onExit) { Text("Voltar") }
                }
            }
        }
    }
}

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
