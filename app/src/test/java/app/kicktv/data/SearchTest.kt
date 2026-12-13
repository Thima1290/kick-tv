package app.kicktv.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {

    private fun fixture(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test
    fun `ordena por comeca-com, depois ao vivo, depois seguidores`() {
        val list = KickApi.parseSearch(fixture("search.json"), "gau")!!
        assertEquals(listOf("gaules", "gauchitoff", "gaulestv", "heymargaux"), list.map { it.slug })
    }

    @Test
    fun `le nome, ao vivo, seguidores, foto e verificado`() {
        val g = KickApi.parseSearch(fixture("search.json"), "gau")!!.first { it.slug == "gaules" }
        assertEquals("Gaules", g.name)
        assertTrue(g.isLive)
        assertEquals(506013, g.followers)
        assertEquals("https://files.exemplo.invalid/g.webp", g.avatarUrl)
        assertTrue(g.verified)
    }

    @Test
    fun `ignora foto sem https e verificado false ou null`() {
        val list = KickApi.parseSearch(fixture("search.json"), "gau")!!
        val gauchito = list.first { it.slug == "gauchitoff" }
        assertNull(gauchito.avatarUrl)
        assertFalse(gauchito.verified)
        assertFalse(list.first { it.slug == "gaulestv" }.verified)
    }

    @Test
    fun `resposta invalida vira null`() {
        assertNull(KickApi.parseSearch("<html>", "gau"))
    }

    @Test
    fun `autocompletar usa o primeiro canal que comeca com o texto`() {
        val list = KickApi.parseSearch(fixture("search.json"), "gau")!!
        assertEquals("gaules", KickApi.completion("Gau", list))
        assertEquals("gaulestv", KickApi.completion("gaulest", list))
        assertNull(KickApi.completion("gaules", list.filter { it.slug == "gaules" }))
        assertNull(KickApi.completion("", list))
        assertNull(KickApi.completion("xyz", list))
    }

    @Test
    fun `com 1 ou 2 letras usa as sugestoes rapidas`() = runTest {
        val server = MockWebServer()
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        val api = KickApi(baseUrl = base, quickSearchUrl = base)
        server.enqueue(MockResponse().setBody(fixture("quick_search.json")))
        val list = api.search("ga")!!
        assertEquals("/api/v1/search?query=ga", server.takeRequest().path)
        // Começa com "ga" primeiro, ao vivo antes; "agua" não começa com "ga".
        assertEquals(listOf("gaules", "gabepeixe", "agua"), list.map { it.slug })
        assertTrue(list.first().verified)
        server.shutdown()
    }

    @Test
    fun `busca chama o endereco certo e erro de rede vira null`() = runTest {
        val server = MockWebServer()
        server.start()
        val api = KickApi(baseUrl = server.url("/").toString().trimEnd('/'))
        server.enqueue(MockResponse().setBody(fixture("search.json")))
        val ok = api.search("ga u")
        val req = server.takeRequest()
        assertEquals("/api/search?searched_word=ga%20u", req.path)
        assertEquals(4, ok!!.size)

        server.enqueue(MockResponse().setResponseCode(403))
        assertNull(api.search("gau"))
        server.shutdown()
        assertEquals(emptyList<ChannelSummary>(), api.search("   "))
    }
}
