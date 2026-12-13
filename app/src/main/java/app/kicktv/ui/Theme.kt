package app.kicktv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import app.kicktv.R
import coil.compose.AsyncImage

/** Cores do Kick (tiradas do site kick.com). */
object Kick {
    val Bg = Color(0xFF090B0F)
    val Surface = Color(0xFF181B1F)
    val SurfaceHigh = Color(0xFF23272B)
    val SurfaceFocus = Color(0xFF2E3338)
    val Green = Color(0xFF53FC18)
    val OnGreen = Color(0xFF090B0F)
    val Text = Color(0xFFFFFFFF)
    val TextSubtle = Color(0xFFA9ADB5)
    val TextMuted = Color(0xFF696D74)
    val Danger = Color(0xFFFF596E)
    val Scrim = Color(0xE6090B0F)
    val ScrimLight = Color(0xB3090B0F)
}

/** Margem segura da TV (o Google recomenda ~5%: 48 dp nas laterais, 27 dp em cima e embaixo). */
val SAFE_X = 48.dp
val SAFE_Y = 27.dp

/** Folga em volta das grades de cartões para o foco (zoom + borda verde) não ser cortado. */
val CARD_INSET = 12.dp

val Inter = FontFamily(
    Font(R.font.inter_400, FontWeight.Normal),
    Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold),
    Font(R.font.inter_700, FontWeight.Bold),
)

private val KickColorScheme = darkColorScheme(
    primary = Kick.Green,
    onPrimary = Kick.OnGreen,
    background = Kick.Bg,
    onBackground = Kick.Text,
    surface = Kick.Surface,
    onSurface = Kick.Text,
    surfaceVariant = Kick.SurfaceHigh,
    onSurfaceVariant = Kick.TextSubtle,
    error = Kick.Danger,
)

private fun Typography.withInter(): Typography {
    fun TextStyle.i() = copy(fontFamily = Inter)
    return copy(
        displayLarge = displayLarge.i(), displayMedium = displayMedium.i(), displaySmall = displaySmall.i(),
        headlineLarge = headlineLarge.i(), headlineMedium = headlineMedium.i(), headlineSmall = headlineSmall.i(),
        titleLarge = titleLarge.i(), titleMedium = titleMedium.i(), titleSmall = titleSmall.i(),
        bodyLarge = bodyLarge.i(), bodyMedium = bodyMedium.i(), bodySmall = bodySmall.i(),
        labelLarge = labelLarge.i(), labelMedium = labelMedium.i(), labelSmall = labelSmall.i(),
    )
}

@Composable
fun KickTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = KickColorScheme, typography = Typography().withInter(), content = content)
}

/** Texto com a fonte Inter (atalho para não repetir fontFamily). */
@Composable
fun KText(
    text: String,
    size: TextUnit = 16.sp,
    color: Color = Kick.Text,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    lineHeight: TextUnit = TextUnit.Unspecified,
) {
    Text(
        text,
        modifier = modifier,
        fontSize = size,
        color = color,
        fontWeight = weight,
        fontFamily = Inter,
        maxLines = maxLines,
        lineHeight = lineHeight,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
    )
}

@Composable
fun KIcon(icon: ImageVector, size: Dp = 24.dp, tint: Color = Kick.Text, modifier: Modifier = Modifier) {
    Icon(icon, contentDescription = null, tint = tint, modifier = modifier.size(size))
}

/** Selo "● 225 mil" no canto da miniatura, como no site. */
@Composable
fun ViewersBadge(viewers: Int?, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(Kick.ScrimLight, RoundedCornerShape(4.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(Kick.Green))
        KText(viewers?.let { formatCount(it) } ?: "AO VIVO", size = 12.sp, weight = FontWeight.SemiBold)
    }
}

/** Etiqueta cinza (categoria, idioma...). */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier) {
    KText(
        text,
        size = 12.sp,
        color = Kick.TextSubtle,
        weight = FontWeight.Medium,
        maxLines = 1,
        modifier = modifier
            .background(Kick.SurfaceHigh, RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

/** Foto redonda do canal (ou a inicial, se não tiver foto). */
@Composable
fun Avatar(url: String?, name: String, size: Dp, live: Boolean = false) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (live) Kick.Green else Color.Transparent)
            .padding(if (live) 2.dp else 0.dp)
            .clip(CircleShape)
            .background(Kick.SurfaceHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        } else {
            KText(name.take(1).uppercase(), size = (size.value * 0.42f).sp, color = Kick.Green, weight = FontWeight.Bold)
        }
    }
}
