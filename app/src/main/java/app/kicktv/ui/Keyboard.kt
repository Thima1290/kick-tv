package app.kicktv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface

private val ROWS = listOf("abcdefg", "hijklmn", "opqrstu", "vwxyz_-", "1234567", "890")
private val KEY = 38.dp
private val GAP = 6.dp
private val KEY_H = 36.dp

/**
 * Teclado próprio na tela: cada tecla já altera o texto (e a busca roda sozinha),
 * sem abrir o teclado do sistema nem precisar apertar OK.
 */
@Composable
fun TvKeyboard(
    onChar: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onComplete: (() -> Unit)?,
    firstKeyFocus: FocusRequester,
) {
    Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
        ROWS.forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                row.forEachIndexed { i, c ->
                    val mod = if (rowIndex == 0 && i == 0) Modifier.focusRequester(firstKeyFocus) else Modifier
                    Key(width = KEY, modifier = mod, onClick = { onChar(c) }) {
                        KText(c.toString(), size = 17.sp, weight = FontWeight.Medium, color = LocalContentColor.current)
                    }
                }
                if (row.length < 7) {
                    // Última linha: apagar e limpar ocupam o resto.
                    Key(width = KEY * 2 + GAP, onClick = onBackspace) {
                        KIcon(KickIcons.Backspace, size = 20.dp, tint = LocalContentColor.current)
                    }
                    Key(width = KEY * 2 + GAP, onClick = onClear) {
                        KText("Limpar", size = 14.sp, weight = FontWeight.Medium, color = LocalContentColor.current)
                    }
                }
            }
        }
        Key(
            width = KEY * 7 + GAP * 6,
            enabled = onComplete != null,
            highlight = onComplete != null,
            onClick = { onComplete?.invoke() },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                KText("Completar", size = 14.sp, weight = FontWeight.SemiBold, color = LocalContentColor.current)
                KIcon(KickIcons.ArrowForward, size = 18.dp, tint = LocalContentColor.current)
            }
        }
    }
}

@Composable
private fun Key(
    width: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlight: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.width(width).height(KEY_H),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (highlight) Color(0xFF1E3A12) else Kick.Surface,
            contentColor = if (highlight) Kick.Green else Kick.Text,
            focusedContainerColor = Kick.Green,
            focusedContentColor = Kick.OnGreen,
            disabledContainerColor = Kick.Surface.copy(alpha = 0.5f),
            disabledContentColor = Kick.TextMuted,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.width(width).height(KEY_H)) { content() }
    }
}
