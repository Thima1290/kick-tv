package app.kicktv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kicktv.data.KickApi
import app.kicktv.data.VideoSummary
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private const val COLUMNS = 3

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
        if (!videos.isNullOrEmpty()) runCatching { firstItem.requestFocus() }
    }
    LaunchedEffect(status) {
        if (status != null && status != "Abrindo…") {
            delay(3_500)
            status = null
        }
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

    Box(Modifier.fillMaxSize().background(Kick.Bg)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(start = SAFE_X - CARD_INSET, end = SAFE_X - CARD_INSET, top = SAFE_Y),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                KIcon(KickIcons.VideoLibrary, size = 30.dp, tint = Kick.Green)
                Column {
                    KText("Vídeos", size = 26.sp, weight = FontWeight.Bold)
                    KText(channelName, size = 15.sp, color = Kick.TextSubtle)
                }
                Spacer(Modifier.weight(1f))
                Hints(listOf("OK" to "assistir", "Voltar" to "sair"))
            }
            val list = videos
            val message = when {
                list == null -> "Carregando…"
                failed -> "Não consegui buscar os vídeos agora. Confira a internet."
                list.isEmpty() -> "Este canal não tem vídeos salvos."
                else -> null
            }
            message?.let { KText(it, size = 17.sp, color = Kick.TextSubtle) }
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(start = CARD_INSET, end = CARD_INSET, top = CARD_INSET, bottom = 60.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                list.orEmpty().chunked(COLUMNS).forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEachIndexed { i, v ->
                            key(v.id) {
                                val mod = if (r == 0 && i == 0) Modifier.focusRequester(firstItem) else Modifier
                                VideoCard(v, onClick = { open(v) }, modifier = mod.weight(1f))
                            }
                        }
                        repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        status?.let { Toast(it, Modifier.align(Alignment.BottomCenter).padding(bottom = SAFE_Y)) }
    }
}

@Composable
private fun VideoCard(video: VideoSummary, onClick: () -> Unit, modifier: Modifier) {
    KickCardSurface(onClick = onClick, modifier = modifier) {
        Column(Modifier.padding(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Kick.SurfaceHigh),
            ) {
                video.thumbnailUrl?.let {
                    AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                if (video.isLive) {
                    KText(
                        "AO VIVO",
                        size = 12.sp,
                        weight = FontWeight.Bold,
                        color = Kick.OnGreen,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(7.dp)
                            .background(Kick.Green, RoundedCornerShape(4.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                KText(
                    if (video.isLive) "desde o começo" else formatDuration(video.durationSec),
                    size = 12.sp,
                    weight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(7.dp)
                        .background(Color(0xCC090B0F), RoundedCornerShape(4.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
            Column(Modifier.padding(horizontal = 2.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                KText(video.title, size = 14.sp, weight = FontWeight.SemiBold, maxLines = 2, lineHeight = 19.sp)
                val info = buildList {
                    formatDate(video.startTime)?.let { add(it) }
                    video.views?.takeIf { it > 0 && !video.isLive }?.let { add("${formatCount(it)} visualizações") }
                }.joinToString(" · ")
                if (info.isNotEmpty()) KText(info, size = 12.sp, color = Kick.TextSubtle, maxLines = 1)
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
