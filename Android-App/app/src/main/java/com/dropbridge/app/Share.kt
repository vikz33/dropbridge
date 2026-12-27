package com.dropbridge.app

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * 4.3 "Bagikan ke sekitar" (papan 61–64, design/protocol.md 5.6), sama dengan laptop (PC-App/app/share.py):
 * satu pembagian aktif; file/teks diambil sendiri oleh perangkat lain selama N menit.
 * File dari pemilih (Tambah file) dibagikan dari tempatnya; file dari menu Bagikan Android disalin dulu ke
 * folder aplikasi `bagi` (izin bacanya bisa hilang) dan dihapus saat berhenti. File asli tidak pernah dihapus.
 */
object Share {
    const val MAX_BYTES = 2L * 1024 * 1024 * 1024 // batas HP: 2 GB
    const val MAX_TEXT = 20000
    private const val CODE_TRIES = 5
    private const val CODE_BLOCK = 60_000L
    private const val CODE_TRIES_ALL = 40
    private const val MAX_MIN = 24 * 60

    class Item(val id: String, val kind: String, val name: String, val size: Long, val uri: String, val copy: String, val text: String) {
        @Volatile var taken = 0
        val photo: Boolean get() = kind == "file" && FileSaver.mimeOf(name).startsWith("image/")
    }

    class Taker(val key: String, @Volatile var name: String, val kind: String) {
        val got = HashSet<String>(); var listed = false; var bytes = 0L; var last = 0L
    }

    class Denied(val status: Int, val code: String, msg: String) : Exception(msg)

    private val lock = Object()
    private val rnd = SecureRandom()
    private val items = ArrayList<Item>()
    private val takers = LinkedHashMap<String, Taker>()
    private val fails = HashMap<String, Pair<Int, Long>>()
    private var failsAll = 0
    @Volatile var active = false; private set
    @Volatile var sid = ""; private set
    @Volatile var mode = "trusted"; private set
    @Volatile var code = ""; private set
    /** Waktu berakhir (ms), 0 = sampai dihentikan. */
    @Volatile var ends = 0L; private set
    @Volatile var started = 0L; private set
    private var app: Context? = null
    private val main = Handler(Looper.getMainLooper())

