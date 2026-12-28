package com.dropbridge.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * 4.2.1: kirim langsung ke satu perangkat (HP lain atau laptop) lewat dbp/1. Layar transparan:
 * pilih file → kirim → tampilkan kemajuan → selesai. Dipakai tab Perangkat (ketuk baris) dan tab Kirim.
 * Tepercaya langsung masuk; belum dikenal ditanya Terima/Tolak di perangkat tujuan.
 */
class PeerSendActivity : Activity() {

    companion object {
        fun open(a: Activity, f: Net.Found) {
            a.startActivity(Intent(a, PeerSendActivity::class.java).putExtra("base", f.base).putExtra("id", f.id)
                .putExtra("name", f.host.ifEmpty { f.base.removePrefix("http://") }).putExtra("kind", f.kind))
        }

        /** 4.2.8: HP tepercaya yang tidak terjangkau: pilih file lalu ditawari titip (papan 43). */
        fun openOffline(a: Activity, id: String, name: String) {
            a.startActivity(Intent(a, PeerSendActivity::class.java).putExtra("id", id).putExtra("name", name)
                .putExtra("kind", "phone").putExtra("offline", true))
        }

        /** 4.3.3: kirim file yang sudah dipilih (kamera / menu Bagikan) ke HP tujuan; f = null → tidak terjangkau (titip). */
        fun sendNow(a: Activity, f: Net.Found?, id: String, name: String, uris: List<Uri>, shrink: Boolean) {
            val i = Intent(a, PeerSendActivity::class.java).putExtra("id", id).putExtra("name", name).putExtra("kind", f?.kind ?: "phone")
                .putParcelableArrayListExtra("uris", ArrayList(uris)).putExtra("shrink", shrink)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (f != null) i.putExtra("base", f.base) else i.putExtra("offline", true)
            if (uris.isNotEmpty()) i.clipData = android.content.ClipData.newRawUri("f", uris[0]).apply { for (u in uris.drop(1)) addItem(android.content.ClipData.Item(u)) }
            a.startActivity(i)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyTheme(this)
        Prefs.init(this)
        if (savedInstanceState != null) return
        @Suppress("DEPRECATION")
        val given: ArrayList<Uri>? = if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra("uris", Uri::class.java) else intent.getParcelableArrayListExtra("uris")
        if (!given.isNullOrEmpty()) { send(given); return }
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        @Suppress("DEPRECATION")
        try { startActivityForResult(i, 10) } catch (e: Exception) {
            Toast.makeText(this, L.t("Pemilih file tidak tersedia"), Toast.LENGTH_LONG).show(); finish()
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uris = ArrayList<Uri>()
        if (resultCode == RESULT_OK && data != null) {
            val clip = data.clipData
            if (clip != null) for (k in 0 until clip.itemCount) uris.add(clip.getItemAt(k).uri) else data.data?.let { uris.add(it) }
        }
        if (uris.isEmpty()) { finish(); return }
        send(uris)
    }

    // ---------- 4.3.5 (papan 78–80): lembar kirim bergaya DropBridge, ganti kotak AlertDialog lama ----------
    private lateinit var sheet: android.app.Dialog
    private lateinit var body: LinearLayout
    private val title by lazy { Ui.text(this, "", 19f, true) }
    private val sub by lazy { Ui.text(this, "", 12.5f, false, Ui.MUTED) }
    @Volatile private var stop = false
    @Volatile private var hidden = false
    @Volatile private var busy = false  // sedang menyiapkan/mengirim: tutup lembar = lanjut di latar
    private var dir: java.io.File? = null

    private fun mbText(b: Long): String = if (b < 1048576) L.f("{} KB", b / 1024) else String.format("%.1f MB", b / 1048576.0).replace('.', ',')

    /** Bar kemajuan sederhana (dua bagian berbobot). */
    private fun bar(p: Int, color: Int = Ui.FILL): View {
        val c: Context = this
        val l = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; background = Ui.rounded(c, Ui.LINE, 99); clipToOutline = true }
        val q = p.coerceIn(0, 100)
        if (q > 0) l.addView(View(c).apply { background = Ui.rounded(c, color, 99) }, LinearLayout.LayoutParams(0, Ui.MATCH, q.toFloat()))
        if (q < 100) l.addView(View(c), LinearLayout.LayoutParams(0, Ui.MATCH, (100 - q).toFloat()))
        return l
    }

    private fun row2(a: Pair<String, () -> Unit>, b: Pair<String, () -> Unit>, firstPrimary: Boolean): LinearLayout {
        val c: Context = this
        return LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(Ui.button(c, a.first, if (firstPrimary) Ui.Kind.PRIMARY else Ui.Kind.OUTLINE, 52) { a.second() }, Ui.lp(c, 0, Ui.WRAP, r = 6, weight = 1f))
            addView(Ui.button(c, b.first, Ui.Kind.OUTLINE, 52) { b.second() }, Ui.lp(c, 0, Ui.WRAP, l = 6, weight = 1f))
        }
    }

