package com.dropbridge.app

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * 4.2: HP ikut MENERIMA lewat dbp/1 (design/protocol.md bagian 5), dari laptop maupun HP lain.
 * Server kecil ini hanya melayani: info, sambung, tawaran, kirim. Menjelajah isi HP tidak bisa (403).
 * File tersimpan lewat FileSaver: foto ke Pictures/DropBridge (Galeri), lainnya ke Download/DropBridge.
 */
object Recv {
    const val UNKNOWN_MAX = 2L * 1024 * 1024 * 1024 // tawaran dari yang belum dikenal maksimal 2 GB (sama dengan laptop)
    private const val ASK_SECONDS = 120

    /** Menerima juga saat aplikasi ditutup (notifikasi tetap). Bawaan nyala. */
    var on: Boolean
        get() = Prefs.get("recvOn") != "0"
        set(v) = Prefs.put("recvOn", if (v) "1" else "0")

    /** 4.3.2 "Terima 10 menit": sampai kapan HP menerima walau aplikasi ditutup (ms, 0 = tidak). */
    var until: Long
        get() = Prefs.get("recvUntil").toLongOrNull() ?: 0L
        set(v) = Prefs.put("recvUntil", v.toString())
    /** Sedang dalam waktu "10 menit" (hanya berarti bila "Selalu" mati). */
    val timed: Boolean get() = !on && until > System.currentTimeMillis()
    /** Waktu "10 menit" baru saja habis (perlu dimatikan). */
    fun timedOver(): Boolean = !on && until in 1..System.currentTimeMillis()

    /** Pilihan "Terima walau aplikasi ditutup": open = saat dibuka, timed = N menit, always = selalu. */
    fun setMode(c: Context, mode: String, minutes: Int = 10) {
        when (mode) {
            "always" -> { on = true; until = 0 }
            "timed" -> { on = false; until = System.currentTimeMillis() + minutes * 60_000L }
            else -> { on = false; until = 0 }
        }
        RecvService.ensure(c)
        RecvNote.idle(c)
        Recv.announce(c)
    }

    fun extend(c: Context, minutes: Int) {
        if (!timed) return
        until = minOf(System.currentTimeMillis() + 24 * 3_600_000L, until + minutes * 60_000L)
        RecvNote.idle(c)
        announce(c)
    }

    val mode: String get() = if (on) "always" else if (timed) "timed" else "open"

    /** Umumkan diri segera (perangkat lain langsung tahu perubahan). */
    fun announce(c: Context) {
        val app = c.applicationContext
        Thread {
            try {
                java.net.DatagramSocket().use { s ->
                    s.broadcast = true
                    val out = hello(app).toString().toByteArray()
                    for (t in Net.broadcastTargets()) try { s.send(java.net.DatagramPacket(out, out.size, t, Net.UDP_PORT)) } catch (e: Exception) { }
                }
            } catch (e: Exception) { /* siaran berikutnya */ }
        }.start()
    }

    /** Kiriman dari yang belum dikenal: true = Tanya dulu (bawaan), false = Tolak. */
    var askUnknown: Boolean
        get() = Prefs.get("recvUnknown") != "0"
        set(v) = Prefs.put("recvUnknown", if (v) "1" else "0")

    @Volatile var server: PeerServer? = null
    val port: Int get() = server?.port ?: 0

    // ---------- Perangkat lain yang tersambung dengan HP ini (HP lain, atau laptop yang menyambung ke sini) ----------
    class Mate(val id: String, val name: String, val kind: String, val os: String, val addr: String, val ts: String = "")

    private fun matesJson(): JSONObject = try { JSONObject(Prefs.get("mates").ifEmpty { "{}" }) } catch (e: Exception) { JSONObject() }

    fun mates(): List<Mate> {
        val j = matesJson()
        return j.keys().asSequence().mapNotNull { k ->
            val o = j.optJSONObject(k) ?: return@mapNotNull null
            if (Peer.link(k) == null) return@mapNotNull null
            Mate(k, o.optString("name"), o.optString("kind", "phone"), o.optString("os"), o.optString("addr"), o.optString("ts"))
        }.toList()
    }

