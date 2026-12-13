package app.kicktv.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.kicktv.data.ChannelResult
import app.kicktv.data.FavoritesStore
import app.kicktv.data.KickApi
import app.kicktv.importer.ImportServer
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch

/** Tela que liga o servidor de importação; ao sair dela, o servidor é desligado. */
@Composable
fun ImportScreen(api: KickApi, favorites: FavoritesStore, onDone: () -> Unit) {
    var log by remember { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ip = remember { ImportServer.localIp() }
    val doneFocus = remember { FocusRequester() }

    val server = remember {
        ImportServer { slugs ->
            scope.launch {
                busy = true
                log = listOf("Recebi ${slugs.size} canal(is), conferindo no Kick…")
                val accepted = mutableListOf<String>()
                val lines = mutableListOf<String>()
                for (slug in slugs) {
                    when (val r = api.channel(slug)) {
                        is ChannelResult.Live, is ChannelResult.Offline -> {
                            accepted += slug
                            val name = (r as? ChannelResult.Live)?.name ?: (r as ChannelResult.Offline).name
                            lines += "Adicionado: $name"
                        }
                        ChannelResult.NotFound -> lines += "Não existe: $slug"
                        is ChannelResult.Failure -> lines += "Falhou: $slug (${r.reason})"
                    }
                }
                val added = favorites.addAll(accepted)
                log = listOf("$added novo(s) favorito(s) de ${slugs.size} enviados.") + lines
                busy = false
            }
        }
    }
    var port by remember { mutableIntStateOf(-1) }

    DisposableEffect(server) {
        port = server.start()
        onDispose { server.stop() }
    }
    LaunchedEffect(Unit) { doneFocus.requestFocus() }

    val url = if (ip != null && port > 0) "http://$ip:$port/" else null
    val qr = remember(url) { url?.let { qrBitmap(it, 360) } }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(Kick.Bg)
            .padding(horizontal = SAFE_X, vertical = SAFE_Y + 8.dp),
        horizontalArrangement = Arrangement.spacedBy(48.dp),
    ) {
        Column(
            modifier = Modifier.background(Kick.Surface, RoundedCornerShape(16.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (qr != null) {
                Image(
                    bitmap = qr,
                    contentDescription = "QR code com o endereço de importação",
                    modifier = Modifier.size(240.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).padding(10.dp),
                )
            }
            KText("CÓDIGO", size = 13.sp, weight = FontWeight.SemiBold, color = Kick.TextSubtle)
            KText(server.code, size = 48.sp, weight = FontWeight.Bold, color = Kick.Green)
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KIcon(KickIcons.QrCode, size = 30.dp, tint = Kick.Green)
                KText("Importar pelo celular", size = 26.sp, weight = FontWeight.Bold)
            }
            if (url == null) {
                KText("Não achei o endereço da TV na rede. Confira se o Wi-Fi está conectado.", size = 17.sp, color = Kick.TextSubtle)
            } else {
                Step(1, "Com o celular no mesmo Wi-Fi, aponte a câmera para o QR code ou abra $url")
                Step(2, "Digite o código ${server.code} e cole os canais, um por linha.")
                Step(3, "Toque em \"Enviar para a TV\".")
                KText("A página só funciona enquanto esta tela estiver aberta.", size = 14.sp, color = Kick.TextMuted)
            }
            log.take(10).forEach { KText(it, size = 15.sp, color = Kick.Text) }
            PillButton(
                if (busy) "Conferindo…" else "Concluir",
                primary = true,
                modifier = Modifier.focusRequester(doneFocus),
                onClick = { if (!busy) onDone() },
            )
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(Kick.SurfaceHigh), contentAlignment = Alignment.Center) {
            KText(n.toString(), size = 14.sp, weight = FontWeight.Bold, color = Kick.Green)
        }
        KText(text, size = 16.sp, lineHeight = 22.sp)
    }
}

private fun qrBitmap(text: String, size: Int): ImageBitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size) { i ->
        if (matrix[i % size, i / size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}
