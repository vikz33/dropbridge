package com.dropbridge.app

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * 4.2.12 "Bagikan aplikasi" (papan 53–54): server kecil yang hanya menyerahkan APK yang terpasang di HP ini.
 * Tanpa kode: isinya sama dengan file aplikasi yang memang boleh dibagikan. Hidup selama layar Bagikan terbuka.
 * GET /  = halaman "Pasang DropBridge"; GET /DropBridge-<versi>.apk = file APK (kemajuan dicatat per HP).
 */
class AppShare(private val ctx: Context) {
    class Dl(val name: String, val total: Long) {
        @Volatile var sent = 0L
        @Volatile var done = false
        @Volatile var last = System.currentTimeMillis()
    }

    @Volatile var port = 0
    val downloads = ConcurrentHashMap<String, Dl>()
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private val slots = java.util.concurrent.Semaphore(16)
    private val apk = File(ctx.applicationInfo.sourceDir)
    private val ver = Ui.appVersion(ctx)
    val fileName = "DropBridge-$ver.apk"

    fun start(): Boolean {
        for (p in 8091..8099) {
            try { server = ServerSocket(p); port = p; break } catch (e: IOException) { /* coba port lain */ }
        }
        val s = server ?: return false
        pool.execute {
            while (!s.isClosed) {
                try {
                    val sock = s.accept()
                    if (!slots.tryAcquire()) { try { sock.close() } catch (e: IOException) { }; continue }
                    pool.execute { try { handle(sock) } finally { slots.release() } }
                } catch (e: IOException) { break }
            }
        }
        return true
    }

    fun stop() {
        try { server?.close() } catch (e: IOException) { }
        pool.shutdownNow()
    }

    /** Yang mengunduh, terbaru dulu (yang diam > 10 menit dan belum selesai dilupakan). */
    fun list(): List<Dl> {
        val now = System.currentTimeMillis()
        downloads.entries.removeIf { !it.value.done && now - it.value.last > 600_000 }
        return downloads.values.sortedByDescending { it.last }
    }

    private fun readHead(input: InputStream): String? {
        val sb = StringBuilder()
        var state = 0
        while (sb.length < 8192) {
            val b = input.read()
            if (b < 0) return null
            sb.append(b.toChar())
            state = when {
                b == 13 && (state == 0 || state == 2) -> state + 1
                b == 10 && (state == 1 || state == 3) -> state + 1
                b == 13 -> 1
                else -> 0
            }
            if (state == 4) return sb.toString()
        }
        return null
    }

    private fun head(out: OutputStream, status: String, type: String, len: Long, extra: String = "") {
        out.write(("HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: $len\r\nCache-Control: no-store\r\n" +
            "X-Content-Type-Options: nosniff\r\n${extra}Connection: close\r\n\r\n").toByteArray())
    }

    private fun handle(sock: Socket) {
        try {
            sock.soTimeout = 30000
            val input = sock.getInputStream().buffered(8192)
            val out = sock.getOutputStream().buffered(64 * 1024)
            val h = readHead(input) ?: return
            val lines = h.split("\r\n")
            val first = lines[0].split(" ")
            if (first.size < 2) return
            val method = first[0]
            val path = first[1].substringBefore('?')
            val ua = lines.firstOrNull { it.lowercase().startsWith("user-agent:") }?.substringAfter(':')?.trim() ?: ""
            val ip = sock.inetAddress.hostAddress ?: "?"
            when {
                method == "GET" && path == "/" -> {
                    val body = page().toByteArray()
                    head(out, "200 OK", "text/html; charset=utf-8", body.size.toLong(),
                        "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; img-src data:\r\n")
                    out.write(body)
                }
                (method == "GET" || method == "HEAD") && path.endsWith(".apk") -> {
                    val total = apk.length()
                    head(out, "200 OK", "application/vnd.android.package-archive", total, "Content-Disposition: attachment; filename=$fileName\r\n")
                    if (method == "HEAD") { out.flush(); return }
                    val who = Guest.nameOf(ua) + " · " + ip.substringAfterLast('.')
                    val d = Dl(who, total)
                    downloads[ip] = d
                    apk.inputStream().use { inp ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            d.sent += n
                            d.last = System.currentTimeMillis()
                        }
                    }
                    out.flush()
                    d.done = true
                    d.last = System.currentTimeMillis()
                }
                else -> {
                    val body = "Tidak ada".toByteArray()
                    head(out, "404 Not Found", "text/plain; charset=utf-8", body.size.toLong())
                    out.write(body)
                }
            }
            out.flush()
        } catch (e: Exception) {
            // teman membatalkan / sambungan putus: catatan unduhan tetap, tanpa "selesai"
        } finally {
            try { sock.close() } catch (e: IOException) { }
        }
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun page(): String {
        val mb = String.format(java.util.Locale.US, "%.1f", apk.length() / 1048576.0).removeSuffix(".0")
        val from = esc(Net.deviceName())
        return """<!DOCTYPE html><html lang="id"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Pasang DropBridge</title><style>
body{margin:0;font-family:system-ui,sans-serif;background:#F3F6F5;color:#0E1A18}
main{max-width:420px;margin:0 auto;padding:32px 20px;display:flex;flex-direction:column;align-items:center;gap:14px;text-align:center}
.ic{width:72px;height:72px;border-radius:20px;background:#0F766E;color:#fff;display:flex;align-items:center;justify-content:center;font-size:32px;font-weight:800}
h1{margin:0;font-size:24px}p{margin:0;color:#4D5E5A;font-size:15px;line-height:1.45}
a.btn{display:block;width:100%;box-sizing:border-box;padding:17px;border-radius:16px;background:#0F766E;color:#fff;font-weight:800;font-size:17px;text-decoration:none}
ol{width:100%;box-sizing:border-box;text-align:left;background:#fff;border:1px solid #D6E0DD;border-radius:16px;margin:0;padding:14px 14px 14px 34px;font-size:14px;line-height:1.5}
li+li{margin-top:8px}small{color:#7E918C;font-size:12px}
@media(prefers-color-scheme:dark){body{background:#0A1A18;color:#E6EFED}p{color:#A9BAB6}ol{background:#12241F;border-color:#2A3D39}}
</style></head><body><main>
<div class="ic">⇅</div><h1>Pasang DropBridge</h1>
<p>Dari <b>$from</b>. Kirim foto dan file ke laptop dan HP lain lewat Wi-Fi, tanpa internet.</p>
<a class="btn" href="/$fileName" download="$fileName">⬇ Unduh aplikasi ($mb MB)</a>
<ol><li><b>Buka file yang diunduh</b><br>$fileName</li><li><b>Tekan Pasang</b><br>Bila diminta, izinkan "Instal aplikasi tak dikenal" untuk browser ini, sekali saja.</li></ol>
<small>Android 5 ke atas. iPhone: pakai DropBridge lewat browser saja.</small>
</main></body></html>"""
    }
}