    @Synchronized
    fun putMate(id: String, name: String, kind: String, os: String, addr: String, ts: String = "") {
        val j = matesJson()
        val old = j.optJSONObject(id)
        // ts = alamat Tailscale pasangan (4.2.1): dipakai saat beda tempat, diingat sejak bertemu di Wi-Fi
        j.put(id, JSONObject().put("name", name.ifEmpty { old?.optString("name") ?: L.t("Perangkat") }).put("kind", kind)
            .put("os", os).put("addr", addr.ifEmpty { old?.optString("addr") ?: "" }).put("ts", ts.ifEmpty { old?.optString("ts") ?: "" }))
        Prefs.put("mates", j.toString())
    }

    @Synchronized
    fun forgetMate(id: String) {
        val j = matesJson(); j.remove(id); Prefs.put("mates", j.toString())
        Fav.drop(id)
        Peer.forget(id)
    }

    // ---------- Perangkat yang terdengar menyiarkan "hello" (dipakai daftar Sekitar) ----------
    class Near(val id: String, val name: String, val kind: String, val os: String, val app: String, val addr: String, val ts: Long,
               val share: JSONObject? = null) {
        /** 4.3: detik sisa pembagian sejak siaran ini (null = sampai dihentikan). */
        val shareLeft: Long? get() = share?.let { if (it.isNull("left")) null else maxOf(0L, it.optLong("left") - (System.currentTimeMillis() - ts) / 1000) }
        val trusted: Boolean get() = Peer.linkById(id) != null
        /** Pembagian yang boleh dilihat HP ini (mode "trusted" hanya untuk yang tersambung). */
        val visibleShare: Boolean get() = share != null && (shareLeft ?: 1L) > 0 && (share.optString("mode") != "trusted" || trusted)
        val needCode: Boolean get() = share?.optString("mode") == "code" && !trusted
        /** 4.3.2: penerima "10 menit" menerima sampai (jam HP ini, ms), 0 = tidak dibatasi. */
        var recvUntil = 0L
    }
    val near = ConcurrentHashMap<String, Near>()

    fun noteHello(j: JSONObject, ip: String) {
        val id = j.optString("id")
        if (id.isEmpty() || id == Peer.myId || j.optInt("dbp") != 1) return
        val addr = "$ip:${j.optInt("port", 8000)}"
        near[id] = Near(id, j.optString("name").take(60).ifEmpty { ip }, j.optString("kind", "laptop"), j.optString("os"), j.optString("app"), addr,
            System.currentTimeMillis(), cleanShare(j.optJSONObject("share"))).apply {
            val l = j.optLong("recv_left", 0); if (l in 1..86400) recvUntil = System.currentTimeMillis() + l * 1000
        }
        val ts = j.optString("ts").takeIf { Net.isTailscale(it) }?.let { "$it:${j.optInt("port", 8000)}" } ?: ""
        if (Peer.linkById(id) != null) {
            // 4.2.10: siaran bisa dipalsukan; alamat/nama baru perangkat Tepercaya dicatat setelah ia membuktikan diri
            val m = mates().firstOrNull { it.id == id }
            val name = j.optString("name").take(60)
            if (m == null || m.addr != addr || m.name != name || (ts.isNotEmpty() && m.ts != ts))
                Peer.confirmLater(id, "http://$addr") { putMate(id, name, j.optString("kind", "phone"), j.optString("os"), addr, ts) }
            if (Titip.count(id) > 0) Titip.wake() // 4.2.8: titipan untuk perangkat ini
        }
    }

    /** 4.3: ringkasan pembagian dari siaran (hanya angka dan pilihan yang dikenal). */
    private fun cleanShare(o: JSONObject?): JSONObject? {
        if (o == null) return null
        val m = o.optString("mode").takeIf { it in listOf("trusted", "all", "code") } ?: "trusted"
        return JSONObject().put("sid", o.optString("sid").take(24)).put("n", maxOf(0, o.optInt("n"))).put("tx", maxOf(0, o.optInt("tx")))
            .put("total", maxOf(0L, o.optLong("total"))).put("mode", m).put("left", if (o.isNull("left")) JSONObject.NULL else maxOf(0L, o.optLong("left")))
    }

    /** Yang sedang membagikan di sekitar dan boleh dilihat HP ini. */
    /** "Wi-Fi ini · menerima sampai 10.45" bila perangkat itu memilih Terima 10 menit, null bila tidak. */
    fun untilText(id: String): String? {
        val u = near[id]?.recvUntil ?: 0L
        if (u <= System.currentTimeMillis()) return null
        return L.f("menerima sampai {}", java.text.SimpleDateFormat("HH.mm", L.locale()).format(java.util.Date(u)))
    }