    private fun openSheet(name: String, offline: Boolean) {
        val c: Context = this
        val (d, box) = Ui.sheet(this, "")
        sheet = d
        // Judul bawaan Ui.sheet dipakai untuk "Tutup"; isi judul sendiri di bawahnya
        (box.getChildAt(1) as? LinearLayout)?.let { h -> (h.getChildAt(0) as? TextView)?.visibility = View.GONE; h.getChildAt(1)?.visibility = View.GONE; h.minimumHeight = 0 }
        val head = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val ib = android.widget.FrameLayout(c).apply { background = Ui.rounded(c, Ui.SOFT, 14) }
        ib.addView(IconView(c, if (intent.getStringExtra("kind") == "phone") Icon.PHONE else Icon.LAPTOP, Ui.ACCENT, 22, 2f),
            android.widget.FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
        head.addView(ib, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)).apply { rightMargin = Ui.dp(c, 12) })
        val tcol = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        tcol.addView(title); tcol.addView(sub)
        head.addView(tcol, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        box.addView(head, Ui.lp(c, b = 12))
        body = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        box.addView(body)
        title.text = if (offline) L.f("Titip untuk {}", name) else L.f("Kirim ke {}", name)
        sub.text = if (intent.getStringExtra("kind") == "phone") L.t("Masuk Galeri dan Download › DropBridge di HP itu") else L.t("Masuk folder Masuk di komputer itu")
        d.setCancelable(true)
        d.setOnDismissListener { if (busy && !stop) hidden = true; finishSoon() }
        d.show()
    }

    private var finished = false
    private fun finishSoon() { if (!finished) { finished = true; finish() } }

