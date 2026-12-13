package app.kicktv.ui

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerErrorsTest {

    @Test
    fun `classifica os erros do player`() {
        assertEquals(ErrorKind.BEHIND_LIVE, classify(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))
        assertEquals(ErrorKind.NETWORK, classify(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertEquals(ErrorKind.NETWORK, classify(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT))
        assertEquals(ErrorKind.ENDED, classify(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertEquals(ErrorKind.OTHER, classify(PlaybackException.ERROR_CODE_DECODING_FAILED))
    }

    @Test
    fun `espera entre tentativas cresce e para em 8 segundos`() {
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 8_000L), (1..4).map { retryDelayMs(it) })
    }
}
