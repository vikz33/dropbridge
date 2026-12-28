package com.dropbridge.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Protokol 4 (dbp/1, design/protocol.md) dari sisi HP (4.1: HP mengirim dan menjelajah).
 * - Laptop yang disambung dengan PIN tetap memakai jalur lama untuk semuanya; di belakang layar HP "naik kelas"
 *   jadi Tepercaya di laptop itu (tanpa kode), supaya tampil di daftar Perangkat laptop.
 * - Laptop yang disambung dengan kode 4 angka (tanpa PIN) memakai jalur baru: token di Net berbentuk "dbp:<pc_id>"
 *   dan Net menerjemahkan jalur lama (/api/folders, /api/files, ...) ke /dbp/1/.
 */
object Peer {
    const val TOKEN = "dbp:"

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** Kode tetap HP ini di protokol 4 (22 karakter), terpisah dari deviceId PIN lama. */
    val myId: String
        get() {
            var v = Prefs.get("dbpId")
            if (v.length != 22) {
                val b = ByteArray(16).also { SecureRandom().nextBytes(it) }
                v = android.util.Base64.encodeToString(b, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING).take(22)
                Prefs.put("dbpId", v)
            }
            return v
        }

    fun who(): JSONObject = JSONObject().put("id", myId).put("name", Net.deviceName()).put("kind", "phone")
        .put("os", "android").put("port", Recv.port)

    // ---------- Laptop Tepercaya (disimpan per pc_id) ----------
    class Link(val pcId: String, val id: String, val secret: String, val grants: JSONObject, val viaPin: Boolean) {
        fun can(g: String) = grants.optBoolean(g, false)
        /** Peran lama untuk layar yang sudah ada: tanpa hak lihat = "hanya kirim". */
        val role: String get() = if (can("view")) "full" else "send"
    }

    private fun all(): JSONObject = try { JSONObject(Prefs.get("dbpLinks").ifEmpty { "{}" }) } catch (e: Exception) { JSONObject() }

    fun link(pcId: String): Link? {
        if (pcId.isEmpty()) return null
        val o = all().optJSONObject(pcId) ?: return null
        val s = o.optString("secret")
        if (s.isEmpty()) return null
        return Link(pcId, o.optString("id"), s, o.optJSONObject("grants") ?: JSONObject(), o.optBoolean("pin"))
    }

    @Synchronized
    fun save(pcId: String, id: String, secret: String, grants: JSONObject?, viaPin: Boolean) {
        if (pcId.isEmpty()) return
        val a = all()
        a.put(pcId, JSONObject().put("id", id).put("secret", secret).put("grants", grants ?: JSONObject()).put("pin", viaPin))
        Prefs.put("dbpLinks", a.toString())
    }

    @Synchronized
    fun forget(pcId: String) {
        val a = all()
        a.remove(pcId)
        Prefs.put("dbpLinks", a.toString())
    }

    /** 4.2: perangkat yang memanggil HP ini memakai rahasia pasangan yang benar? (satu rahasia dipakai dua arah) */
    fun secretOk(id: String, secret: String): Boolean {
        val a = all()
        for (k in a.keys()) {
            val o = a.optJSONObject(k) ?: continue
            if ((o.optString("id") == id || k == id) && MessageDigest.isEqual(o.optString("secret").toByteArray(), secret.toByteArray())) return true
        }
        return false
    }

    /** Sambungan yang dibuat perangkat lain ke HP ini: simpan rahasianya (juga perbarui catatan lama untuk perangkat yang sama). */
    @Synchronized
    fun trustIncoming(id: String, secret: String) {
        val a = all()
        for (k in a.keys().asSequence().toList()) {
            val o = a.optJSONObject(k) ?: continue
            if (o.optString("id") == id) o.put("secret", secret)
        }
        if (!a.has(id)) a.put(id, JSONObject().put("id", id).put("secret", secret).put("grants", JSONObject()).put("pin", false))
        Prefs.put("dbpLinks", a.toString())
    }

    /** Perangkat itu memutus sambungan: lupakan semua catatannya. */
    @Synchronized
    fun forgetById(id: String) {
        val a = all()
        for (k in a.keys().asSequence().toList()) if (k == id || a.optJSONObject(k)?.optString("id") == id) a.remove(k)
        Prefs.put("dbpLinks", a.toString())
    }

    /** Sambungan ke perangkat dengan kode dbp ini (HP lain, atau laptop). */
    fun linkById(id: String): Link? {
        link(id)?.let { return it }
        val a = all()
        for (k in a.keys()) if (a.optJSONObject(k)?.optString("id") == id) return link(k)
        return null
    }

