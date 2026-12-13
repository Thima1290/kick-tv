package app.kicktv.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class KickApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: KickApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = KickApi(baseUrl = server.url("/").toString().trimEnd('/'))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResource(name)!!.readText()

    @Test
    fun `normaliza nome, link curto e link completo`() {
        assertEquals("gaules", KickApi.normalizeSlug("  Gaules "))
        assertEquals("gaules", KickApi.normalizeSlug("kick.com/gaules"))
        assertEquals("gaules", KickApi.normalizeSlug("https://www.kick.com/gaules/?ref=x"))
        assertEquals("canal_teste-1", KickApi.normalizeSlug("canal_teste-1"))
    }

    @Test
    fun `rejeita entradas que nao sao canal`() {
        assertNull(KickApi.normalizeSlug(""))
        assertNull(KickApi.normalizeSlug("dois nomes"))
        assertNull(KickApi.normalizeSlug("../api"))
    }

    @Test
    fun `canal ao vivo traz link da live`() {
        val result = KickApi.parseChannel(fixture("channel_live.json"))
        assertTrue(result is ChannelResult.Live)
        result as ChannelResult.Live
        assertEquals("Canal", result.name)
        assertEquals("Titulo da live", result.title)
        assertEquals(1234, result.viewers)
        assertTrue(result.playbackUrl.endsWith(".m3u8"))
        assertEquals("https://files.exemplo.invalid/c.webp", result.details.avatarUrl)
        assertEquals(5000, result.details.followers)
        assertTrue(result.details.verified)
    }

    @Test
    fun `canal offline nao tem livestream`() {
        val result = KickApi.parseChannel(fixture("channel_offline.json"))
        assertTrue(result is ChannelResult.Offline)
        assertEquals("Canal", (result as ChannelResult.Offline).name)
    }

    @Test
    fun `json quebrado vira falha, nao crash`() {
        assertTrue(KickApi.parseChannel("<html>bloqueado</html>") is ChannelResult.Failure)
    }

    @Test
    fun `pede o endereco certo e le a resposta`() = runTest {
        server.enqueue(MockResponse().setBody(fixture("channel_live.json")))
        val result = api.channel("Canal")
        val request = server.takeRequest()
        assertEquals("/api/v2/channels/canal", request.path)
        assertEquals(KickApi.USER_AGENT, request.getHeader("User-Agent"))
        assertTrue(result is ChannelResult.Live)
    }

    @Test
    fun `404 vira canal nao encontrado`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(ChannelResult.NotFound, api.channel("naoexiste"))
    }

    @Test
    fun `bloqueio da Cloudflare vira falha com o codigo`() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("Just a moment..."))
        val result = api.channel("canal")
        assertTrue(result is ChannelResult.Failure)
        assertTrue((result as ChannelResult.Failure).reason.contains("403"))
    }
}
