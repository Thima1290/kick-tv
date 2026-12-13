package app.kicktv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import app.kicktv.data.KickApi
import app.kicktv.ui.HomeScreen
import app.kicktv.ui.PlayerScreen

class MainActivity : ComponentActivity() {

    private val api = KickApi()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = KickColors) {
                var playing by rememberSaveable { mutableStateOf<String?>(null) }
                var playingName by rememberSaveable { mutableStateOf("") }
                val url = playing
                if (url == null) {
                    HomeScreen(api = api, onPlay = { name, playbackUrl ->
                        playingName = name
                        playing = playbackUrl
                    })
                } else {
                    BackHandler { playing = null }
                    PlayerScreen(
                        url = url,
                        channelName = playingName,
                        onExit = { playing = null },
                    )
                }
            }
        }
    }
}

private val KickColors = darkColorScheme(
    primary = Color(0xFF53FC18),
    onPrimary = Color(0xFF0B0E0F),
    background = Color(0xFF0B0E0F),
    surface = Color(0xFF191B1F),
    onSurface = Color(0xFFEFEFF1),
    onBackground = Color(0xFFEFEFF1),
)