    /** Tampilan berjalan: judul kecil, %, bar, rincian, nama file. */
    private fun showRun(line: String, pct: Int, detail: String, file: String, note: String) {
        if (hidden || !::body.isInitialized) return
        val c: Context = this
        body.removeAllViews()
        val card = Ui.card(c, pad = 14)
        val top = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(Ui.text(c, line, 14f, true), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        if (pct >= 0) top.addView(Ui.text(c, "$pct%", 14f, true, Ui.ACCENT))
        card.addView(top, Ui.lp(c, b = 8))
        card.addView(bar(maxOf(pct, 0)), Ui.lp(c, Ui.MATCH, Ui.dp(c, 10), b = 8))
        if (detail.isNotEmpty()) card.addView(Ui.text(c, detail, 12.5f, false, Ui.MUTED))
        if (file.isNotEmpty()) card.addView(Ui.text(c, file, 13f, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }, Ui.lp(c, t = 8))
        body.addView(card, Ui.lp(c, b = 10))
        if (note.isNotEmpty()) body.addView(Ui.text(c, note, 12.5f, false, Ui.MUTED), Ui.lp(c, b = 12))
        body.addView(row2(L.t("Sembunyikan") to { sheet.dismiss() }, L.t("Batal") to { stop = true; sheet.dismiss() }, false))
    }

    private fun showDone(n: Int, name: String, bytes: Long, secs: Long) {
        busy = false
        val app = applicationContext
        if (hidden) { Toast.makeText(app, L.f("✓ {} file terkirim ke {}", n, name), Toast.LENGTH_LONG).show(); return }
        val c: Context = this
        title.text = L.t("Terkirim")
        body.removeAllViews()
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(Ui.text(c, "✓", 36f, true, Ui.OK).apply { gravity = Gravity.CENTER; background = Ui.rounded(c, Ui.SOFT, 99) },
            LinearLayout.LayoutParams(Ui.dp(c, 72), Ui.dp(c, 72)).apply { bottomMargin = Ui.dp(c, 8) })
        col.addView(Ui.text(c, L.f("{} file terkirim ke {}", n, name), 18f, true).apply { gravity = Gravity.CENTER })
        col.addView(Ui.text(c, mbText(bytes) + " · " + L.f("{} dtk", maxOf(secs, 1)), 13f, false, Ui.MUTED).apply { gravity = Gravity.CENTER })
        body.addView(col, Ui.lp(c, b = 12))
        body.addView(Ui.text(c, sub.text.toString(), 12.5f, false, Ui.MUTED).apply { gravity = Gravity.CENTER }, Ui.lp(c, b = 14))
        sub.text = ""
        body.addView(row2(L.t("Selesai") to { sheet.dismiss() }, L.t("Kirim lagi") to { again() }, true))
    }

    /** Buka lagi pemilih file untuk tujuan yang sama. */
    private fun again() {
        val i = Intent(this, PeerSendActivity::class.java)
        for (k in listOf("base", "id", "name", "kind")) intent.getStringExtra(k)?.let { i.putExtra(k, it) }
        startActivity(i)
        sheet.dismiss()
    }

    private fun showFail(msg: String, name: String, sent: Int, left: List<Pair<java.io.File, String>>, total: Int, canTitip: Boolean, base: String, link: Peer.Link?) {
        val app = applicationContext
        val id = intent.getStringExtra("id") ?: ""
        busy = false
        if (hidden) {
            // Lembar sudah disembunyikan: HP tepercaya → sisa langsung dititipkan; lainnya cukup pesan
            if (canTitip && left.isNotEmpty()) { val k = Titip.add(app, id, left); Toast.makeText(app, L.f("{} tidak terjangkau. {} file dititipkan.", name, k), Toast.LENGTH_LONG).show() }
            else Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
            cleanup()
            return
        }
        val c: Context = this
        title.text = msg
        sub.text = if (total > 0 && sent > 0) L.f("Terputus di file {} dari {}", sent + 1, total) else if (total > 0) L.t("Belum ada file yang terkirim.") else ""
        body.removeAllViews()
        val card = Ui.card(c, pad = 14)
        if (total > 0) {
            card.addView(bar(sent * 100 / total, Ui.DANGER), Ui.lp(c, Ui.MATCH, Ui.dp(c, 10), b = 8))
            card.addView(Ui.text(c, L.f("{} terkirim ✓ · {} belum", sent, left.size), 14f, true))
        }
        if (!canTitip && msg == L.f("{} tidak terjangkau", name)) card.addView(Ui.text(c, L.t("Pastikan DropBridge jalan di perangkat itu dan satu Wi-Fi dengan HP ini."), 12.5f, false, Ui.MUTED), Ui.lp(c, t = 6))
        if (canTitip) card.addView(Ui.text(c, L.t("HP itu keluar dari Wi-Fi, layarnya mati lama, atau aplikasinya ditutup (mode Saat dibuka)."), 12.5f, false, Ui.MUTED), Ui.lp(c, t = 6))
        body.addView(card, Ui.lp(c, b = 12))
        if (left.isNotEmpty() && base.isNotEmpty()) body.addView(Ui.button(c, L.f("Coba lagi ({} file)", left.size), Ui.Kind.PRIMARY, 52) {
            sub.text = if (intent.getStringExtra("kind") == "phone") L.t("Masuk Galeri dan Download › DropBridge di HP itu") else ""
            title.text = L.f("Kirim ke {}", name)
            busy = true
            run(base, link, name, left, sent, total)
        }, Ui.lp(c, b = 8))
        if (canTitip && left.isNotEmpty()) {
            body.addView(Ui.button(c, L.f("Titipkan {} file", left.size), if (base.isEmpty()) Ui.Kind.PRIMARY else Ui.Kind.OUTLINE, 52) {
                val k = Titip.add(app, id, left)
                Toast.makeText(app, L.f("{} file dititipkan untuk {}", k, name), Toast.LENGTH_LONG).show()
                sheet.dismiss()
            }, Ui.lp(c, b = 8))
            body.addView(Ui.text(c, L.f("Titip = dikirim otomatis saat {} terlihat lagi di Wi-Fi yang sama. Yang sudah sampai tidak dikirim ulang.", name), 12.5f, false, Ui.MUTED))
        } else body.addView(Ui.button(c, L.t("Tutup"), Ui.Kind.OUTLINE, 52) { sheet.dismiss() })
    }

    private fun send(uris: List<Uri>) {
        val base = intent.getStringExtra("base") ?: ""
        val id = intent.getStringExtra("id") ?: ""
        val name = intent.getStringExtra("name") ?: L.t("perangkat")
        val offline = intent.getBooleanExtra("offline", false)
        val shrink = intent.getBooleanExtra("shrink", false)
        val link = if (id.isNotEmpty()) Peer.linkById(id) else null
        if (offline && link == null) { finish(); return }
        busy = true
        openSheet(name, offline)
        val n = uris.size
        showRun(L.f("Menyiapkan {} dari {} file…", 0, n), 0, "", "", L.t("Foto disalin dulu. Jangan tutup lembar ini sampai selesai menyiapkan."))
        Thread {
            val d = java.io.File(cacheDir, "kirim-sekali-" + System.currentTimeMillis()).apply { mkdirs() }
            dir = d
            val files = ArrayList<Pair<java.io.File, String>>()
            val bad = ArrayList<String>()
            for ((i, u) in uris.withIndex()) {
                if (stop) break
                var nm = "file"
                try {
                    contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                        if (cur.moveToFirst() && !cur.isNull(0)) nm = cur.getString(0)
                    }
                } catch (e: Exception) { /* pakai nama awal */ }
                val dst = java.io.File(d, "$i")
                var ok = false
                for (t in 0..1) {  // 4.3.6: coba sekali lagi; catat alasan bila tetap gagal
                    var fnf = false
                    ok = try { contentResolver.openInputStream(u)?.use { ins -> dst.outputStream().use { ins.copyTo(it) } } != null } catch (e: Throwable) { fnf = e is java.io.FileNotFoundException; if (t == 1 || fnf) bad.add(nm + " — " + e.javaClass.simpleName); false }
                    if (ok || fnf) break
                    Thread.sleep(300)
                }
                if (ok) files.add(dst to nm)
                runOnUiThread { showRun(L.f("Menyiapkan {} dari {} file…", i + 1, n), (i + 1) * 100 / n, "", nm, L.t("Foto disalin dulu. Jangan tutup lembar ini sampai selesai menyiapkan.")) }
            }
            // 4.3.7: kecilkan SESUDAH semua tersalin (Galeri Xiaomi cepat menghapus salinan sementaranya). 4.3.3: berlaku juga ke HP.
            if (shrink && !stop) for ((k, p) in files.withIndex()) {
                if (stop) break
                val (dst, nm) = p
                if (ImageShrink.isImageName(nm) && dst.length() > ImageShrink.MAX_BYTES && ImageShrink.shrink(dst)) files[k] = dst to ImageShrink.jpgName(nm)
                runOnUiThread { showRun(L.f("Mengecilkan foto {}/{}…", k + 1, files.size), (k + 1) * 100 / files.size, "", nm, L.t("Foto disalin dulu. Jangan tutup lembar ini sampai selesai menyiapkan.")) }
            }
            if (stop) { busy = false; runOnUiThread { cleanup() }; return@Thread }
            if (bad.isNotEmpty()) {
                Diag.note("Kirim ke $name: ${bad.size} dari $n file gagal dibaca. Contoh: ${bad[0]}")
                runOnUiThread { Toast.makeText(applicationContext, L.f("{} dari {} file gagal dibaca dan tidak ikut dikirim.", bad.size, n) + if (bad.any { it.endsWith("FileNotFoundException") }) " " + L.t("Galeri sudah menghapus file sementaranya. Bagikan lagi dari Galeri.") else "", Toast.LENGTH_LONG).show() }
            }
            val canTitip = link != null && intent.getStringExtra("kind") == "phone"
            when {
                files.isEmpty() -> runOnUiThread { showFail(L.t("File tidak bisa dibaca."), name, 0, emptyList(), 0, false, base, link) }
                offline || base.isEmpty() -> runOnUiThread { showFail(L.f("{} tidak terjangkau", name), name, 0, files, files.size, canTitip, "", link) }
                else -> run(base, link, name, files, 0, files.size)
            }
        }.start()
    }

