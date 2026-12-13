package app.kicktv.importer

import app.kicktv.data.KickApi
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * Servidor web mínimo, só na rede de casa, para colar a lista de canais pelo celular.
 * Fica no ar apenas enquanto a tela de importação está aberta e exige o código mostrado na TV.
 * Depois de [MAX_FAILURES] códigos errados, recusa tudo até a tela ser reaberta.
 */
class ImportServer(
    val code: String = newCode(),
    private val onImport: (List<String>) -> Unit,
) {
    private var server: ServerSocket? = null
    @Volatile private var failures = 0
    @Volatile private var running = false

    val port: Int get() = server?.localPort ?: -1

    /** Abre o servidor na primeira porta livre de [ports] (ou numa porta qualquer). Retorna a porta. */
    fun start(ports: IntRange = 8080..8090): Int {
        val socket = ports.firstNotNullOfOrNull { p ->
            runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(p)) } }.getOrNull()
        } ?: ServerSocket(0)
        server = socket
        running = true
        thread(name = "import-server", isDaemon = true) {
            while (running) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                runCatching { client.use { handle(it) } }
            }
        }
        return socket.localPort
    }

    fun stop() {
        running = false
        runCatching { server?.close() }
        server = null
    }

    private fun handle(socket: Socket) {
        socket.soTimeout = 5_000
        val input = BufferedInputStream(socket.getInputStream())
        val requestLine = readLine(input) ?: return
        var contentLength = 0
        while (true) {
            val header = readLine(input) ?: return
            if (header.isEmpty()) break
            if (header.startsWith("content-length:", ignoreCase = true)) {
                contentLength = header.substringAfter(':').trim().toIntOrNull() ?: 0
            }
        }
        val parts = requestLine.split(' ')
        val method = parts.getOrNull(0).orEmpty()
        val path = parts.getOrNull(1).orEmpty().substringBefore('?')

        val response = when {
            method == "GET" && path == "/" -> Response(200, formPage())
            method == "POST" && path == "/importar" -> {
                if (contentLength !in 0..MAX_BODY) {
                    Response(413, messagePage("Texto grande demais."))
                } else {
                    val body = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(body, read, contentLength - read)
                        if (n < 0) break
                        read += n
                    }
                    handleImport(String(body, 0, read, Charsets.UTF_8))
                }
            }
            else -> Response(404, messagePage("Página não encontrada."))
        }
        val bytes = response.html.toByteArray(Charsets.UTF_8)
        val out = socket.getOutputStream()
        out.write(
            ("HTTP/1.1 ${response.status} ${statusText(response.status)}\r\n" +
                "Content-Type: text/html; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII),
        )
        out.write(bytes)
        out.flush()
    }

    internal fun handleImport(body: String): Response {
        if (failures >= MAX_FAILURES) {
            return Response(429, messagePage("Muitas tentativas erradas. Feche e abra a tela de importação na TV."))
        }
        val form = parseForm(body)
        if (form["codigo"]?.trim() != code) {
            failures++
            return Response(403, messagePage("Código errado. Confira o código que aparece na TV."))
        }
        val channels = parseChannelList(form["canais"].orEmpty())
        if (channels.isEmpty()) {
            return Response(400, messagePage("Nenhum nome de canal válido. Escreva um por linha."))
        }
        onImport(channels)
        return Response(200, messagePage("Recebi ${channels.size} canal(is). Confira na TV quais foram aceitos."))
    }

    internal data class Response(val status: Int, val html: String)

    companion object {
        const val MAX_FAILURES = 5
        const val MAX_BODY = 16 * 1024
        const val MAX_CHANNELS = 100

        fun newCode(): String = (SecureRandom().nextInt(9000) + 1000).toString()

        internal fun parseForm(body: String): Map<String, String> =
            body.split('&').filter { it.contains('=') }.associate {
                val key = URLDecoder.decode(it.substringBefore('='), "UTF-8")
                val value = URLDecoder.decode(it.substringAfter('='), "UTF-8")
                key to value
            }

        /** Aceita um canal por linha, ou separados por vírgula/espaço; aceita links do kick.com. */
        fun parseChannelList(text: String): List<String> =
            text.split('\n', '\r', ',', ';', ' ', '\t')
                .mapNotNull { KickApi.normalizeSlug(it) }
                .distinct()
                .take(MAX_CHANNELS)

        /** IP da TV na rede de casa (ex.: 192.168.0.10), ou null se não estiver conectada. */
        fun localIp(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()

        private fun readLine(input: InputStream): String? {
            val buffer = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b < 0) return if (buffer.size() == 0) null else buffer.toString("UTF-8")
                if (b == '\n'.code) break
                if (b != '\r'.code) buffer.write(b)
                if (buffer.size() > 8 * 1024) return null
            }
            return buffer.toString("UTF-8")
        }

        private fun statusText(status: Int) = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            403 -> "Forbidden"
            404 -> "Not Found"
            413 -> "Payload Too Large"
            429 -> "Too Many Requests"
            else -> "Error"
        }

        private const val STYLE = "body{font-family:sans-serif;background:#0b0e0f;color:#eee;margin:0;padding:20px;max-width:560px}" +
            "h1{color:#53fc18;font-size:22px}label{display:block;margin:14px 0 6px}" +
            "input,textarea{width:100%;box-sizing:border-box;font-size:18px;padding:10px;border-radius:8px;border:1px solid #444;background:#191b1f;color:#fff}" +
            "textarea{height:240px}button{margin-top:16px;width:100%;font-size:20px;padding:14px;border:0;border-radius:8px;background:#53fc18;color:#0b0e0f;font-weight:bold}" +
            "p{line-height:1.4}a{color:#53fc18}"

        internal fun formPage(): String = """
            <!DOCTYPE html><html lang="pt-BR"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1"><title>Kick TV — importar</title>
            <style>$STYLE</style></head><body>
            <h1>Importar favoritos</h1>
            <p>Escreva ou cole os canais que você segue no Kick, <b>um por linha</b> (nome ou link).</p>
            <form method="post" action="/importar">
            <label for="codigo">Código que aparece na TV</label>
            <input id="codigo" name="codigo" inputmode="numeric" maxlength="4" autocomplete="off" required>
            <label for="canais">Canais</label>
            <textarea id="canais" name="canais" placeholder="gaules&#10;casimiro&#10;kick.com/outrocanal" required></textarea>
            <button type="submit">Enviar para a TV</button>
            </form></body></html>
        """.trimIndent()

        internal fun messagePage(message: String): String = """
            <!DOCTYPE html><html lang="pt-BR"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1"><title>Kick TV</title>
            <style>$STYLE</style></head><body>
            <h1>Kick TV</h1><p>$message</p><p><a href="/">Voltar</a></p></body></html>
        """.trimIndent()
    }
}