    private fun hex(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) }
    fun dir(c: Context): File = File(c.getExternalFilesDir(null) ?: c.filesDir, "bagi").apply { mkdirs() }

    // ---------- Daftar (draf atau yang sedang dibagikan) ----------
    fun list(): List<Item> = synchronized(lock) { items.toList() }
    fun files(): List<Item> = list().filter { it.kind == "file" }
    fun texts(): List<Item> = list().filter { it.kind == "text" }
    fun total(): Long = files().sumOf { it.size }
    fun isEmpty(): Boolean = synchronized(lock) { items.isEmpty() }

    private fun meta(c: Context, uri: Uri): Pair<String, Long> {
        var name = ""; var size = -1L
        try {
            c.contentResolver.query(uri, null, null, null, null)?.use { cur ->
                if (cur.moveToFirst()) {
                    val ni = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = cur.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0) name = cur.getString(ni) ?: ""
                    if (si >= 0 && !cur.isNull(si)) size = cur.getLong(si)
                }
            }
        } catch (e: Exception) { /* abaikan */ }
        if (name.isEmpty()) name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        return clean(name) to size
    }

    private fun clean(n: String): String {
        val s = n.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1f]"), "_").trim().trimStart('.')
        return s.take(150).ifEmpty { "file" }
    }

    private fun room(add: Long): String? =
        if (total() + add > MAX_BYTES) L.t("Terlalu besar: HP bisa membagikan paling banyak 2 GB sekaligus.") else null

    /** File dari pemilih (izin baca tetap): dibagikan dari tempatnya. Null = berhasil, selain itu pesan. */
    fun addUri(c: Context, uri: Uri): String? {
        try { c.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { /* tidak bisa: tetap dicoba */ }
        val (name, size) = meta(c, uri)
        if (size < 0) return addCopy(c, uri) // ukuran tidak diketahui: salin dulu supaya ukurannya pasti
        room(size)?.let { return it }
        synchronized(lock) { items.add(Item(hex(6), "file", name, size, uri.toString(), "", "")) }
        changed()
        return null
    }

    /** File dari menu Bagikan Android: disalin ke folder aplikasi (jalankan di latar). */
    fun addCopy(c: Context, uri: Uri): String? {
        val (name, size) = meta(c, uri)
        if (size > 0) room(size)?.let { return it }
        val f = File(dir(c), hex(8))
        try {
            (c.contentResolver.openInputStream(uri) ?: return L.t("File tidak bisa dibaca.")).use { inp ->
                f.outputStream().use { FileSaver.copy(inp, it, -1) }
            }
        } catch (e: Exception) { f.delete(); return L.t("File tidak bisa dibaca.") }
        room(f.length())?.let { f.delete(); return it }
        synchronized(lock) { items.add(Item(hex(6), "file", name, f.length(), "", f.absolutePath, "")) }
        changed()
        return null
    }

    fun addText(t: String): String? {
        val s = t.trim()
        if (s.isEmpty()) return L.t("Teks masih kosong.")
        if (s.length > MAX_TEXT) return L.t("Teks terlalu panjang.")
        val first = s.lineSequence().first().take(60)
        synchronized(lock) { items.add(Item(hex(6), "text", first, s.toByteArray().size.toLong(), "", "", s)) }
        changed()
        return null
    }

    fun remove(id: String) {
        synchronized(lock) {
            items.firstOrNull { it.id == id }?.let { if (it.copy.isNotEmpty()) File(it.copy).delete(); items.remove(it) }
        }
        if (active && isEmpty()) app?.let { stop(it) } else changed()
    }

    /** Buang draf (tidak sedang dibagikan). */
    fun clearDraft(c: Context) {
        if (active) return
        synchronized(lock) { items.clear() }
        dir(c).listFiles()?.forEach { it.delete() }
    }

    // ---------- Mulai / perpanjang / berhenti ----------
    fun start(c: Context, m: String, minutes: Int): String? {
        if (isEmpty()) return L.t("Tambahkan file atau teks dulu.")
        app = c.applicationContext
        synchronized(lock) {
            mode = if (m in listOf("trusted", "all", "code")) m else "trusted"
            code = "${rnd.nextInt(9000) + 1000}"
            sid = hex(6)
            started = System.currentTimeMillis()
            ends = if (minutes <= 0) 0L else started + minutes.coerceAtMost(MAX_MIN) * 60_000L
            takers.clear(); fails.clear(); failsAll = 0
            for (i in items) i.taken = 0
            active = true
        }
        RecvService.ensure(c)
        watch()
        changed()
        return null
    }

    fun extend(minutes: Int) {
        if (!active || ends == 0L) return
        val cap = System.currentTimeMillis() + MAX_MIN * 60_000L
        ends = minOf(cap, maxOf(ends, System.currentTimeMillis()) + minutes * 60_000L)
        changed()
    }

    fun stop(c: Context) {
        val was = active
        synchronized(lock) {
            active = false; sid = ""; ends = 0L; thumbs.clear()
            items.clear(); takers.clear(); fails.clear()
        }
        dir(c).listFiles()?.forEach { it.delete() }
        if (was) {
            changed()
            RecvService.ensure(c)
        }
    }

    /** Detik tersisa, null = sampai dihentikan. */
    fun left(): Long? = if (ends == 0L) null else maxOf(0L, (ends - System.currentTimeMillis()) / 1000)

    private fun expired(): Boolean = active && ends > 0 && System.currentTimeMillis() >= ends

    private val tick = object : Runnable {
        override fun run() {
            if (!active) return
            if (expired()) { app?.let { stop(it) }; return }
            main.postDelayed(this, 1000)
        }
    }

    private fun watch() { main.removeCallbacks(tick); main.post(tick) }

    /** Umumkan perubahan segera (perangkat lain tidak perlu menunggu siaran 30 detik) + perbarui notifikasi. */
    private fun changed() {
        val c = app ?: return
        RecvNote.idle(c)
        Thread {
            try {
                DatagramSocket().use { s ->
                    s.broadcast = true
                    val out = Recv.hello(c).toString().toByteArray()
                    for (t in Net.broadcastTargets()) try { s.send(DatagramPacket(out, out.size, t, Net.UDP_PORT)) } catch (e: Exception) { }
                }
            } catch (e: Exception) { /* coba lagi di siaran berikutnya */ }
        }.start()
    }

    /** Ringkasan untuk siaran hello (tanpa isi dan tanpa kode). */
    fun summary(): JSONObject? {
        if (!active || expired()) return null
        val f = files()
        return JSONObject().put("sid", sid).put("n", f.size).put("tx", texts().size).put("total", f.sumOf { it.size })
            .put("left", left() ?: JSONObject.NULL).put("mode", mode)
    }

    // ---------- Yang mengambil ----------
    fun check(ip: String, trusted: Boolean, given: String) {
        if (!active || expired()) throw Denied(404, "not_sharing", L.t("Tidak sedang membagikan apa pun."))
        if (trusted || mode == "all") return
        if (mode == "trusted") throw Denied(403, "not_allowed", L.t("Hanya untuk perangkat tepercaya."))
        synchronized(lock) {
            val (n, until) = fails[ip] ?: (0 to 0L)
            if (until > System.currentTimeMillis()) throw Denied(429, "too_many", L.t("Terlalu banyak kode salah. Coba lagi sebentar lagi."))
            if (given.isEmpty()) throw Denied(401, "need_code", L.t("Masukkan kode dari perangkat yang membagikan."))
            if (MessageDigest.isEqual(given.trim().toByteArray(), code.toByteArray())) { fails.remove(ip); return }
            val k = n + 1
            fails[ip] = if (k >= CODE_TRIES) 0 to System.currentTimeMillis() + CODE_BLOCK else k to 0L
            failsAll++
            if (failsAll >= CODE_TRIES_ALL) { code = "${rnd.nextInt(9000) + 1000}"; failsAll = 0 }
        }
        throw Denied(403, "bad_code", L.t("Kode salah."))
    }

    fun note(key: String, name: String, kind: String, iid: String = "", bytes: Long = 0) {
        synchronized(lock) {
            if (!active) return
            val t = takers.getOrPut(key) { Taker(key, name, kind) }
            if (name.isNotEmpty()) t.name = name
            t.last = System.currentTimeMillis()
            if (iid.isNotEmpty()) {
                if (t.got.add(iid)) items.firstOrNull { it.id == iid }?.let { it.taken++ }
                t.bytes += bytes
            } else t.listed = true
        }
    }

    fun takerList(): List<Taker> = synchronized(lock) { takers.values.sortedByDescending { it.last } }

    fun public(c: Context): JSONObject {
        val all = list()
        val f = all.count { it.kind == "file" }
        val a = JSONArray()
        for (i in all) a.put(JSONObject().put("id", i.id).put("kind", i.kind).put("name", i.name).put("size", i.size)
            .apply { if (i.kind == "text") put("text", i.text) })
        return JSONObject().put("sid", sid).put("id", Peer.myId).put("name", Net.deviceName()).put("kind", "phone")
            .put("mode", mode).put("left", left() ?: JSONObject.NULL).put("files", f).put("texts", all.size - f).put("items", a)
    }

    fun item(iid: String): Item {
        val it = list().firstOrNull { it.id == iid && it.kind == "file" } ?: throw Denied(404, "not_found", L.t("Tidak ditemukan."))
        return it
    }

    fun open(c: Context, it: Item): InputStream = try {
        if (it.copy.isNotEmpty()) FileInputStream(it.copy) else c.contentResolver.openInputStream(Uri.parse(it.uri))!!
    } catch (e: Exception) { throw Denied(410, "gone", L.t("File ini sudah tidak ada di HP pembagi.")) }

    private val thumbs = ConcurrentHashMap<String, ByteArray>()

    /** 4.3.2: gambar kecil JPEG (±320 px) foto yang dibagikan, null bila bukan foto / gagal. */
    fun thumb(c: Context, it: Item): ByteArray? {
        if (!it.photo) return null
        thumbs[it.id]?.let { return it }
        return try {
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open(c, it).use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
            if (o.outWidth <= 0) return null
            var s = 1
            while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 320) s *= 2
            val bm = open(c, it).use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = s }) } ?: return null
            val out = java.io.ByteArrayOutputStream()
            bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 75, out)
            bm.recycle()
            out.toByteArray().also { b -> if (thumbs.size < 200) thumbs[it.id] = b }
        } catch (e: Exception) { null }
    }

    fun modeLabel(m: String = mode): String = when (m) {
        "all" -> L.t("Semua di Wi-Fi ini"); "code" -> L.t("Dengan kode"); else -> L.t("Tepercaya saja")
    }

    /** Alamat halaman tamu (teman tanpa aplikasi), dengan kode bila perlu. */
    fun guestUrl(): String? {
        val ip = Net.lanIps().firstOrNull() ?: return null
        val p = Recv.port.takeIf { it > 0 } ?: return null
        return "http://$ip:$p/bagi" + if (mode == "code") "?k=$code" else ""
    }
}

