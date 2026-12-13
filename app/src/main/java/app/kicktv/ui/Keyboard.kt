package app.kicktv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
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
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.compose.foundation.layout.Box

private val ROWS = listOf("abcdefg", "hijklmn", "opqrstu", "vwxyz_-", "1234567", "890")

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
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        ROWS.forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEachIndexed { i, c ->
                    val mod = if (rowIndex == 0 && i == 0) Modifier.focusRequester(firstKeyFocus) else Modifier
                    Key(label = c.toString(), width = 40.dp, modifier = mod) { onChar(c) }
                }
                if (row.length < 7) {
                    Key(label = "⌫", width = 86.dp, onClick = onBackspace)
                    Key(label = "Limpar", width = 86.dp, onClick = onClear)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Key(
                label = if (onComplete != null) "Completar →" else "Completar",
                width = 178.dp,
                enabled = onComplete != null,
                highlight = onComplete != null,
                onClick = { onComplete?.invoke() },
            )
            Key(label = "⌫ Apagar", width = 140.dp, onClick = onBackspace)
        }
    }
}

@Composable
private fun Key(
    label: String,
    width: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.width(width).height(32.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (highlight) Color(0xFF24401A) else colors.surface,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            disabledContainerColor = colors.surface.copy(alpha = 0.4f),
            disabledContentColor = colors.onSurface.copy(alpha = 0.4f),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(width, 32.dp)) {
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
    }
}