    /** Kirim [files] (sisa); [before] = jumlah yang sudah sampai sebelumnya. */
    private fun run(base: String, link: Peer.Link?, name: String, files: List<Pair<java.io.File, String>>, before: Int, total: Int) {
        val canTitip = link != null && intent.getStringExtra("kind") == "phone"
        val all = files.sumOf { it.first.length() }
        var t0 = 0L  // mulai saat byte pertama (bukan saat menunggu Terima)
        Thread {
            val done = java.util.Collections.synchronizedSet(HashSet<Int>())
            var prevBytes = 0L
            var lastUi = 0L
            try {
                val k = Peer.sendEach(base, link, name, files, { t -> runOnUiThread { showRun(t, -1, "", "", "") } }, { i, b ->
                    if (stop) throw java.io.IOException("stop")
                    val now = System.currentTimeMillis()
                    if (t0 == 0L) t0 = now
                    if (now - lastUi < 250) return@sendEach
                    lastUi = now
                    val sentB = prevBytes + b
                    val secs = (now - t0) / 1000.0
                    val speed = if (secs > 0.5) sentB / secs else 0.0
                    val rest = if (speed > 0) ((all - sentB) / speed).toLong() else -1
                    val detail = mbText(sentB) + " / " + mbText(all) + (if (speed > 0) " · " + mbText(speed.toLong()) + L.t("/dtk") else "") + (if (rest >= 0) L.f(" · sisa ± {} dtk", rest) else "")
                    val f = files[i]
                    runOnUiThread {
                        showRun(L.f("File {} dari {}", before + i + 1, total), if (all > 0) (sentB * 100 / all).toInt() else 0, detail,
                            f.second + " · " + mbText(f.first.length()),
                            if (before + done.size > 0) L.f("{} file sudah sampai ✓. Boleh disembunyikan: pengiriman tetap jalan, nanti muncul pesan saat selesai.", before + done.size)
                            else L.t("Boleh disembunyikan: pengiriman tetap jalan, nanti muncul pesan saat selesai."))
                    }
                }) { i -> done.add(i); prevBytes += files[i].first.length() }
                runOnUiThread { showDone(before + done.size, name, all, (if (t0 == 0L) 0 else (System.currentTimeMillis() - t0) / 1000)); cleanup() }
            } catch (e: Exception) {
                if (stop) { runOnUiThread { busy = false; Toast.makeText(applicationContext, L.t("Pengiriman dibatalkan."), Toast.LENGTH_SHORT).show(); cleanup() }; return@Thread }
                val left = files.filterIndexed { i, _ -> i !in done }
                val net = e is java.net.SocketException || e is java.net.SocketTimeoutException || e is java.net.UnknownHostException ||
                    (e.message ?: "").let { it.contains("failed to connect", true) || it.contains("timeout", true) || it.contains("unexpected end", true) }
                val msg = if (canTitip || net) L.f("{} tidak terjangkau", name) else (L.tn(e.message) ?: L.t("Gagal mengirim."))
                runOnUiThread { showFail(msg, name, before + done.size, left, total, canTitip, base, link) }
            }
        }.start()
    }

    private fun cleanup() { dir?.deleteRecursively() }

    override fun onDestroy() {
        super.onDestroy()
        // Berkas sementara dihapus bila tidak sedang dikirim di latar (hidden) dan tidak dititipkan (Titip memindahkannya)
        if (!busy) cleanup()
    }
}
