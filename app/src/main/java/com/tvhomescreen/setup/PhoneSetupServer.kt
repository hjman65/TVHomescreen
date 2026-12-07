package com.tvhomescreen.setup

import kotlinx.coroutines.runBlocking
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
 * A tiny LAN-only web form so long values (server URLs, passwords, Home Assistant tokens)
 * can be typed on a phone instead of with a TV remote.
 *
 * It only runs while the "Set up from your phone" page is open, and every request must
 * carry a random key that is shown on the TV (inside the QR code / URL).
 */
class PhoneSetupServer(
    private val prefill: () -> Map<String, String>,
    private val onSubmit: suspend (Map<String, String>) -> List<String>,
) {
    val key: String = buildString {
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        val rnd = SecureRandom()
        repeat(8) { append(chars[rnd.nextInt(chars.length)]) }
    }

    @Volatile private var server: ServerSocket? = null

    /** Starts listening and returns the URL to show, or null if no network address was found. */
    fun start(): String? {
        val ip = localIpv4() ?: return null
        val socket = ServerSocket().apply {
            reuseAddress = true
            runCatching { bind(InetSocketAddress(PREFERRED_PORT)) }.getOrElse { bind(InetSocketAddress(0)) }
        }
        server = socket
        thread(name = "phone-setup", isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { handle(client) }; runCatching { client.close() } }
            }
        }
        return "http://$ip:${socket.localPort}/?k=$key"
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
    }

    private fun handle(client: Socket) {
        client.soTimeout = 15_000
        val input = BufferedInputStream(client.getInputStream())
        val requestLine = readLine(input) ?: return
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
        }
        val parts = requestLine.split(" ")
        val method = parts.getOrNull(0).orEmpty()
        val target = parts.getOrNull(1).orEmpty()
        val path = target.substringBefore('?')
        val query = parseForm(target.substringAfter('?', ""))

        val length = headers["content-length"]?.toIntOrNull()?.coerceAtMost(64 * 1024) ?: 0
        val body = if (length > 0) String(readExactly(input, length), Charsets.UTF_8) else ""
        val form = if (method == "POST") parseForm(body) else emptyMap()

        val providedKey = form["k"] ?: query["k"]
        val html = when {
            providedKey != key -> page("Link expired", "<p>Open the link shown on your TV again.</p>")
            method == "POST" && path == "/save" -> {
                val messages = runBlocking { onSubmit(form) }
                page("Saved", messages.joinToString("") { "<p>${esc(it)}</p>" } +
                    "<p><a href=\"/?k=$key\">Back to the form</a></p>")
            }
            else -> formPage()
        }
        val bytes = html.toByteArray(Charsets.UTF_8)
        val out = client.getOutputStream()
        out.write(
            ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray()
        )
        out.write(bytes)
        out.flush()
    }

    private fun formPage(): String {
        val v = prefill()
        fun field(name: String, label: String, type: String = "text", hint: String = "") =
            """<label>$label<input name="$name" type="$type" value="${esc(v[name].orEmpty())}"
               placeholder="${esc(hint)}" autocomplete="off" autocapitalize="none" spellcheck="false"></label>"""
        return page(
            "TV Homescreen setup",
            """
            <form method="post" action="/save">
              <input type="hidden" name="k" value="$key">
              <h2>Jellyfin</h2>
              ${field("jf_server", "Server address", hint = "http://192.168.1.10:8096")}
              ${field("jf_user", "Username")}
              ${field("jf_pass", "Password", type = "password")}
              <p class="hint">Leave the password empty to keep your current Jellyfin sign-in.</p>
              <h2>Home Assistant</h2>
              ${field("ha_url", "Address", hint = "http://homeassistant.local:8123")}
              ${field("ha_token", "Long-lived access token", type = "password")}
              <p class="hint">Create one in Home Assistant under your Profile → Security → Long-lived access tokens.
              Leave empty to keep the current token.</p>
              <h2>Weather</h2>
              ${field("weather_place", "Town or city", hint = "Portland")}
              <p class="hint">Leave empty to use Home Assistant's weather.</p>
              <button type="submit">Send to TV</button>
            </form>
            """.trimIndent(),
        )
    }

    private fun page(title: String, content: String) = """
        <!doctype html><html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <title>${esc(title)}</title>
        <style>
          body{font-family:-apple-system,system-ui,sans-serif;background:#0b0b0f;color:#f2f2f5;margin:0;padding:24px;max-width:520px;margin:auto}
          h1{font-size:24px} h2{font-size:17px;margin-top:28px;color:#a9a9b8;text-transform:uppercase;letter-spacing:.06em}
          label{display:block;margin:14px 0;font-size:15px}
          input{display:block;width:100%;box-sizing:border-box;margin-top:6px;padding:12px;border-radius:10px;border:1px solid #33333d;background:#17171d;color:#fff;font-size:16px}
          button{margin-top:24px;width:100%;padding:14px;border:0;border-radius:12px;background:#fff;color:#000;font-size:17px;font-weight:600}
          .hint{color:#8a8a99;font-size:13px} a{color:#9cc2ff}
        </style></head>
        <body><h1>${esc(title)}</h1>$content</body></html>
    """.trimIndent()

    companion object {
        private const val PREFERRED_PORT = 8642

        fun localIpv4(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()

        private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
            .replace(">", "&gt;").replace("\"", "&quot;")

        private fun parseForm(s: String): Map<String, String> =
            s.split('&').filter { it.isNotEmpty() }.associate { pair ->
                val k = pair.substringBefore('=')
                val v = pair.substringAfter('=', "")
                URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8")
            }

        private fun readLine(input: InputStream): String? {
            val buf = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b == -1) return if (buf.size() == 0) null else buf.toString("UTF-8")
                if (b == '\n'.code) return buf.toString("UTF-8").trimEnd('\r')
                if (buf.size() > 8192) return null
                buf.write(b)
            }
        }

        private fun readExactly(input: InputStream, n: Int): ByteArray {
            val out = ByteArray(n)
            var read = 0
            while (read < n) {
                val r = input.read(out, read, n - read)
                if (r == -1) break
                read += r
            }
            return out.copyOf(read)
        }
    }
}
