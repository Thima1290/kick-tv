package app.kicktv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.kicktv.data.ChannelResult
import app.kicktv.data.KickApi
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(api: KickApi, onPlay: (name: String, playbackUrl: String) -> Unit) {
    var channel by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var fieldFocused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val fieldFocus = remember { FocusRequester() }

    fun watch() {
        if (loading || channel.isBlank()) return
        loading = true
        status = "Procurando \"${channel.trim()}\"…"
        scope.launch {
            val result = api.channel(channel)
            loading = false
            status = when (result) {
                is ChannelResult.Live -> {
                    onPlay(result.name, result.playbackUrl)
                    null
                }
                is ChannelResult.Offline -> "${result.name} está offline agora."
                ChannelResult.NotFound -> "Canal não encontrado. Confira o nome."
                is ChannelResult.Failure -> result.reason
            }
        }
    }

    LaunchedEffect(Unit) { fieldFocus.requestFocus() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = "Kick TV",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Digite o nome do canal e aperte OK",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                BasicTextField(
                    value = channel,
                    onValueChange = { channel = it.take(80) },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 22.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { watch() }),
                    modifier = Modifier
                        .width(420.dp)
                        .focusRequester(fieldFocus)
                        .onFocusChanged { fieldFocused = it.isFocused }
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                        .border(
                            width = 2.dp,
                            color = if (fieldFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    decorationBox = { inner ->
                        if (channel.isEmpty()) {
                            Text("ex.: gaules", color = Color.Gray, fontSize = 22.sp)
                        }
                        inner()
                    },
                )
                Button(onClick = { watch() }, enabled = !loading) {
                    Text(if (loading) "Abrindo…" else "Assistir")
                }
            }
            status?.let {
                Text(text = it, color = MaterialTheme.colorScheme.onBackground, fontSize = 18.sp)
            }
        }
    }
}