    fun shares(): List<Near> = nearby().filter { it.visibleShare }.sortedBy { it.name.lowercase() }

    fun nearby(): List<Near> {
        val now = System.currentTimeMillis()
        near.entries.removeIf { now - it.value.ts > 90_000 }
        return near.values.toList()
    }

    fun hello(c: Context): JSONObject = JSONObject().put("dbp", 1).put("t", "hello").put("id", Peer.myId).put("name", Net.deviceName())
        .put("kind", "phone").put("os", "android").put("app", Ui.appVersion(c)).put("port", port).put("tls", false)
        .apply {
            Net.tailscaleIp()?.let { put("ts", it) }; Share.summary()?.let { put("share", it) }
            if (timed) put("recv_left", (until - System.currentTimeMillis()) / 1000) // 4.3.2: "menerima sampai …" di pengirim
        }

    // ---------- Catatan yang masuk (layar "File yang masuk") ----------
    class Got(val name: String, val from: String, val uri: String, val size: Long, val ts: Long, val text: String, val batch: String)

    fun log(): List<Got> {
        val a = try { JSONArray(Prefs.get("recvLog").ifEmpty { "[]" }) } catch (e: Exception) { JSONArray() }
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            Got(o.optString("name"), o.optString("from"), o.optString("uri"), o.optLong("size"), o.optLong("ts"), o.optString("text"), o.optString("batch"))
        }.sortedByDescending { it.ts }
    }

    @Synchronized
    fun add(g: Got) {
        val a = try { JSONArray(Prefs.get("recvLog").ifEmpty { "[]" }) } catch (e: Exception) { JSONArray() }
        a.put(JSONObject().put("name", g.name).put("from", g.from).put("uri", g.uri).put("size", g.size).put("ts", g.ts).put("text", g.text).put("batch", g.batch))
        val keep = JSONArray()
        for (i in maxOf(0, a.length() - 300) until a.length()) keep.put(a.get(i))
        Prefs.put("recvLog", keep.toString())
    }

    fun clearLog() = Prefs.put("recvLog", "[]")

    /** 4.2.3: ada yang belum dilihat di tab Terima (permintaan menunggu, atau file baru sejak terakhir dibuka). */
    fun unseen(): Boolean {
        if (asks().isNotEmpty()) return true
        val seen = Prefs.get("recvSeen").toLongOrNull() ?: 0L
        val newest = log().firstOrNull()?.ts ?: 0L
        return newest > seen
    }

    fun markSeen() { Prefs.put("recvSeen", System.currentTimeMillis().toString()); Ui.syncDots() }

    /** Kiriman yang sedang masuk (untuk tab Terima): dari siapa, file ke berapa dari berapa. */
    class Live(val from: String, val i: Int, val n: Int, val at: Long)
    @Volatile var live: Live? = null

    // ---------- Yang menunggu jawaban pengguna HP ini ----------
    class Ask(val id: String, val pair: Boolean, val from: JSONObject, val code: String, val count: Int, val total: Long,
              val names: List<Pair<String, Long>>, val text: String, val created: Long) {
        val left: Int get() = (ASK_SECONDS - (System.currentTimeMillis() - created) / 1000).toInt()
        val fromName: String get() = from.optString("name").ifEmpty { L.t("Perangkat") }
    }

    fun asks(): List<Ask> = server?.asks() ?: emptyList()
    fun answer(id: String, accept: Boolean) { server?.answer(id, accept) }
}

class PeerServer(private val ctx: Context) {
    @Volatile var port = 0
    private var ss: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private val slots = java.util.concurrent.Semaphore(32)
    private val lock = Object()
    private val rnd = SecureRandom()

    private class Pairing(val id: String, val from: JSONObject, val code: String, val created: Long, val addr: String) {
        var state = "asking"; var secret = ""
    }

    private class F(val fid: String, val name: String, val size: Long) { var done = false; var saved = "" }

    private class Offer(val id: String, val from: JSONObject, val trusted: Boolean, val files: LinkedHashMap<String, F>,
                        val text: String, val total: Long, val created: Long) {
        var status = "pending"
    }