    /** 4.3.8: semua sambungan tersimpan (komputer dan HP). */
    fun links(): List<Link> = all().keys().asSequence().mapNotNull { link(it) }.distinctBy { it.id }.toList()

    /** 4.3.8: file yang antre di komputer itu untuk HP ini (null = tidak bisa ditanya / fitur belum ada). */
    fun waiting(base: String, l: Link): JSONObject? = try {
        val (c, j) = http("GET", "${base.trimEnd('/')}/dbp/1/waiting", null, l, timeout = 4000)
        if (c == 200) j else null
    } catch (e: Exception) { null }

    /** 4.3.8: "Terima sekarang": minta komputer itu mengirim antreannya saat ini juga. */
    fun waitingKick(base: String, l: Link): Boolean = try {
        http("POST", "${base.trimEnd('/')}/dbp/1/waiting/kick", JSONObject(), l, timeout = 4000).first == 200
    } catch (e: Exception) { false }

    /** Laptop aktif sudah tersambung: dengan PIN, atau dengan kode 4 angka. */
    fun hasLogin(): Boolean = link(Prefs.pcId) != null

    /** Laptop ini disambung dengan kode (tanpa PIN): semua lewat jalur baru. */
    fun codeOnly(pcId: String): Link? = link(pcId)?.takeIf { !it.viaPin }

