package app.kicktv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.kicktv.data.KickApi
import app.kicktv.data.VideoSummary
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Lista de gravações do canal: a live de agora (do começo) e as que já acabaram. */
@Composable
fun VideosScreen(
    api: KickApi,
    channelName: String,
    channelId: Long,
    onPlay: (title: String, url: String) -> Unit,
) {
    var videos by remember { mutableStateOf<List<VideoSummary>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val firstItem = remember { FocusRequester() }

    LaunchedEffect(channelId) {
        val list = api.videos(channelId)
        failed = list == null
        videos = list.orEmpty()
    }
    LaunchedEffect(videos) {
        if (!videos.isNullOrEmpty()) firstItem.requestFocus()
    }

    fun open(v: VideoSummary) {
        status = "Abrindo…"
        scope.launch {
            val url = api.recordingUrl(channelId, v.id)
            if (url == null) {
                status = "Não deu para abrir este vídeo."
            } else {
                status = null
                onPlay(v.title, url)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Vídeos de $channelName", fontSize = 28.sp, color = MaterialTheme.colorScheme.primary)
        val list = videos
        val title = when {
            list == null -> "Carregando…"
            failed -> "Não consegui buscar os vídeos agora. Confira a internet."
            list.isEmpty() -> "Este canal não tem vídeos salvos."
            else -> "OK: assistir · Voltar: sair"
        }
        Text(title, fontSize = 17.sp, color = Color(0xFFADADB8))
        status?.let { Text(it, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary) }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 6.dp, horizontal = 6.dp),
        ) {
            itemsIndexed(list.orEmpty(), key = { _, v -> v.id }) { i, v ->
                VideoCard(
                    video = v,
                    onClick = { open(v) },
                    modifier = if (i == 0) Modifier.focusRequester(firstItem) else Modifier,
                )
            }
        }
    }
}

@Composable
private fun VideoCard(video: VideoSummary, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            focusedContainerColor = Color(0xFF2A3A24),
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier.size(160.dp, 90.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF2B2E33)),
            ) {
                video.thumbnailUrl?.let {
                    AsyncImage(
                        model = it,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                val badge = if (video.isLive) "AO VIVO" else formatDuration(video.durationSec)
                Text(
                    badge,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .background(if (video.isLive) Color(0xFFE91916) else Color(0xCC000000), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    video.title,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val info = buildList {
                    formatDate(video.startTime)?.let { add(it) }
                    if (video.isLive) add("assistir desde o começo")
                    video.views?.takeIf { it > 0 && !video.isLive }?.let { add("${formatCount(it)} viram") }
                }.joinToString(" · ")
                Text(info, fontSize = 15.sp, color = Color(0xFFADADB8))
            }
        }
    }
}

/** 27350 -> "7h35"; 2700 -> "45 min". */
internal fun formatDuration(sec: Long): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    return if (h > 0) "${h}h%02d".format(m) else "$m min"
}

/** "2026-12-12T22:03:20Z" -> "12/12 19:03" (no fuso do aparelho). */
internal fun formatDate(iso: String?, zone: TimeZone = TimeZone.getDefault()): String? {
    if (iso.isNullOrBlank()) return null
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val out = SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")).apply { timeZone = zone }
        parser.parse(iso)?.let { out.format(it) }
    } catch (e: java.text.ParseException) {
        null
    }
}
