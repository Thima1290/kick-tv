package app.kicktv

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.kicktv.data.FavoritesStore
import app.kicktv.data.KickApi
import app.kicktv.data.PrefsStore
import app.kicktv.data.SettingsStore
import app.kicktv.ui.HomeScreen
import app.kicktv.ui.ImportScreen
import app.kicktv.ui.KickTheme
import app.kicktv.ui.PlayerInfo
import app.kicktv.ui.PlayerScreen
import app.kicktv.ui.VideosScreen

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
            KickTheme {
                var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
                // Para onde o Voltar do player leva (início ou lista de vídeos).
                var playerReturn by rememberSaveable { mutableStateOf(Screen.HOME) }
                var playingName by rememberSaveable { mutableStateOf("") }
                var liveUrl by rememberSaveable { mutableStateOf<String?>(null) }
                var videoUrl by rememberSaveable { mutableStateOf<String?>(null) }
                var videoTitle by rememberSaveable { mutableStateOf("") }
                var channelId by rememberSaveable { mutableLongStateOf(NO_ID) }
                // Dados do canal para a barra do player.
                var playingAvatar by rememberSaveable { mutableStateOf<String?>(null) }
                var playingTitle by rememberSaveable { mutableStateOf("") }
                var playingViewers by rememberSaveable { mutableIntStateOf(-1) }
                var playingCategory by rememberSaveable { mutableStateOf<String?>(null) }
                var playingVerified by rememberSaveable { mutableStateOf(false) }
                var quality by rememberSaveable { mutableStateOf(settings.quality) }
                var qualityChanges by rememberSaveable { mutableIntStateOf(0) }

                when (screen) {
                    Screen.HOME -> {
                        onMenuKey = null
                        HomeScreen(
                            api = api,
                            favorites = favorites,
                            settings = settings,
                            onPlay = { live ->
                                playingName = live.name
                                liveUrl = live.playbackUrl
                                videoUrl = null
                                channelId = live.details.channelId ?: NO_ID
                                playingAvatar = live.details.avatarUrl
                                playingTitle = live.title
                                playingViewers = live.viewers ?: -1
                                playingCategory = live.details.category
                                playingVerified = live.details.verified
                                quality = settings.quality
                                playerReturn = Screen.HOME
                                screen = Screen.PLAYER
                            },
                            onVideos = { name, id, avatar ->
                                playingAvatar = avatar
                                playingVerified = false
                                playingName = name
                                channelId = id
                                screen = Screen.VIDEOS
                            },
                            onImport = { screen = Screen.IMPORT },
                        )
                    }
                    Screen.VIDEOS -> {
                        onMenuKey = null
                        BackHandler { screen = Screen.HOME }
                        VideosScreen(
                            api = api,
                            channelName = playingName,
                            channelId = channelId,
                            onPlay = { title, url ->
                                liveUrl = null
                                videoUrl = url
                                videoTitle = title
                                quality = settings.quality
                                playerReturn = Screen.VIDEOS
                                screen = Screen.PLAYER
                            },
                        )
                    }
                    Screen.PLAYER -> {
                        BackHandler { screen = playerReturn }
                        onMenuKey = {
                            quality = quality.next()
                            settings.quality = quality
                            qualityChanges++
                        }
                        PlayerScreen(
                            api = api,
                            channelName = playingName,
                            info = PlayerInfo(
                                avatarUrl = playingAvatar,
                                title = playingTitle,
                                viewers = playingViewers.takeIf { it >= 0 },
                                category = playingCategory,
                                verified = playingVerified,
                            ),
                            liveUrl = liveUrl,
                            videoUrl = videoUrl,
                            videoTitle = videoTitle,
                            channelId = channelId.takeIf { it != NO_ID },
                            quality = quality,
                            qualityChanges = qualityChanges,
                            onExit = { screen = playerReturn },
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

    private enum class Screen { HOME, PLAYER, IMPORT, VIDEOS }

    private companion object {
        const val NO_ID = -1L
    }
}
