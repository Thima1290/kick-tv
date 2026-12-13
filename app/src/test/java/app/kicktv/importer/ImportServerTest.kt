package app.kicktv.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class ImportServerTest {

    @Test
    fun `le lista com linhas, virgulas e links`() {
        val text = "Gaules\nkick.com/casimiro, https://kick.com/outro/\n\n nome invalido!  \ngaules"
        assertEquals(listOf("gaules", "casimiro", "outro", "nome"), ImportServer.parseChannelList(text))
    }

    @Test
    fun `codigo errado recusa e bloqueia depois de 5 tentativas`() {
        val received = mutableListOf<List<String>>()
        val server = ImportServer(code = "1234") { received += it }
        repeat(ImportServer.MAX_FAILURES) {
            assertEquals(403, server.handleImport("codigo=0000&canais=gaules").status)
        }
        // Mesmo com o código certo, fica bloqueado.
        assertEquals(429, server.handleImport("codigo=1234&canais=gaules").status)
        assertTrue(received.isEmpty())
    }

    @Test
    fun `codigo certo entrega os canais`() {
        val received = mutableListOf<List<String>>()
        val server = ImportServer(code = "1234") { received += it }
        val body = "codigo=1234&canais=" + URLEncoder.encode("gaules\ncasimiro", "UTF-8")
        assertEquals(200, server.handleImport(body).status)
        assertEquals(listOf(listOf("gaules", "casimiro")), received)
    }

    @Test
    fun `lista vazia nao chama a importacao`() {
        val received = mutableListOf<List<String>>()
        val server = ImportServer(code = "1234") { received += it }
        assertEquals(400, server.handleImport("codigo=1234&canais=%21%21%21").status)
        assertTrue(received.isEmpty())
    }

    @Test
    fun `codigo novo tem 4 digitos`() {
        repeat(50) { assertTrue(ImportServer.newCode().matches(Regex("\\d{4}"))) }
    }

    @Test
    fun `servidor de verdade responde formulario e importacao`() {
        val received = mutableListOf<List<String>>()
        val server = ImportServer(code = "4321") { received += it }
        val port = server.start(20080..20090)
        try {
            val get = URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection
            assertEquals(200, get.responseCode)
            assertTrue(get.inputStream.bufferedReader().readText().contains("Importar favoritos"))

            val post = URL("http://127.0.0.1:$port/importar").openConnection() as HttpURLConnection
            post.requestMethod = "POST"
            post.doOutput = true
            post.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            post.outputStream.use {
                it.write(("codigo=4321&canais=" + URLEncoder.encode("gaules", "UTF-8")).toByteArray())
            }
            assertEquals(200, post.responseCode)
            assertEquals(listOf(listOf("gaules")), received)

            val missing = URL("http://127.0.0.1:$port/outra").openConnection() as HttpURLConnection
            assertEquals(404, missing.responseCode)
        } finally {
            server.stop()
        }
    }
}