    private val pairs = HashMap<String, Pairing>()
    private val offers = HashMap<String, Offer>()
    private val tmpDir: File = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "terima").apply { mkdirs() }

    fun start(): Boolean {
        for (p in 8100..8110) {
            try { ss = ServerSocket(p); port = p; break } catch (e: IOException) { /* coba port lain */ }
        }
        val s = ss ?: return false
        // file setengah jadi yang terlalu lama: buang
        tmpDir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 2 * 86_400_000L) it.delete() }
        pool.execute {
            while (!s.isClosed) {
                try {
                    val sock = s.accept()
                    // 4.2.10: paling banyak 32 sambungan sekaligus, supaya HP tidak kewalahan dibanjiri
                    if (!slots.tryAcquire()) { try { sock.close() } catch (e: IOException) { }; continue }
                    pool.execute { try { handle(sock) } finally { slots.release() } }
                } catch (e: IOException) { break }
            }
        }
        return true
    }

    fun stop() {
        try { ss?.close() } catch (e: IOException) { /* abaikan */ }
        pool.shutdownNow()
    }

    // ---------- Jawaban pengguna ----------
    fun asks(): List<Recv.Ask> = synchronized(lock) {
        tidy()
        pairs.values.filter { it.state == "asking" }.map { Recv.Ask(it.id, true, it.from, it.code, 0, 0, emptyList(), "", it.created) } +
            offers.values.filter { it.status == "pending" }.map { o ->
                Recv.Ask(o.id, false, o.from, "", o.files.size, o.total, o.files.values.take(5).map { it.name to it.size }, o.text, o.created)
            }
    }

    fun answer(id: String, accept: Boolean) {
        var textFrom: Offer? = null
        synchronized(lock) {
            pairs[id]?.takeIf { it.state == "asking" }?.let { p ->
                if (accept) {
                    p.secret = token()
                    trust(p.from, p.secret, p.addr)
                    p.state = "accepted"
                } else p.state = "rejected"
            }
            offers[id]?.takeIf { it.status == "pending" }?.let { o ->
                o.status = if (accept) "accepted" else "rejected"
                if (accept && o.text.isNotEmpty()) textFrom = o
            }
            lock.notifyAll()
        }
        textFrom?.let { RecvNote.text(ctx, it.from.optString("name"), it.text) }
        RecvNote.askDone(ctx, id)
    }

    private fun trust(from: JSONObject, secret: String, addr: String) {
        val id = from.optString("id")
        Peer.trustIncoming(id, secret)
        Recv.putMate(id, from.optString("name"), from.optString("kind", "phone"), from.optString("os"), addr)
    }

    private fun token(): String {
        val b = ByteArray(32).also { rnd.nextBytes(it) }
        return android.util.Base64.encodeToString(b, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
    }

    private fun hex(n: Int): String = ByteArray(n).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private fun tidy() {
        val now = System.currentTimeMillis()
        pairs.entries.removeIf { now - it.value.created > 240_000 }
        for (o in offers.values) if (o.status == "pending" && now - o.created > 120_000) { o.status = "expired"; lock.notifyAll() }
        offers.entries.removeIf { now - it.value.created > 86_400_000L }
    }

    // ---------- HTTP ----------
    private class Req(val method: String, val path: String, val q: Map<String, String>, val h: Map<String, String>,
                      val input: InputStream, val ip: String) {
        val length: Long get() = h["content-length"]?.toLongOrNull() ?: 0L
        fun body(): JSONObject {
            val n = length.coerceAtMost(256 * 1024).toInt()
            val b = ByteArray(n)
            var got = 0
            while (got < n) { val r = input.read(b, got, n - got); if (r < 0) break; got += r }
            return try { JSONObject(String(b, 0, got, Charsets.UTF_8)) } catch (e: Exception) { JSONObject() }
        }
    }

    private class Fail(val status: Int, val code: String, msg: String) : Exception(msg)

    private fun fail(status: Int, code: String, msg: String): Nothing = throw Fail(status, code, msg)

    private fun readHead(input: InputStream): String? {
        val sb = StringBuilder()
        var state = 0
        while (sb.length < 16384) {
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

    private fun send(out: OutputStream, status: Int, o: JSONObject) {
        val body = o.toString().toByteArray()
        val text = when (status) { 200 -> "OK"; 202 -> "Accepted"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 403 -> "Forbidden"
            404 -> "Not Found"; 409 -> "Conflict"; 410 -> "Gone"; 413 -> "Payload Too Large"; 429 -> "Too Many Requests"; else -> "Error" }
        out.write(("HTTP/1.1 $status $text\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray())
        out.write(body)
        out.flush()
    }

    private fun query(q: String): Map<String, String> {
        val m = HashMap<String, String>()
        for (part in q.split("&")) {
            if (part.isEmpty()) continue
            val i = part.indexOf('=')
            try {
                if (i < 0) m[URLDecoder.decode(part, "UTF-8")] = ""
                else m[URLDecoder.decode(part.substring(0, i), "UTF-8")] = URLDecoder.decode(part.substring(i + 1), "UTF-8")
            } catch (e: Exception) { /* abaikan */ }
        }
        return m
    }

    private fun handle(sock: Socket) {
        try {
            sock.soTimeout = 60_000
            val input = sock.getInputStream().buffered(65536)
            val out = sock.getOutputStream()
            val head = readHead(input) ?: return
            val lines = head.split("\r\n")
            val first = lines[0].split(" ")
            if (first.size < 2) return
            val h = HashMap<String, String>()
            for (l in lines.drop(1)) { val i = l.indexOf(':'); if (i > 0) h[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim() }
            val target = first[1]
            val req = Req(first[0].uppercase(), target.substringBefore('?'), query(target.substringAfter('?', "")), h, input,
                sock.inetAddress?.hostAddress ?: "?")
            // 4.3 Bagikan ke sekitar: isi file dan halaman tamu bukan JSON
            if (req.method == "GET" && (req.path.startsWith("/dbp/1/share/") || req.path.startsWith("/api/bagi/"))) { shareItem(req, out); return }
            if (req.method == "GET" && req.path == "/bagi") { page(out); return }
            val (status, body) = try { route(req) } catch (e: Fail) {
                e.status to JSONObject().put("error", e.code).put("message", e.message)
            } catch (e: Share.Denied) {
                e.status to JSONObject().put("error", e.code).put("message", e.message).put("detail", e.message).put("home", false)
            }
            send(out, status, body)
        } catch (e: Exception) {
            // koneksi putus: abaikan
        } finally {
            try { sock.close() } catch (e: IOException) { /* abaikan */ }
        }
    }

    // ---------- 4.3 Bagikan ke sekitar ----------
    /** Siapa yang mengambil: (tepercaya?, kunci, nama, jenis). Browser tidak pernah tepercaya di HP. */
    private fun who(r: Req, browser: Boolean): Triple<Boolean, String, Pair<String, String>> {
        if (!browser) caller(r)?.let { id ->
            val m = Recv.mates().firstOrNull { it.id == id }
            val n = Recv.near[id]
            return Triple(true, id, (m?.name ?: n?.name ?: L.t("Perangkat")) to (m?.kind ?: n?.kind ?: "phone"))
        }
        if (browser) return Triple(false, "b:${r.ip}", "${L.t("Browser")} · ${r.ip}" to "browser")
        val n = Recv.nearby().firstOrNull { it.addr.substringBeforeLast(':') == r.ip }
        return Triple(false, r.ip, (n?.name ?: r.ip) to (n?.kind ?: "laptop"))
    }

    private fun shareList(r: Req, browser: Boolean): Pair<Int, JSONObject> {
        val (trusted, key, nk) = who(r, browser)
        Share.check(r.ip, trusted, r.q["code"] ?: "")
        Share.note(key, nk.first, nk.second)
        return 200 to Share.public(ctx).apply { if (browser) put("home", false) }
    }

    private fun ascii(n: String) = n.replace(Regex("[^A-Za-z0-9._ ()-]"), "_")

    private fun shareItem(r: Req, out: OutputStream) {
        val browser = r.path.startsWith("/api/bagi/")
        val iid = r.path.substringAfterLast('/')
        try {
            val (trusted, key, nk) = who(r, browser)
            Share.check(r.ip, trusted, r.q["code"] ?: "")
            val it = Share.item(iid)
            if (r.q["thumb"] == "1") { // 4.3.2: gambar kecil, tidak dihitung "diambil"
                val b = Share.thumb(ctx, it) ?: throw Share.Denied(404, "not_found", L.t("Tidak ditemukan."))
                out.write(("HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: ${b.size}\r\nCache-Control: private, max-age=3600\r\nConnection: close\r\n\r\n").toByteArray())
                out.write(b); out.flush()
                return
            }
            val inp = Share.open(ctx, it)
            inp.use { s ->
                val enc = java.net.URLEncoder.encode(it.name, "UTF-8").replace("+", "%20")
                out.write(("HTTP/1.1 200 OK\r\nContent-Type: ${FileSaver.mimeOf(it.name)}\r\nContent-Length: ${it.size}\r\n" +
                    "Content-Disposition: attachment; filename=\"${ascii(it.name)}\"; filename*=UTF-8''$enc\r\n" +
                    "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray())
                FileSaver.copy(s, out, it.size)
                out.flush()
            }
            Share.note(key, nk.first, nk.second, iid, it.size)
        } catch (e: Share.Denied) {
            send(out, e.status, JSONObject().put("error", e.code).put("message", e.message).put("detail", e.message).put("home", false))
        }
    }

    private fun page(out: OutputStream) {
        val body = try { ctx.assets.open("bagi.html").use { it.readBytes() } } catch (e: Exception) { ByteArray(0) }
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\n" +
            "Cache-Control: no-cache\r\nX-Frame-Options: DENY\r\nConnection: close\r\n\r\n").toByteArray())
        out.write(body)
        out.flush()
    }

    /** Perangkat Tepercaya yang memanggil (X-DBP-From + Bearer), atau null = belum dikenal. */
    private fun caller(r: Req): String? {
        val id = r.h["x-dbp-from"] ?: return null
        val auth = r.h["authorization"] ?: return null
        if (!auth.lowercase().startsWith("bearer ")) return null
        return if (Peer.secretOk(id, auth.substring(7).trim())) id else null
    }

    private fun route(r: Req): Pair<Int, JSONObject> {
        val p = r.path
        return when {
            r.method == "GET" && p == "/dbp/1/info" -> 200 to Recv.hello(ctx).apply {
                remove("t"); put("accept_unknown", Recv.askUnknown)
                // 4.2.10: perangkat Tepercaya yang bertanya minta bukti bahwa ini benar HP ini
                val from = r.h["x-dbp-from"] ?: ""; val n = r.q["nonce"] ?: ""
                val l = if (from.isNotEmpty() && Regex("[0-9a-f]{16,64}").matches(n)) Peer.linkById(from) else null
                if (l != null) put("proof", Peer.proof(l.secret, n, Peer.myId, from))
            }
            r.method == "POST" && p == "/dbp/1/pair/start" -> pairStart(r)
            r.method == "POST" && p == "/dbp/1/pair/confirm" -> pairConfirm(r.body().optString("pair"))
            r.method == "DELETE" && p == "/dbp/1/pair" -> {
                val id = caller(r) ?: fail(401, "not_paired", "Perangkat ini tidak tersambung.")
                Recv.forgetMate(id)
                Peer.forgetById(id)
                200 to JSONObject().put("ok", true)
            }
            r.method == "POST" && p == "/dbp/1/offer" -> offer(r)
            p.startsWith("/dbp/1/offer/") && r.method == "GET" -> offerStatus(p.removePrefix("/dbp/1/offer/"))
            p.startsWith("/dbp/1/offer/") && r.method == "DELETE" -> offerCancel(p.removePrefix("/dbp/1/offer/"))
            p == "/dbp/1/upload" && r.method == "GET" -> uploadPos(r)
            p == "/dbp/1/upload" && r.method == "PUT" -> upload(r)
            r.method == "GET" && p == "/dbp/1/share" -> shareList(r, false)
            r.method == "GET" && p == "/api/bagi" -> shareList(r, true)
            p.startsWith("/dbp/1/") -> fail(403, "forbidden", "Isi HP tidak bisa dijelajah dari perangkat lain.")
            else -> fail(404, "not_found", "Tidak ditemukan.")
        }
    }

    private fun pairStart(r: Req): Pair<Int, JSONObject> {
        val b = r.body()
        val from = b.optJSONObject("from") ?: JSONObject()
        val nonce = b.optString("nonce")
        val id = from.optString("id")
        if (!Regex("[0-9a-f]{16,64}").matches(nonce) || id.isEmpty() || id == Peer.myId || id.length > 64)
            fail(400, "bad_request", "Permintaan sambung tidak sah.")
        val nonceB = hex(16)
        val pid: String
        synchronized(lock) {
            tidy()
            if (pairs.values.count { it.state == "asking" } >= 3) fail(429, "too_many", "Terlalu banyak permintaan sambung yang menunggu.")
            pid = "p" + hex(8)
            val clean = JSONObject().put("id", id).put("name", from.optString("name").take(60).ifEmpty { r.ip })
                .put("kind", from.optString("kind", "laptop")).put("os", from.optString("os").take(20))
            pairs[pid] = Pairing(pid, clean, Peer.code(id, Peer.myId, nonce, nonceB), System.currentTimeMillis(),
                "${r.ip}:${from.optInt("port", 8000)}")
        }
        RecvNote.ask(ctx)
        return 200 to JSONObject().put("pair", pid).put("nonce", nonceB).put("id", Peer.myId).put("name", Net.deviceName())
    }

    private fun pairConfirm(pid: String): Pair<Int, JSONObject> {
        val end = System.currentTimeMillis() + 25_000
        val pr: Pairing
        synchronized(lock) {
            while (true) {
                val x = pairs[pid] ?: fail(410, "expired", "Permintaan sambung sudah habis waktunya.")
                if (x.state == "asking" && System.currentTimeMillis() - x.created > 120_000) x.state = "expired"
                if (x.state != "asking" || System.currentTimeMillis() >= end) { pr = x; break }
                lock.wait(1000)
            }
        }
        return when (pr.state) {
            "accepted" -> 200 to JSONObject().put("ok", true).put("status", "accepted").put("secret", pr.secret).put("grants", JSONObject())
            "asking" -> 200 to JSONObject().put("ok", false).put("status", "pending")
            "rejected" -> fail(403, "rejected", "Permintaan sambung ditolak.")
            else -> fail(410, "expired", "Permintaan sambung sudah habis waktunya.")
        }
    }

    private fun freeBytes(): Long = try {
        val d = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        android.os.StatFs(d.path).let { it.availableBlocksLong * it.blockSizeLong }
    } catch (e: Exception) { Long.MAX_VALUE }

    private fun offer(r: Req): Pair<Int, JSONObject> {
        val b = r.body()
        val from = b.optJSONObject("from") ?: JSONObject()
        val fromId = from.optString("id")
        val t = caller(r)
        if (fromId == Peer.myId) fail(400, "bad_request", "Tawaran tidak sah.")
        if (t == null && fromId.isNotEmpty() && Peer.link(fromId) != null) fail(401, "not_paired", "Sambungan dengan HP ini sudah diputus. Sambungkan lagi.")
        if (t == null && !Recv.askUnknown) fail(403, "forbidden", "HP ini tidak menerima kiriman dari perangkat yang belum dikenal.")
        val arr = b.optJSONArray("files") ?: JSONArray()
        val text = b.optString("text").trim().take(20000)
        if (arr.length() == 0 && text.isEmpty()) fail(400, "bad_request", "Tawaran kosong.")
        if (arr.length() > 500) fail(400, "bad_request", "Daftar file tidak sah.")
        val files = LinkedHashMap<String, F>()
        var total = 0L
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val fid = o.optString("fid").take(40)
            val size = o.optLong("size", -1)
            if (fid.isEmpty() || files.containsKey(fid) || size < 0) fail(400, "bad_request", "Daftar file tidak sah.")
            files[fid] = F(fid, clean(o.optString("name")), size)
            total += size
        }
        if (t == null && total > Recv.UNKNOWN_MAX) fail(413, "too_large", "Kiriman dari perangkat yang belum dikenal maksimal 2 GB.")
        if (total > freeBytes() - 50L * 1024 * 1024) fail(413, "too_large", "Ruang di HP ${Net.deviceName()} tidak cukup.")
        val who = JSONObject().put("id", fromId.ifEmpty { "anon-" + r.ip }).put("name", (t?.let { Recv.mates().firstOrNull { m -> m.id == it }?.name }
            ?: from.optString("name").take(60)).ifEmpty { r.ip }).put("kind", from.optString("kind", "laptop"))
        val o: Offer
        synchronized(lock) {
            tidy()
            if (t == null && offers.values.count { it.status == "pending" && it.from.optString("id") == who.optString("id") } >= 3)
                fail(429, "too_many", "Terlalu banyak kiriman yang menunggu jawaban.")
            o = Offer("o" + hex(8), who, t != null, files, text, total, System.currentTimeMillis())
            offers[o.id] = o
            if (t != null) o.status = "accepted" // Tepercaya: langsung diterima
        }
        if (t != null) {
            val port = from.optInt("port", 0)
            Recv.putMate(t, who.optString("name"), who.optString("kind"), from.optString("os"), if (port > 0) "${r.ip}:$port" else "")
            if (text.isNotEmpty()) RecvNote.text(ctx, who.optString("name"), text)
            return 200 to JSONObject().put("offer", o.id).put("status", "accepted").put("folder", "").put("skip", JSONArray())
        }
        RecvNote.ask(ctx)
        return 202 to JSONObject().put("offer", o.id).put("status", "pending")
    }

    private fun offerStatus(oid: String): Pair<Int, JSONObject> {
        val end = System.currentTimeMillis() + 25_000
        synchronized(lock) {
            while (true) {
                tidy()
                val o = offers[oid] ?: fail(410, "expired", "Kiriman sudah habis waktunya.")
                if (o.status != "pending" || System.currentTimeMillis() >= end)
                    return 200 to JSONObject().put("offer", oid).put("status", o.status).put("folder", "").put("skip", JSONArray())
                lock.wait(1000)
            }
        }
    }

    private fun offerCancel(oid: String): Pair<Int, JSONObject> {
        val o = synchronized(lock) { offers.remove(oid).also { lock.notifyAll() } }
        if (o != null) {
            for (f in o.files.values) tmp(o, f).delete()
            RecvNote.askDone(ctx, oid)
        }
        return 200 to JSONObject().put("ok", true)
    }

    private fun accepted(r: Req): Pair<Offer, F> = synchronized(lock) {
        val o = offers[r.q["offer"] ?: ""] ?: fail(410, "expired", "Kiriman sudah habis waktunya.")
        if (o.status != "accepted") fail(403, if (o.status == "rejected") "rejected" else "forbidden", "Kiriman belum diterima.")
        val f = o.files[r.q["fid"] ?: ""] ?: fail(404, "bad_request", "File tidak ada dalam kiriman ini.")
        o to f
    }

    private fun sha(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** File setengah jadi. Dari Tepercaya kuncinya tetap walau tawarannya baru, jadi kiriman yang putus bisa dilanjutkan. */
    private fun tmp(o: Offer, f: F): File =
        File(tmpDir, if (o.trusted) "t" + sha(o.from.optString("id") + "/" + f.fid).take(24) else o.id + f.fid.replace(Regex("[^A-Za-z0-9_-]"), "_"))

    private fun uploadPos(r: Req): Pair<Int, JSONObject> {
        val (o, f) = accepted(r)
        if (f.done) return 200 to JSONObject().put("received", f.size).put("saved", f.saved).put("duplicate", false)
        return 200 to JSONObject().put("received", tmp(o, f).let { if (it.exists()) it.length() else 0L })
    }

    private fun upload(r: Req): Pair<Int, JSONObject> {
        val (o, f) = accepted(r)
        if (f.done) return 200 to JSONObject().put("saved", f.saved).put("duplicate", false)
        val tf = tmp(o, f)
        val have = if (tf.exists()) tf.length() else 0L
        val offset = r.q["offset"]?.toLongOrNull() ?: 0L
        if (offset != have) return 409 to JSONObject().put("error", "offset").put("message", "Posisi kiriman tidak cocok.").put("received", have)
        val len = r.length
        if (offset + len > f.size) { tf.delete(); fail(409, "too_large", "Ukuran tidak cocok dengan tawaran, kirim ulang dari awal.") }
        RecvNote.progress(ctx, o.from.optString("name"), o.files.values.count { it.done } + 1, o.files.size)
        java.io.FileOutputStream(tf, offset > 0).use { out ->
            val buf = ByteArray(64 * 1024)
            var left = len
            while (left > 0) {
                val n = r.input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                out.write(buf, 0, n)
                left -= n
            }
        }
        val size = tf.length()
        if (size < f.size) return 200 to JSONObject().put("received", size)
        val (final, uri) = tf.inputStream().use { FileSaver.saveUri(ctx, "DropBridge", f.name, size, it) }
        tf.delete()
        f.done = true; f.saved = final
        val all = synchronized(lock) { o.files.values.all { it.done } }
        Recv.add(Recv.Got(final, o.from.optString("name"), uri?.toString() ?: "", size, System.currentTimeMillis(), "", o.id))
        if (all) RecvNote.finished(ctx, o.from.optString("name"), o.files.size, o.files.values.all { FileSaver.mimeOf(it.name).startsWith("image/") })
        return 200 to JSONObject().put("saved", final).put("duplicate", false).put("folder", "")
    }

    private fun clean(n: String): String {
        val c = n.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().trim('.')
        return if (c.isEmpty()) "file" else c.take(150)
    }
}

/** Uri file yang masuk, untuk dibuka. */
fun recvUri(g: Recv.Got): Uri? = if (g.uri.isEmpty()) null else Uri.parse(g.uri)
