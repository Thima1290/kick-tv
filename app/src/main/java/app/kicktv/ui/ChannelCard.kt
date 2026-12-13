package app.kicktv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import app.kicktv.data.ChannelSummary
import coil.compose.AsyncImage

private val CardShape = RoundedCornerShape(10.dp)

/** Moldura de cartão focável no estilo do Kick: fundo some, borda verde e leve zoom no foco. */
@Composable
fun KickCardSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(CardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Kick.Text,
            focusedContainerColor = Kick.Surface,
            focusedContentColor = Kick.Text,
            pressedContainerColor = Kick.SurfaceHigh,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, Kick.Green), shape = CardShape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
    ) { content() }
}

/**
 * Cartão de canal como no site do Kick: miniatura 16:9 (a live, ou a foto do canal),
 * selo de espectadores, foto redonda, nome, título e categoria.
 */
@Composable
fun ChannelCard(
    channel: ChannelSummary,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KickCardSurface(onClick = onClick, onLongClick = onLongClick, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Kick.SurfaceHigh),
                contentAlignment = Alignment.Center,
            ) {
                if (channel.isLive && channel.thumbnailUrl != null) {
                    AsyncImage(
                        model = channel.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    // Sem miniatura: foto do canal no meio, apagada se estiver offline.
                    Box(Modifier.alpha(if (channel.isLive) 1f else 0.55f)) {
                        Avatar(channel.avatarUrl, channel.name, size = 64.dp)
                    }
                }
                if (channel.isLive) {
                    ViewersBadge(channel.viewers, Modifier.align(Alignment.TopStart).padding(7.dp))
                } else {
                    Tag("Offline", Modifier.align(Alignment.TopStart).padding(7.dp))
                }
                if (isFavorite) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp)
                            .background(Kick.ScrimLight, RoundedCornerShape(50))
                            .padding(4.dp),
                    ) { KIcon(KickIcons.HeartFilled, size = 14.dp, tint = Kick.Green) }
                }
            }
            Row(
                modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Avatar(channel.avatarUrl, channel.name, size = 34.dp, live = channel.isLive)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        KText(channel.name, size = 15.sp, weight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                        if (channel.verified) KIcon(KickIcons.Verified, size = 14.dp, tint = Kick.Green)
                    }
                    val line = when {
                        channel.isLive && !channel.title.isNullOrBlank() -> channel.title
                        channel.isLive -> "Ao vivo agora"
                        else -> channel.followers?.let { "${formatCount(it)} seguidores · ver vídeos" } ?: "Ver vídeos anteriores"
                    }
                    KText(line, size = 13.sp, color = Kick.TextSubtle, maxLines = 1)
                    channel.category?.takeIf { channel.isLive }?.let { Tag(it, Modifier.padding(top = 3.dp)) }
                }
            }
        }
    }
}

fun formatCount(n: Int): String = when {
    n >= 1_000_000 -> String.format(java.util.Locale("pt", "BR"), "%.1f mi", n / 1_000_000.0)
    n >= 1_000 -> String.format(java.util.Locale("pt", "BR"), "%.1f mil", n / 1_000.0)
    else -> n.toString()
}