    // ---------- HTTP ----------
    private fun http(method: String, url: String, body: JSONObject?, l: Link?, bearer: String? = null, timeout: Int = 8000): Pair<Int, JSONObject> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 5000
            c.readTimeout = timeout
            c.setRequestProperty("User-Agent", Net.UA)
            if (l != null) auth(c, l) else if (bearer != null) c.setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            return Pair(code, try { JSONObject(text) } catch (e: Exception) { JSONObject() })
        } finally {
            c.disconnect()
        }
    }

    // ---------- 4.2.10: bukti identitas sebelum rahasia dikirim ----------
    private val proven = java.util.concurrent.ConcurrentHashMap<String, Long>() // "host:port|id" -> waktu terbukti
    private val checking = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Bukti "saya tahu rahasia pasangan" tanpa mengirim rahasianya (HMAC-SHA256, sama dengan laptop). */
    fun proof(secret: String, nonce: String, responder: String, caller: String): String {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(secret.toByteArray(), "HmacSHA256"))
        return hex(mac.doFinal("dbp1|$nonce|$responder|$caller".toByteArray()))
    }

    private fun everProven(id: String) = Prefs.get("dbpProven").split(',').contains(id)
    private fun markProven(id: String) {
        if (!everProven(id)) Prefs.put("dbpProven", (Prefs.get("dbpProven").split(',').filter { it.isNotEmpty() } + id).joinToString(","))
    }

    /** Perangkat di [base] benar perangkat [l]? Info-nya bila ya, null bila tidak. Versi lama yang belum bisa
     *  membuktikan masih diterima, sampai sekali saja ia membuktikan diri. */
    fun verify(base: String, l: Link): JSONObject? {
        val nonce = hex(ByteArray(16).also { SecureRandom().nextBytes(it) })
        var c: HttpURLConnection? = null
        return try {
            c = URL("${base.trimEnd('/')}/dbp/1/info?nonce=$nonce").openConnection() as HttpURLConnection
            c.connectTimeout = 4000; c.readTimeout = 4000
            c.setRequestProperty("User-Agent", Net.UA)
            c.setRequestProperty("X-DBP-From", myId)
            if (c.responseCode != 200) return null
            val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            if (l.id.isNotEmpty() && j.optString("id") != l.id) return null
            val p = j.optString("proof")
            when {
                p.isEmpty() -> if (l.id.isNotEmpty() && everProven(l.id)) null else j
                MessageDigest.isEqual(p.toByteArray(), proof(l.secret, nonce, j.optString("id"), myId).toByteArray()) -> { markProven(j.optString("id")); j }
                else -> null
            }
        } catch (e: Exception) { null } finally { c?.disconnect() }
    }

    /** Siaran UDP membawa alamat/nama baru perangkat Tepercaya: cek di latar, paling sering sekali per menit. */
    fun confirmLater(id: String, base: String, then: (JSONObject) -> Unit) {
        val now = System.currentTimeMillis()
        if (now - (checking[id] ?: 0L) < 60_000) return
        checking[id] = now
        val l = linkById(id) ?: return
        Thread { verify(base, l)?.let(then) }.start()
    }

    fun auth(c: HttpURLConnection, l: Link) {
        // 4.2.10: rahasia hanya dikirim ke alamat yang sudah membuktikan diri (±5 menit)
        val u = c.url
        val hp = "${u.host}:${if (u.port < 0) u.defaultPort else u.port}"
        val key = "$hp|${l.id}"
        val t = proven[key]
        if (t == null || System.currentTimeMillis() - t > 300_000) {
            verify("${u.protocol}://$hp", l) ?: throw NetError(421, L.t("Perangkat di alamat ini tidak bisa membuktikan dirinya. Kiriman ditahan dulu."))
            proven[key] = System.currentTimeMillis()
        }
        c.setRequestProperty("X-DBP-From", myId)
        c.setRequestProperty("Authorization", "Bearer ${l.secret}")
    }

    private fun fail(code: Int, j: JSONObject, fallback: String): NetError {
        if (code == 401 && j.optString("error") == "not_paired") return NetError(401, L.t("Sambungan diputus komputer. Sambungkan lagi di tab Perangkat."))
        return NetError(code, j.optString("message").ifEmpty { j.optString("detail").ifEmpty { fallback } })
    }

    /** Laptop ini mengenal protokol 4? Mengembalikan info-nya (id, name, pc_id, ...) atau null. */
    fun info(base: String): JSONObject? = try {
        val r = http("GET", "$base/dbp/1/info", null, null, timeout = 4000)
        if (r.first == 200 && r.second.optInt("dbp") >= 1) r.second else null
    } catch (e: Exception) { null }

    class Pairing(val base: String, val pair: String, val code: String, val laptopId: String, val name: String, val pcId: String)

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    fun code(idA: String, idB: String, nonceA: String, nonceB: String): String {
        val (a, b) = listOf(idA, idB).sorted()
        val h = hex(MessageDigest.getInstance("SHA-256").digest((a + b + nonceA + nonceB).toByteArray()))
        return "%04d".format(h.substring(0, 8).toLong(16) % 10000)
    }

    fun pairStart(base: String): Pairing {
        val inf = info(base) ?: throw NetError(404, L.t("Komputer ini masih DropBridge versi lama. Perbarui dulu DropBridge di komputer."))
        val nonce = hex(ByteArray(16).also { SecureRandom().nextBytes(it) })
        val r = http("POST", "$base/dbp/1/pair/start", JSONObject().put("from", who()).put("nonce", nonce), null)
        if (r.first != 200) throw fail(r.first, r.second, L.f("Komputer menolak permintaan sambung ({}).", r.first))
        val id = r.second.optString("id")
        return Pairing(base, r.second.optString("pair"), code(myId, id, nonce, r.second.optString("nonce")), id,
            r.second.optString("name").ifEmpty { inf.optString("name") }, inf.optString("pc_id"))
    }

    /** Tunggu laptop menekan Sambung. true = tersambung; false = masih menunggu; galat = ditolak/habis. */
    fun pairConfirm(p: Pairing): Boolean {
        val r = http("POST", "${p.base}/dbp/1/pair/confirm", JSONObject().put("pair", p.pair), null, timeout = 35000)
        if (r.first == 200 && r.second.optString("status") == "accepted") {
            save(p.pcId.ifEmpty { p.laptopId }, p.laptopId, r.second.optString("secret"), r.second.optJSONObject("grants"), false)
            return true
        }
        if (r.first == 200) return false
        if (r.first == 403) throw NetError(403, L.f("{} menolak permintaan sambung.", p.name))
        throw fail(r.first, r.second, L.t("Waktu sambung habis. Coba lagi."))
    }

    /** Putus: beri tahu laptop (bila terjangkau), lalu hapus di HP. */
    fun unpair(base: String, pcId: String) {
        val l = link(pcId) ?: return
        try { http("DELETE", "$base/dbp/1/pair", null, l, timeout = 4000) } catch (e: Exception) { /* tetap putus di HP */ }
        forget(pcId)
    }

    // ---------- Penerjemah jalur lama → jalur baru (untuk laptop sambung-kode) ----------
    /** Mengubah URL /api/... lama ke /dbp/1/... Mengembalikan null bila fitur itu belum ada lewat sambungan kode. */
    fun mapUrl(url: String): String? {
        val q = url.indexOf("/api/")
        if (q < 0) return url
        val base = url.substring(0, q)
        val rest = url.substring(q)
        val path = rest.substringBefore('?')
        val query = rest.substringAfter('?', "")
        fun arg(k: String) = query.split('&').firstOrNull { it.startsWith("$k=") }?.substringAfter('=') ?: ""
        return when {
            path == "/api/info" -> url
            path == "/api/folders" -> "$base/dbp/1/folders"
            path == "/api/clips" -> "$base/dbp/1/clips"
            path == "/api/files" -> "$base/dbp/1/files?folder=${arg("folder")}"
            path.startsWith("/api/folders/") && path.endsWith("/zip") ->
                "$base/dbp/1/zip?folder=" + enc(URLDecoder.decode(path.removePrefix("/api/folders/").removeSuffix("/zip"), "UTF-8"))
            path.startsWith("/api/files/") && path.endsWith("/thumb") ->
                "$base/dbp/1/thumb?name=${path.removePrefix("/api/files/").removeSuffix("/thumb")}&folder=${arg("folder")}"
            path.startsWith("/api/files/") && !path.substring(11).contains('/') ->
                "$base/dbp/1/download?name=${path.substring(11)}&folder=${arg("folder")}"
            else -> null
        }
    }

    /** Permintaan JSON lama lewat jalur baru (dipanggil Net.request). */
    fun request(method: String, url: String, body: String?, l: Link, timeoutMs: Int): Pair<Int, String> {
        val path = url.substring(url.indexOf("/api/").coerceAtLeast(0)).substringBefore('?')
        val base = url.substringBefore("/api/")
        if (method == "POST" && path == "/api/folders") {
            val name = try { JSONObject(body ?: "{}").optString("name") } catch (e: Exception) { "" }
            val r = http("POST", "$base/dbp/1/folders", JSONObject().put("path", name), l, timeout = timeoutMs)
            return Pair(r.first, if (r.first == 200) JSONObject().put("name", r.second.optString("folder", name)).toString() else r.second.toString())
        }
        // 4.2.9: hapus / kembalikan Teks lewat jalur baru (dulu hanya lewat PIN)
        if (method == "DELETE" && path.startsWith("/api/clips/")) {
            val r = http("DELETE", "$base/dbp/1/clips/" + path.removePrefix("/api/clips/"), null, l, timeout = timeoutMs)
            return Pair(r.first, r.second.toString())
        }
        if (method == "POST" && path.startsWith("/api/clips/") && path.endsWith("/restore")) {
            val r = http("POST", "$base/dbp/1/clips/" + path.removePrefix("/api/clips/").removeSuffix("/restore") + "/restore", JSONObject(), l, timeout = timeoutMs)
            return Pair(r.first, r.second.toString())
        }
        if (method == "POST" && path == "/api/clips") {
            val text = try { JSONObject(body ?: "{}").optString("text") } catch (e: Exception) { "" }
            val r = http("POST", "$base/dbp/1/offer", JSONObject().put("from", who()).put("text", text), l, timeout = timeoutMs)
            return Pair(if (r.first == 202) 200 else r.first, r.second.toString())
        }
        val mapped = (if (method == "GET") mapUrl(url) else null)
            ?: return Pair(403, JSONObject().put("detail", "Fitur ini belum ada di komputer versi ini. Perbarui DropBridge di komputer.").toString())
        val r = http(method, mapped, null, l, timeout = timeoutMs)
        if (r.first == 401) return Pair(401, JSONObject().put("detail", fail(401, r.second, "").message).toString())
        return Pair(r.first, r.second.toString())
    }

    // ---------- Kirim file ----------
    private fun offer(base: String, l: Link?, files: JSONArray, folder: String?, item: Item?): JSONObject {
        val body = JSONObject().put("from", who()).put("files", files)
        if (folder != null) body.put("folder", folder)
        if (item != null && item.mode.isNotEmpty()) body.put("name_mode", "otomatis").put("seq", Queue.seqBase(item))
        val r = http("POST", "$base/dbp/1/offer", body, l, timeout = 15000)
        if (r.first !in 200..299) throw fail(r.first, r.second, L.f("Kiriman ditolak ({}).", r.first))
        var o = r.second
        val end = System.currentTimeMillis() + 130_000
        while (o.optString("status") == "pending" && System.currentTimeMillis() < end) {
            val s = http("GET", "$base/dbp/1/offer/${o.optString("offer")}", null, l, timeout = 35000)
            if (s.first !in 200..299) throw fail(s.first, s.second, L.t("Kiriman habis waktunya."))
            o = s.second.put("offer", o.optString("offer"))
        }
        when (o.optString("status")) {
            "accepted" -> return o
            "rejected" -> throw NetError(403, L.t("Kiriman ditolak."))
            else -> throw NetError(408, L.t("Tidak dijawab. Coba lagi."))
        }
    }

    /** Kirim satu file mentah; lanjut dari byte terakhir bila sebelumnya putus. */
    private fun put(base: String, l: Link?, oid: String, fid: String, f: File, onProgress: (Long) -> Unit): JSONObject {
        val total = f.length()
        var offset = try {
            http("GET", "$base/dbp/1/upload?offer=$oid&fid=${enc(fid)}", null, l, timeout = 6000).second.optLong("received", 0L)
        } catch (e: Exception) { 0L }
        var tries = 0
        while (true) {
            tries++
            if (offset < 0 || offset > total) offset = 0
            val c = URL("$base/dbp/1/upload?offer=$oid&fid=${enc(fid)}&offset=$offset").openConnection() as HttpURLConnection
            try {
                c.requestMethod = "PUT"
                c.setRequestProperty("User-Agent", Net.UA)
                if (l != null) auth(c, l)
                c.doOutput = true
                c.connectTimeout = 5000
                c.readTimeout = 60000
                c.setFixedLengthStreamingMode(total - offset)
                c.setRequestProperty("Content-Type", "application/octet-stream")
                onProgress(offset)
                java.io.RandomAccessFile(f, "r").use { raf ->
                    raf.seek(offset)
                    c.outputStream.use { out ->
                        val buf = ByteArray(64 * 1024)
                        var sent = offset
                        while (true) {
                            val n = raf.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            sent += n
                            onProgress(sent)
                        }
                    }
                }
                val code = c.responseCode
                val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                val j = try { JSONObject(text) } catch (e: Exception) { JSONObject() }
                if (code == 409 && j.has("received") && tries < 4) { offset = j.optLong("received"); continue }
                if (code !in 200..299) throw fail(code, j, L.f("Gagal ({})", code))
                if (!j.has("saved") && tries < 4) { offset = j.optLong("received", offset); continue }
                return j
            } finally {
                c.disconnect()
            }
        }
    }

    /** Antrean (Uploader) ke laptop sambung-kode. */
    fun upload(base: String, l: Link, item: Item, onProgress: (Long) -> Unit): Net.UploadResult {
        val f = File(item.path)
        val files = JSONArray().put(JSONObject().put("fid", item.id).put("name", item.name).put("size", f.length())
            .put("mtime", if (item.modified > 0) item.modified / 1000.0 else JSONObject.NULL))
        val o = offer(base, l, files, item.folder, item)
        val folder = o.optString("folder", item.folder)
        val skip = o.optJSONArray("skip")
        if (skip != null && (0 until skip.length()).any { skip.optString(it) == item.id }) return Net.UploadResult(folder, item.name, true)
        val j = put(base, l, o.optString("offer"), item.id, f, onProgress)
        return Net.UploadResult(j.optString("folder", folder), j.optString("saved", item.name), j.optBoolean("duplicate"))
    }

    /**
     * Kirim langsung (tanpa antrean) ke laptop yang belum dikenal: laptop itu ditanya Terima/Tolak,
     * file masuk folder "Masuk". onStep(teks) untuk status di layar.
     */
    fun sendUnknown(base: String, files: List<Pair<File, String>>, onStep: (String) -> Unit): Int = sendTo(base, null, "laptop", files, onStep)

    /** 4.2: kirim langsung ke perangkat mana pun (HP lain atau laptop); Tepercaya langsung diterima. */
    fun sendTo(base: String, l: Link?, name: String, files: List<Pair<File, String>>, onStep: (String) -> Unit): Int =
        sendEach(base, l, name, files, onStep) {}

    /** 4.2.8: sama dengan sendTo, plus onSent(i) setiap file ke-i selesai (untuk titipan dan sisa yang gagal). */
    fun sendEach(base: String, l: Link?, name: String, files: List<Pair<File, String>>, onStep: (String) -> Unit, onBytes: (Int, Long) -> Unit = { _, _ -> }, onSent: (Int) -> Unit): Int {
        val arr = JSONArray()
        files.forEachIndexed { i, (f, nm) -> arr.put(JSONObject().put("fid", "f${i + 1}").put("name", nm).put("size", f.length())) }
        onStep(if (l == null) L.f("Menunggu {} menekan Terima…", name) else L.f("Menghubungi {}…", name))
        val o = offer(base, l, arr, null, null)
        val skip = o.optJSONArray("skip")?.let { s -> (0 until s.length()).map { s.optString(it) }.toSet() } ?: emptySet()
        var n = 0
        files.forEachIndexed { i, (f, name) ->
            val fid = "f${i + 1}"
            if (fid in skip) { onSent(i); return@forEachIndexed }
            onStep(L.f("Mengirim {} dari {}: {}", i + 1, files.size, name))
            put(base, l, o.optString("offer"), fid, f) { b -> onBytes(i, b) }
            onSent(i)
            n++
        }
        return n
    }
}
