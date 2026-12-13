package app.kicktv.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideosTest {

    private fun fixture(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test
    fun `le a lista de videos e ignora id estranho`() {
        val list = KickApi.parseVideos(fixture("videos.json"))!!
        assertEquals(2, list.size)
        assertTrue(list[0].isLive)
        assertEquals("Live de agora", list[0].title)
        assertEquals("https://web.exemplo.invalid/thumb.jpeg", list[0].thumbnailUrl)
        assertFalse(list[1].isLive)
        assertEquals(27350L, list[1].durationSec)
        assertEquals("Sem título", list[1].title)
        assertNull(list[1].thumbnailUrl)
    }

    @Test
    fun `link da gravacao so aceita https m3u8`() {
        assertTrue(KickApi.parseRecordingUrl(fixture("video_one.json"))!!.endsWith("master.m3u8"))
        assertNull(KickApi.parseRecordingUrl("""{"data":{"recording_url":""}}"""))
        assertNull(KickApi.parseRecordingUrl("""{"data":{"recording_url":"http://x.invalid/a.m3u8"}}"""))
        assertNull(KickApi.parseRecordingUrl("""{"data":{"recording_url":"https://x.invalid/a.mp4"}}"""))
        assertNull(KickApi.parseRecordingUrl("<html>"))
    }

    @Test
    fun `gravacao da live busca a lista e depois o video ao vivo`() = runTest {
        val server = MockWebServer()
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        val api = KickApi(baseUrl = base, quickSearchUrl = base, webUrl = base)
        server.enqueue(MockResponse().setBody(fixture("videos.json")))
        server.enqueue(MockResponse().setBody(fixture("video_one.json")))
        val url = api.liveRecordingUrl(42)
        assertEquals("/api/v1/channels/42/videos", server.takeRequest().path)
        assertEquals("/api/v1/channels/42/videos/01a26e03-0770-7690-9e70-8cdf6055965d", server.takeRequest().path)
        assertTrue(url!!.endsWith("master.m3u8"))

        server.enqueue(MockResponse().setResponseCode(401))
        assertNull(api.videos(42))
        assertNull(api.recordingUrl(42, "../../etc"))
        server.shutdown()
    }

    @Test
    fun `canal traz o numero interno`() {
        val live = KickApi.parseChannel(fixture("channel_live.json")) as ChannelResult.Live
        assertEquals(1L, live.details.channelId)
    }
}
