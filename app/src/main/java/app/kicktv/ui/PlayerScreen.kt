package app.kicktv.ui

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import kotlinx.coroutines.delay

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
    var error by remember { mutableStateOf<String?>(null) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var showQuality by remember { mutableStateOf(true) }

    val player = remember(url) {
        val http = DefaultHttpDataSource.Factory().setUserAgent(KickApi.USER_AGENT)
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

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                videoHeight = size.height
            }

            override fun onPlayerError(e: PlaybackException) {
                error = when (e.errorCode) {
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "A live de $channelName terminou ou ficou indisponível."
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Sem conexão. Confira a internet."
                    else -> "Erro ao tocar: ${e.errorCodeName}"
                }
            }
        }
        player.addListener(listener)
        onDispose {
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
                    isFocusable = true
                    isFocusableInTouchMode = true
                    descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
                    requestFocus()
                }
            },
        )
        if (showQuality) {
            val now = if (videoHeight > 0) " · tocando ${videoHeight}p" else ""
            Text(
                "$channelName · Qualidade: ${quality.label}$now  (☰ troca)",
                color = Color.White,
                fontSize = 18.sp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(24.dp)
                    .background(Color(0xAA000000))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        error?.let { message ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0xCC000000))
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(message, color = Color.White, fontSize = 20.sp)
                Button(onClick = onExit, modifier = Modifier.padding(top = 16.dp)) {
                    Text("Voltar")
                }
            }
        }
    }
}