/** 4.3: HP ini mengambil dari perangkat lain yang sedang membagikan (bagian "Dibagikan di sekitar"). */
object ShareGet {
    class Job(val id: String, val name: String, val count: Int, val total: Long) {
        @Volatile var done = 0; @Volatile var bytes = 0L; @Volatile var state = "run"; @Volatile var error = ""
    }

    val jobs = ConcurrentHashMap<String, Job>()
    /** Yang sudah diunduh per pembagian (sid → id item). */
    private val have = ConcurrentHashMap<String, MutableSet<String>>()
    private val pool = Executors.newSingleThreadExecutor()
    private val codes = ConcurrentHashMap<String, String>()

    fun code(id: String): String = codes[id] ?: ""
    fun setCode(id: String, c: String) { codes[id] = c }
    fun has(sid: String, iid: String): Boolean { load(); return have[sid]?.contains(iid) == true }
    /** 4.3.4: berapa file pembagian ini yang sudah diunduh HP ini (tersimpan, tahan aplikasi ditutup). */
    fun count(sid: String): Int { load(); return have[sid]?.size ?: 0 }

    @Volatile private var loaded = false
    @Synchronized private fun load() {
        if (loaded) return
        loaded = true
        try {
            val o = org.json.JSONObject(Prefs.get("bagiHave").ifEmpty { "{}" })
            for (k in o.keys()) { val a = o.optJSONArray(k) ?: continue
                have[k] = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>()).apply { for (i in 0 until a.length()) add(a.optString(i)) } }
        } catch (e: Exception) { /* mulai kosong */ }
    }
    @Synchronized private fun saveHave() {
        val o = org.json.JSONObject()
        for ((k, v) in have.entries.toList().takeLast(30)) o.put(k, org.json.JSONArray(v.toList()))
        Prefs.put("bagiHave", o.toString())
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun conn(n: Recv.Near, path: String, timeout: Int): HttpURLConnection {
        val c = URL("http://${n.addr}$path").openConnection() as HttpURLConnection
        c.connectTimeout = 5000; c.readTimeout = timeout
        c.setRequestProperty("User-Agent", Net.UA)
        Peer.linkById(n.id)?.let { Peer.auth(c, it) } ?: c.setRequestProperty("X-DBP-From", Peer.myId)
        return c
    }

    /** Isi pembagian: (status, json). */
    fun list(n: Recv.Near): Pair<Int, JSONObject> {
        val c = conn(n, "/dbp/1/share?code=" + enc(code(n.id)), 8000)
        try {
            val st = c.responseCode
            val text = (if (st in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            return st to (try { JSONObject(text) } catch (e: Exception) { JSONObject() })
        } finally { c.disconnect() }
    }

    private val pics = ConcurrentHashMap<String, android.graphics.Bitmap>()

    /** 4.3.2: gambar kecil foto dari pembagi (disimpan di memori selama aplikasi hidup). Jalankan di latar. */
    fun thumb(n: Recv.Near, sid: String, iid: String): android.graphics.Bitmap? {
        pics["$sid/$iid"]?.let { return it }
        return try {
            val c = conn(n, "/dbp/1/share/" + enc(iid) + "?thumb=1&code=" + enc(code(n.id)), 10_000)
            try {
                if (c.responseCode != 200) return null
                val bm = c.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) } ?: return null
                if (pics.size > 300) pics.clear()
                bm.also { pics["$sid/$iid"] = it }
            } finally { c.disconnect() }
        } catch (e: Exception) { null }
    }

    /** Unduh item yang dipilih di latar: foto → Galeri, lainnya → Download › DropBridge, tercatat di Baru masuk. */
    fun fetch(ctx: Context, n: Recv.Near, sid: String, items: List<JSONObject>) {
        val who = n.name
        val job = Job(n.id, who, items.size, items.sumOf { it.optLong("size") })
        jobs[n.id] = job
        val app = ctx.applicationContext
        pool.execute {
            var photos = true
            for (it in items) {
                try {
                    val c = conn(n, "/dbp/1/share/" + enc(it.optString("id")) + "?code=" + enc(code(n.id)), 30_000)
                    try {
                        if (c.responseCode != 200) throw java.io.IOException(L.t("Perangkat itu menolak."))
                        val size = it.optLong("size")
                        val name = it.optString("name").ifEmpty { "file" }
                        val counted = object : java.io.FilterInputStream(c.inputStream) {
                            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { r -> if (r > 0) job.bytes += r }
                        }
                        val (final, uri) = FileSaver.saveUri(app, "DropBridge", name, size, counted)
                        if (!FileSaver.mimeOf(name).startsWith("image/")) photos = false
                        Recv.add(Recv.Got(final, who, uri?.toString() ?: "", size, System.currentTimeMillis(), "", "bagi-$sid"))
                        load()
                        have.getOrPut(sid) { java.util.Collections.newSetFromMap(ConcurrentHashMap()) }.add(it.optString("id"))
                        saveHave()
                        job.done++
                    } finally { c.disconnect() }
                } catch (e: Exception) {
                    job.error = (e as? NetError)?.message ?: e.message?.takeIf { e is java.io.IOException && it.isNotEmpty() } ?: L.t("Perangkat itu tidak bisa dihubungi.")
                }
            }
            job.state = if (job.done == job.count) "done" else "error"
            if (job.done > 0) RecvNote.finished(app, who, job.done, photos)
        }
    }

    /** Pesan galat dari perangkat pembagi. */
    fun err(j: JSONObject, fallback: String): String = when (j.optString("error")) {
        // pesan dalam bahasa HP ini, bukan bahasa perangkat pembagi
        "bad_code" -> L.t("Kode salah.")
        "too_many" -> L.t("Terlalu banyak kode salah. Coba lagi sebentar lagi.")
        "need_code" -> L.t("Masukkan kode dari perangkat yang membagikan.")
        "not_allowed" -> L.t("Hanya untuk perangkat tepercaya.")
        "not_sharing" -> L.t("Tidak sedang membagikan apa pun.")
        else -> j.optString("message").ifEmpty { j.optString("detail").ifEmpty { fallback } }
    }
}
