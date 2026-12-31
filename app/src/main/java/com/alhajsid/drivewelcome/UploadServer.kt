package com.alhajsid.drivewelcome

import android.content.Context
import android.net.wifi.WifiManager
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale

/**
 * Tiny local HTTP server for phone -> head-unit photo upload.
 * Runs only while the QR screen is open, on the local Wi-Fi/hotspot.
 * No cloud, no account. One-time token in the URL.
 */
class UploadServer(
    private val token: String,
    private val onPhoto: (ByteArray) -> Boolean,
) {
    @Volatile private var running = false
    private var socket: ServerSocket? = null
    private var thread: Thread? = null
    var port: Int = 0
        private set

    fun start(): Boolean {
        return try {
            val ss = ServerSocket(0)
            socket = ss
            port = ss.localPort
            running = true
            thread = Thread({ loop(ss) }, "dw-upload").apply { isDaemon = true; start() }
            true
        } catch (_: Exception) { false }
    }

    fun stop() {
        running = false
        try { socket?.close() } catch (_: Exception) {}
        socket = null
    }

    private fun loop(ss: ServerSocket) {
        while (running) {
            val client = try { ss.accept() } catch (_: Exception) { break }
            Thread({ handle(client) }, "dw-upload-client").apply { isDaemon = true; start() }
        }
    }

    private fun handle(client: Socket) {
        try {
            client.soTimeout = 30_000
            val input = BufferedInputStream(client.getInputStream())
            val headerBytes = readUntilDoubleCrlf(input) ?: run { client.close(); return }
            val header = String(headerBytes, Charsets.ISO_8859_1)
            val firstLine = header.lineSequence().firstOrNull() ?: ""
            val parts = firstLine.split(" ")
            val method = parts.getOrNull(0) ?: ""
            val path = parts.getOrNull(1) ?: ""
            val out = client.getOutputStream()

            when {
                method == "GET" && path.startsWith("/u/$token") -> {
                    respond(out, 200, "text/html; charset=utf-8", uploadPage().toByteArray())
                }
                method == "POST" && path.startsWith("/u/$token") -> {
                    val length = headerValue(header, "content-length")?.toIntOrNull() ?: 0
                    if (length <= 0 || length > 25 * 1024 * 1024) {
                        respond(out, 413, "text/plain", "File too large".toByteArray()); return
                    }
                    val body = readFully(input, length)
                    val boundary = headerValue(header, "content-type")
                        ?.substringAfter("boundary=", "")?.trim()?.trim('"')
                    val photo = if (!boundary.isNullOrEmpty()) extractMultipartFile(body, boundary) else body
                    val ok = photo != null && photo.isNotEmpty() && onPhoto(photo)
                    if (ok) respond(out, 200, "text/html; charset=utf-8", donePage().toByteArray())
                    else respond(out, 400, "text/html; charset=utf-8", errorPage().toByteArray())
                }
                else -> respond(out, 404, "text/plain", "Not found".toByteArray())
            }
            out.flush()
        } catch (_: Exception) {
        } finally {
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun headerValue(header: String, name: String): String? =
        header.lineSequence().drop(1).firstOrNull {
            it.substringBefore(':').trim().lowercase(Locale.US) == name
        }?.substringAfter(':')?.trim()

    private fun readUntilDoubleCrlf(input: BufferedInputStream): ByteArray? {
        val buf = ByteArrayOutputStream()
        var matched = 0
        val pattern = byteArrayOf(13, 10, 13, 10)
        while (buf.size() < 64 * 1024) {
            val b = input.read()
            if (b < 0) return null
            buf.write(b)
            matched = if (b.toByte() == pattern[matched]) matched + 1 else if (b == 13) 1 else 0
            if (matched == 4) return buf.toByteArray()
        }
        return null
    }

    private fun readFully(input: BufferedInputStream, length: Int): ByteArray {
        val buf = ByteArray(length)
        var off = 0
        while (off < length) {
            val n = input.read(buf, off, length - off)
            if (n < 0) break
            off += n
        }
        return if (off == length) buf else buf.copyOf(off)
    }

    /** Extract the first file part from multipart/form-data. */
    private fun extractMultipartFile(body: ByteArray, boundary: String): ByteArray? {
        val marker = "--$boundary".toByteArray(Charsets.ISO_8859_1)
        val headerEnd = byteArrayOf(13, 10, 13, 10)
        var searchFrom = 0
        while (true) {
            val partStart = indexOf(body, marker, searchFrom)
            if (partStart < 0) return null
            val headersStart = partStart + marker.size
            // End of this part's headers
            val he = indexOf(body, headerEnd, headersStart)
            if (he < 0) return null
            val headers = String(body, headersStart, he - headersStart, Charsets.ISO_8859_1)
            val dataStart = he + 4
            val nextBoundary = indexOf(body, marker, dataStart)
            if (nextBoundary < 0) return null
            // Data ends with CRLF before boundary
            var dataEnd = nextBoundary
            if (dataEnd >= 2 && body[dataEnd - 2] == 13.toByte() && body[dataEnd - 1] == 10.toByte()) dataEnd -= 2
            if (headers.contains("filename=", ignoreCase = true) && dataEnd > dataStart) {
                return body.copyOfRange(dataStart, dataEnd)
            }
            searchFrom = nextBoundary
        }
    }

    private fun indexOf(hay: ByteArray, needle: ByteArray, from: Int): Int {
        if (needle.isEmpty() || from >= hay.size) return -1
        outer@ for (i in from..hay.size - needle.size) {
            for (j in needle.indices) if (hay[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    private fun respond(out: java.io.OutputStream, code: Int, type: String, body: ByteArray) {
        val reason = when (code) { 200 -> "OK"; 400 -> "Bad Request"; 404 -> "Not Found"; 413 -> "Payload Too Large"; else -> "OK" }
        val head = "HTTP/1.1 $code $reason\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(body)
    }

    private fun page(title: String, inner: String): String = """
        <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>$title</title><style>
        body{font-family:system-ui,sans-serif;background:#0a1226;color:#f4f7fb;margin:0;
        display:flex;min-height:100vh;align-items:center;justify-content:center}
        .card{background:#141f3a;border:1px solid #ffffff2a;border-radius:24px;padding:32px;
        max-width:420px;width:88%;text-align:center}
        h1{font-size:24px;margin:0 0 8px}p{color:#9fb0c3;line-height:1.5}
        label{display:block;background:#22d3ee;color:#06121a;font-weight:600;border-radius:999px;
        padding:16px;margin:24px 0 8px;cursor:pointer;font-size:17px}
        input{display:none}.small{font-size:13px}
        </style></head><body><div class="card">$inner</div></body></html>
    """.trimIndent()

    private fun uploadPage(): String = page("DriveWelcome", """
        <h1>Send your car photo</h1>
        <p>Pick a side photo of your car. It goes straight to your car screen over Wi-Fi — nothing is uploaded to the internet.</p>
        <form method="post" enctype="multipart/form-data">
        <label for="f">Choose photo</label>
        <input id="f" type="file" name="photo" accept="image/*" onchange="this.form.submit()">
        </form>
        <p class="small">Tip: a clean side view looks best on the home screen.</p>
    """)

    private fun donePage(): String = page("Done", """
        <h1>Done &#10003;</h1>
        <p>Your car photo is now on your car screen. You can close this page.</p>
    """)

    private fun errorPage(): String = page("Try again", """
        <h1>That did not work</h1>
        <p>Please go back and choose a JPG or PNG photo.</p>
    """)

    companion object {
        /** Best local IPv4 (Wi-Fi / hotspot), or null when offline. */
        fun localIp(ctx: Context): String? {
            try {
                val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val ipInt = wm?.connectionInfo?.ipAddress ?: 0
                if (ipInt != 0) {
                    return String.format(Locale.US, "%d.%d.%d.%d",
                        ipInt and 0xff, ipInt shr 8 and 0xff, ipInt shr 16 and 0xff, ipInt shr 24 and 0xff)
                }
            } catch (_: Exception) {}
            return try {
                NetworkInterface.getNetworkInterfaces().toList()
                    .filter { it.isUp && !it.isLoopback }
                    .flatMap { it.inetAddresses.toList() }
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { it.isSiteLocalAddress }
                    ?.hostAddress
            } catch (_: Exception) { null }
        }
    }
}
