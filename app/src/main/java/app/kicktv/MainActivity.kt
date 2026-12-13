package app.kicktv

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import app.kicktv.data.FavoritesStore
import app.kicktv.data.KickApi
import app.kicktv.data.PrefsStore
import app.kicktv.data.SettingsStore
import app.kicktv.ui.HomeScreen
import app.kicktv.ui.ImportScreen
import app.kicktv.ui.PlayerScreen

class MainActivity : ComponentActivity() {

    private val api = KickApi()
    private lateinit var favorites: FavoritesStore
    private lateinit var settings: SettingsStore

    /** Chamado quando o botão ☰ (menu) do controle é apertado; null fora do player. */
    private var onMenuKey: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = PrefsStore(this)
        favorites = FavoritesStore(store)
        settings = SettingsStore(store)

        setContent {
            MaterialTheme(colorScheme = KickColors) {
                var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
                var playingUrl by rememberSaveable { mutableStateOf("") }
                var playingName by rememberSaveable { mutableStateOf("") }
                var quality by rememberSaveable { mutableStateOf(settings.quality) }
                var qualityChanges by rememberSaveable { mutableIntStateOf(0) }

                when (screen) {
                    Screen.HOME -> {
                        onMenuKey = null
                        HomeScreen(
                            api = api,
                            favorites = favorites,
                            settings = settings,
                            onPlay = { name, url ->
                                playingName = name
                                playingUrl = url
                                quality = settings.quality
                                screen = Screen.PLAYER
                            },
                            onImport = { screen = Screen.IMPORT },
                        )
                    }
                    Screen.PLAYER -> {
                        BackHandler { screen = Screen.HOME }
                        onMenuKey = {
                            quality = quality.next()
                            settings.quality = quality
                            qualityChanges++
                        }
                        PlayerScreen(
                            url = playingUrl,
                            channelName = playingName,
                            quality = quality,
                            qualityChanges = qualityChanges,
                            onExit = { screen = Screen.HOME },
                        )
                    }
                    Screen.IMPORT -> {
                        onMenuKey = null
                        BackHandler { screen = Screen.HOME }
                        ImportScreen(api = api, favorites = favorites, onDone = { screen = Screen.HOME })
                    }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU && onMenuKey != null) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val handler = onMenuKey
        if (keyCode == KeyEvent.KEYCODE_MENU && handler != null) {
            handler()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private enum class Screen { HOME, PLAYER, IMPORT }
}

private val KickColors = darkColorScheme(
    primary = Color(0xFF53FC18),
    onPrimary = Color(0xFF0B0E0F),
    background = Color(0xFF0B0E0F),
    surface = Color(0xFF191B1F),
    onSurface = Color(0xFFEFEFF1),
    onBackground = Color(0xFFEFEFF1),
)
