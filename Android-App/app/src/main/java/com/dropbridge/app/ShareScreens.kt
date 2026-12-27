package com.dropbridge.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.util.Linkify
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

/** Potongan tampilan bersama layar Bagikan ke sekitar (papan 61–64). */
object ShareUi {
    fun cap(c: Context, t: String): TextView = Ui.caption(c, t).apply { setPadding(Ui.dp(c, 6), Ui.dp(c, 4), 0, Ui.dp(c, 6)) }

    fun clock(sec: Long): String = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%02d:%02d".format(sec / 60, sec % 60)

    fun leftText(sec: Long?): String = when {
        sec == null -> L.t("sampai dihentikan")
        sec < 60 -> L.t("sisa <1 mnt")
        else -> L.f("sisa {} mnt", (sec + 59) / 60)
    }

    fun what(files: Int, texts: Int): String = listOfNotNull(if (files > 0) L.f("{} file", files) else null,
        if (texts > 0) L.f("{} teks", texts) else null).joinToString(" + ").ifEmpty { L.t("kosong") }

    /** Tombol kecil di kanan baris. */
    fun mini(c: Context, label: String, primary: Boolean = true, click: () -> Unit): TextView =
        Ui.text(c, label, 13f, true, if (primary) Ui.ON_FILL else Ui.ACCENT).apply {
            gravity = Gravity.CENTER; minimumHeight = Ui.dp(c, 36); minWidth = Ui.dp(c, 56)
            setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), 0)
            background = if (primary) Ui.ripple(c, Ui.FILL, 10) else Ui.ripple(c, Ui.SOFT, 10)
            isClickable = true; isFocusable = true
            setOnClickListener { click() }
        }

    fun icon(c: Context, kind: Int, fill: Int, fg: Int, size: Int = 40): FrameLayout = FrameLayout(c).apply {
        background = Ui.rounded(c, fill, 12)
        addView(IconView(c, kind, fg, 20, 2f), FrameLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(Ui.dp(c, size), Ui.dp(c, size)).apply { rightMargin = Ui.dp(c, 12) }
    }

    /** Baris: ikon + judul + keterangan + isi kanan. */
    fun row(c: Context, kind: Int, title: String, sub: String, right: View? = null, click: (() -> Unit)? = null): LinearLayout {
        val r = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(c, 60); setPadding(Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8))
            if (click != null) { isClickable = true; isFocusable = true; background = Ui.ripple(c, Ui.CARD, 0); setOnClickListener { click() } }
            contentDescription = "$title. $sub"
        }
        r.addView(icon(c, kind, Ui.FIELD, Ui.ACCENT))
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(Ui.text(c, title, 15f, true).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
        if (sub.isNotEmpty()) col.addView(Ui.text(c, sub, 13f, false, Ui.MUTED).apply { maxLines = 2 })
        r.addView(col, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        if (right != null) r.addView(right, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.dp(c, 8) })
        return r
    }

    fun group(c: Context, rows: List<View>): LinearLayout {
        val g = Ui.group(c, emptyList())
        rows.forEachIndexed { i, v -> if (i > 0) g.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1))); g.addView(v) }
        return g
    }

    fun note(c: Context, t: String): TextView = Ui.text(c, t, 12f, false, Ui.MUTED).apply { setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), 0) }

    fun kindIcon(name: String): Int = when {
        FileSaver.mimeOf(name).startsWith("image/") -> Icon.IMAGE
        else -> Icon.FILE
    }

    fun copy(c: Context, t: String) {
        (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("DropBridge", t))
        Toast.makeText(c, L.t("Teks disalin"), Toast.LENGTH_SHORT).show()
    }

    /** Kartu teks: isi tampil langsung (tautan bisa diketuk) + Salin. */
    fun textCard(c: Context, body: String, sub: String): LinearLayout {
        val card = Ui.card(c, pad = 14)
        val head = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(icon(c, Icon.TEXT, Ui.FIELD, Ui.ACCENT, 32))
        head.addView(Ui.text(c, L.t("Teks"), 14f, true), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        head.addView(mini(c, L.t("Salin")) { copy(c, body) })
        card.addView(head)
        card.addView(Ui.text(c, "", 14f, false).apply {
            background = Ui.rounded(c, Ui.FIELD, 10); setPadding(Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10))
            autoLinkMask = Linkify.WEB_URLS; setLinkTextColor(Ui.ACCENT); setTextIsSelectable(true)
            setLineSpacing(0f, 1.15f); setText(body.take(4000))
        }, Ui.lp(c, t = 8))
        if (sub.isNotEmpty()) card.addView(Ui.text(c, sub, 12f, false, Ui.MUTED), Ui.lp(c, t = 6))
        return card
    }
}

/**
 * 4.3 HP sebagai pembagi (papan 61–62). Dibuka dari Kirim › Bagikan ke sekitar, Terima, notifikasi,
 * atau dari menu Bagikan Android ("Bagikan ke sekitar").
 */
class ShareNearActivity : Activity() {
    private var builtDark = false
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var scr: Screen
    private var sig = ""
    private var pickMode = "trusted"
    private var pickMin = 10
    private var timer: TextView? = null
    private var busy = 0

    private val ticker = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        RecvService.ensure(this)
        pickMode = Prefs.get("shareMode").ifEmpty { "trusted" }
        pickMin = Prefs.get("shareMin").toIntOrNull() ?: 10
        scr = Ui.screen(this, L.t("Bagikan ke sekitar"), null)
        builtDark = Ui.dark
        if (savedInstanceState == null) incoming(intent)
        refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incoming(intent)
    }

    @Suppress("DEPRECATION")
    private fun incoming(i: Intent?) {
        i ?: return
        val uris = ArrayList<Uri>()
        when (i.action) {
            Intent.ACTION_SEND -> {
                val u: Uri? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)
                if (u != null) uris.add(u) else i.getStringExtra(Intent.EXTRA_TEXT)?.let { t -> Share.addText(t)?.let { toast(it) } }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val l: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                l?.let { uris.addAll(it) }
            }
        }
        if (uris.isNotEmpty()) addAll(uris, copy = true)
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    /** Tambah file di latar (salinan dari menu Bagikan bisa lama untuk file besar). */
    private fun addAll(uris: List<Uri>, copy: Boolean) {
        busy += uris.size
        sig = ""
        val app = applicationContext
        Thread {
            var err: String? = null
            for (u in uris) {
                val e = if (copy) Share.addCopy(app, u) else Share.addUri(app, u)
                if (e != null) err = e
                handler.post { busy--; sig = "" }
            }
            err?.let { m -> handler.post { toast(m) } }
        }.start()
    }

    @Suppress("DEPRECATION")
    private fun pickFiles() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"; putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try { startActivityForResult(i, 31) } catch (e: Exception) { toast(L.t("Pemilih file tidak tersedia")) }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 31 || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) for (k in 0 until clip.itemCount) uris.add(clip.getItemAt(k).uri) else data.data?.let { uris.add(it) }
        if (uris.isNotEmpty()) addAll(uris, copy = false)
    }

    private fun askText() {
        val c: Context = this
        val (d, box) = Ui.sheet(this, L.t("Tambah teks"))
        val e = Ui.input(c, L.t("Mis. sandi Wi-Fi tamu, alamat, tautan rapat"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).apply {
            minLines = 4; maxLines = 10; gravity = Gravity.TOP or Gravity.START
        }
        box.addView(e, Ui.lp(c, t = 4))
        box.addView(Ui.text(c, L.t("Teks tampil langsung di perangkat lain dan bisa disalin."), 12f, false, Ui.MUTED), Ui.lp(c, t = 6))
        box.addView(Ui.button(c, L.t("Tambahkan"), Ui.Kind.PRIMARY, 52) {
            val err = Share.addText(e.text.toString())
            if (err != null) toast(err) else { d.dismiss(); sig = ""; refresh() }
        }, Ui.lp(c, t = 12))
        d.show()
        e.requestFocus()
    }

    private fun showQr() {
        val url = Share.guestUrl() ?: run { toast(L.t("Belum ada Wi-Fi")); return }
        val c: Context = this
        val (d, box) = Ui.sheet(this, L.t("Teman tanpa aplikasi"))
        box.addView(Ui.text(c, L.t("Minta teman scan QR ini dengan kamera HP-nya (iPhone juga bisa), di Wi-Fi yang sama."), 14f, false, Ui.MUTED))
        val qr = QrView(c, 220).apply { matrix = QrCode.encode(url) }
        box.addView(qr, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = Ui.dp(c, 14) })
        box.addView(Ui.mono(Ui.text(c, url, 13f, true)).apply { gravity = Gravity.CENTER; setTextIsSelectable(true) }, Ui.lp(c, t = 10))
        if (Share.mode == "code") box.addView(Ui.text(c, L.f("Kode {} sudah ikut di QR. Yang mengetik alamat sendiri perlu memasukkan kode.", Share.code), 12f, false, Ui.MUTED).apply { gravity = Gravity.CENTER }, Ui.lp(c, t = 6))
        d.show()
    }

    // ---------- Tampilan ----------
    private fun refresh() {
        val left = Share.left()
        timer?.text = if (left == null) "∞" else ShareUi.clock(left)
        val s = "${Share.active}|${Share.list().joinToString { it.id + ":" + it.taken }}|${Share.takerList().joinToString { it.key + it.got.size + it.listed }}|" +
            "${Share.ends}|${Share.code}|$busy|$pickMode|$pickMin|${Ui.dark}"
        if (s == sig) return
        sig = s
        scr.content.removeAllViews()
        timer = null
        if (Share.active) active() else draft()
    }

    private fun itemRows(c: Context, removable: Boolean): List<View> {
        val rows = ArrayList<View>()
        val all = Share.list()
        val photos = all.filter { it.photo }
        // Foto lebih dari 3: satu baris "12 foto" (papan 61)
        val grouped = photos.size > 3
        if (grouped) rows.add(ShareUi.row(c, Icon.IMAGE, L.f("{} foto", photos.size), Xfer.size(photos.sumOf { it.size }) +
            (if (Share.active) photos.sumOf { it.taken }.takeIf { it > 0 }?.let { " · " + L.f("diambil {}×", it) } ?: "" else ""),
            if (removable) ShareUi.mini(c, "✕", false) { photos.forEach { Share.remove(it.id) }; sig = "" } else null))
        for (it in all) {
            if (grouped && it.photo) continue
            val sub = if (it.kind == "text") "\u201c" + it.text.replace('\n', ' ').take(40) + "\u201d · " + L.f("{} baris", it.text.lines().size)
                else Xfer.size(it.size) + (if (Share.active && it.taken > 0) " · " + L.f("diambil {}×", it.taken) else "")
            rows.add(ShareUi.row(c, if (it.kind == "text") Icon.TEXT else ShareUi.kindIcon(it.name), if (it.kind == "text") L.f("Teks: {}", it.name) else it.name, sub,
                if (removable) ShareUi.mini(c, "✕", false) { Share.remove(it.id); sig = "" } else null))
        }
        if (busy > 0) rows.add(ShareUi.row(c, Icon.CLOCK, L.t("Menyiapkan file…"), L.f("{} lagi", busy)))
        return rows
    }

    private fun addLinks(c: Context): LinearLayout {
        val l = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; setPadding(Ui.dp(c, 6), 0, 0, 0) }
        for ((t, f) in listOf(L.t("+ Tambah file") to { pickFiles() }, L.t("+ Tambah teks") to { askText() })) {
            l.addView(Ui.text(c, t, 15f, true, Ui.ACCENT).apply {
                minimumHeight = Ui.dp(c, 44); gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(c, 4), 0, Ui.dp(c, 18), 0)
                isClickable = true; isFocusable = true; setOnClickListener { f() }
            })
        }
        return l
    }

    private fun radio(c: Context, key: String, title: String, sub: String, warn: String = ""): LinearLayout {
        val on = pickMode == key
        val r = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP
            setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12))
            isClickable = true; isFocusable = true; background = Ui.ripple(c, Ui.CARD, 0)
            contentDescription = "$title. $sub" + if (on) L.t(", dipilih") else ""
            setOnClickListener { pickMode = key; Prefs.put("shareMode", key); refresh() }
        }
        val dot = FrameLayout(c).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(Ui.dp(c, 2), if (on) Ui.ACCENT else Ui.HINT) }
            if (on) addView(View(c).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Ui.ACCENT) } },
                FrameLayout.LayoutParams(Ui.dp(c, 10), Ui.dp(c, 10), Gravity.CENTER))
        }
        r.addView(dot, LinearLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20)).apply { rightMargin = Ui.dp(c, 12); topMargin = Ui.dp(c, 1) })
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(Ui.text(c, title, 15f, true))
        col.addView(Ui.text(c, sub, 13f, false, Ui.MUTED))
        if (warn.isNotEmpty()) col.addView(Ui.text(c, warn, 12f, true, Ui.WARN_TX))
        r.addView(col, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        return r
    }

    private fun draft() {
        val c: Context = this
        val col = scr.content
        val rows = itemRows(c, true)
        val list = Ui.group(c, emptyList())
        if (rows.isEmpty()) list.addView(DevRow.empty(c, L.t("Pilih file dan/atau tulis teks yang mau diambil sendiri oleh perangkat di sekitar.")))
        rows.forEachIndexed { i, v -> if (i > 0) list.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1))); list.addView(v) }
        list.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1)))
        list.addView(addLinks(c))
        col.addView(list, Ui.lp(c, b = 14))

        col.addView(ShareUi.cap(c, L.t("Siapa yang boleh mengambil")))
        col.addView(ShareUi.group(c, listOf(
            radio(c, "trusted", L.t("Perangkat tepercaya saja"), L.t("Yang sudah tersambung dengan HP ini (bawaan, paling aman)")),
            radio(c, "all", L.t("Semua yang ada di Wi-Fi ini"), L.t("Siapa pun dengan DropBridge di jaringan ini"), L.t("Di Wi-Fi kantor/umum, orang lain ikut melihat")),
            radio(c, "code", L.t("Dengan kode"), L.t("Hanya yang memasukkan kode 4 angka · umumkan lisan, mis. di rapat")))), Ui.lp(c, b = 14))

        col.addView(ShareUi.cap(c, L.t("Selama")))
        val seg = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; background = Ui.rounded(c, Ui.FIELD, 12)
            setPadding(Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3))
        }
        for ((m, label) in listOf(10 to L.t("10 mnt"), 30 to L.t("30 mnt"), 60 to L.t("1 jam"), 0 to L.t("Sampai dihentikan"))) {
            val on = pickMin == m
            seg.addView(Ui.text(c, label, 13f, true, if (on) Color.WHITE else Ui.MUTED).apply {
                gravity = Gravity.CENTER; minimumHeight = Ui.dp(c, 40); setPadding(Ui.dp(c, 4), 0, Ui.dp(c, 4), 0)
                isClickable = true; isFocusable = true; maxLines = 2
                contentDescription = label + if (on) L.t(", dipilih") else ""
                background = if (on) Ui.rounded(c, Ui.ACCENT, 9) else null
                setOnClickListener { pickMin = m; Prefs.put("shareMin", m.toString()); refresh() }
            }, LinearLayout.LayoutParams(0, Ui.WRAP, if (m == 0) 1.6f else 1f))
        }
        col.addView(seg, Ui.lp(c, b = 12))
        col.addView(ShareUi.note(c, L.t("File tetap di HP ini, tidak dikirim ke siapa pun. Orang lain mengambil sendiri bila mau. HP ini harus tetap di Wi-Fi selama berbagi.")), Ui.lp(c, b = 14))
        val go = Ui.iconButton(c, Icon.BROADCAST, L.t("Mulai bagikan"), Ui.Kind.PRIMARY, 56) {
            if (busy > 0) { toast(L.t("Tunggu, file masih disiapkan.")); return@iconButton }
            Share.start(this, pickMode, pickMin)?.let { toast(it) }
            sig = ""; refresh()
        }
        go.alpha = if (Share.isEmpty()) 0.5f else 1f
        col.addView(go, Ui.lp(c, b = 20))
    }

    private fun active() {
        val c: Context = this
        val col = scr.content
        val hero = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; background = Ui.rounded(c, Ui.FILL, 20)
            setPadding(Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16))
        }
        val top = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(Ui.text(c, L.t("Sedang dibagikan"), 17f, true, Ui.ON_FILL), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        val t = Ui.text(c, "", 22f, true, Ui.ON_FILL).apply { fontFeatureSettings = "tnum" }
        timer = t
        top.addView(t)
        hero.addView(top)
        hero.addView(Ui.text(c, Share.modeLabel() + " · " + ShareUi.what(Share.files().size, Share.texts().size) + (if (Share.total() > 0) " · " + Xfer.size(Share.total()) else ""), 13f, false, Ui.ON_FILL).apply { alpha = 0.9f }, Ui.lp(c, t = 4))
        if (Share.mode == "code") {
            val kb = LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = Ui.rounded(c, Color.argb(46, 255, 255, 255), 12); setPadding(Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8))
            }
            kb.addView(Ui.text(c, L.t("KODE"), 12f, true, Ui.ON_FILL).apply { alpha = 0.85f }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            kb.addView(Ui.mono(Ui.text(c, Share.code.toCharArray().joinToString(" "), 24f, true, Ui.ON_FILL)))
            hero.addView(kb, Ui.lp(c, t = 10))
        }
        val btns = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        if (Share.ends > 0) btns.addView(Ui.text(c, L.t("+10 mnt"), 14f, true, Ui.ON_FILL).apply {
            gravity = Gravity.CENTER; background = Ui.ripple(c, Color.argb(46, 255, 255, 255), 12); isClickable = true; isFocusable = true
            setOnClickListener { Share.extend(10); refresh() }
        }, LinearLayout.LayoutParams(0, Ui.dp(c, 44), 1f).apply { rightMargin = Ui.dp(c, 8) })
        btns.addView(Ui.text(c, L.t("Hentikan"), 14f, true, Ui.DANGER).apply {
            gravity = Gravity.CENTER; background = Ui.ripple(c, Color.WHITE, 12); isClickable = true; isFocusable = true
            setOnClickListener { Share.stop(this@ShareNearActivity); finish() }
        }, LinearLayout.LayoutParams(0, Ui.dp(c, 44), 1f))
        hero.addView(btns, Ui.lp(c, t = 12))
        col.addView(hero, Ui.lp(c, b = 14))

        val takers = Share.takerList()
        val nfile = Share.files().size
        col.addView(ShareUi.cap(c, L.t("Yang mengambil") + if (takers.isNotEmpty()) " · ${takers.size}" else ""))
        if (takers.isEmpty()) col.addView(Ui.group(c, listOf(DevRow.empty(c, L.t("Belum ada. Perangkat di sekitar melihat ini di tab Terima.")))), Ui.lp(c, b = 14))
        else col.addView(ShareUi.group(c, takers.map { k ->
            val n = k.got.size
            val sub = when {
                n == 0 -> L.t("Melihat daftar")
                n >= nfile -> L.f("Semua ({} file) · selesai", nfile)
                else -> L.f("{} dari {} file", n, nfile)
            }
            ShareUi.row(c, when (k.kind) { "laptop" -> Icon.PC; "browser" -> Icon.GLOBE; else -> Icon.PHONE }, k.name, sub,
                if (n > 0 && n >= nfile) Ui.text(c, "✓", 16f, true, Ui.OK) else null)
        }), Ui.lp(c, b = 14))

        col.addView(ShareUi.cap(c, L.t("Dibagikan")))
        val list = ShareUi.group(c, itemRows(c, false))
        list.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1)))
        list.addView(addLinks(c))
        col.addView(list, Ui.lp(c, b = 14))
        col.addView(ShareUi.group(c, listOf(ShareUi.row(c, Icon.QR, L.t("Teman tanpa aplikasi?"), L.t("Tunjukkan QR · bisa juga iPhone"), null) { showQr() })), Ui.lp(c, b = 10))
        col.addView(ShareUi.note(c, L.t("Waktu habis = berhenti dibagikan. File asli di HP ini tidak dihapus.")), Ui.lp(c, b = 20))
    }

    override fun onResume() {
        super.onResume()
        if (Ui.themeStale(this, builtDark)) { recreate(); return }
        sig = ""
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }
}

/** Kotak persegi (tinggi = lebar) untuk kisi gambar kecil. */
class SquareBox(c: Context) : FrameLayout(c) {
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, w)
}

/** 4.3 HP mengambil dari perangkat lain yang sedang membagikan (papan 64). */
class ShareViewActivity : Activity() {
    private var builtDark = false
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var scr: Screen
    private var id = ""
    private var data: JSONObject? = null
    private var state = "load" // load | ok | code | msg
    private var msg = ""
    private var codeErr = ""
    private var sig = ""
    private var lastLoad = 0L
    private var loading = false

    private val ticker = object : Runnable {
        override fun run() {
            if (state == "ok" && System.currentTimeMillis() - lastLoad > 10_000) load()
            render(); handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        id = intent.getStringExtra("id") ?: ""
        scr = Ui.screen(this, L.t("Dibagikan"), null)
        builtDark = Ui.dark
        load()
    }

    private fun near(): Recv.Near? = Recv.near[id]

    private fun load() {
        val n = near() ?: run { state = "msg"; msg = L.t("Perangkat itu sudah tidak terlihat di Wi-Fi ini."); sig = ""; return }
        if (loading) return
        loading = true
        lastLoad = System.currentTimeMillis()
        Thread {
            val r = try { ShareGet.list(n) } catch (e: Exception) { -1 to JSONObject().put("message", (e as? NetError)?.message ?: L.t("Perangkat itu tidak bisa dihubungi.")) }
            handler.post {
                loading = false
                val (st, j) = r
                when {
                    st == 200 -> { data = j; state = "ok"; codeErr = "" }
                    j.optString("error") in listOf("need_code", "bad_code", "too_many") -> {
                        state = "code"; data = null
                        codeErr = if (j.optString("error") == "need_code") "" else ShareGet.err(j, L.t("Kode salah."))
                        ShareGet.setCode(id, "")
                    }
                    j.optString("error") == "not_sharing" -> { state = "msg"; data = null; msg = L.t("Sudah tidak dibagikan. Yang sudah diunduh tetap ada.") }
                    else -> { state = "msg"; data = null; msg = ShareGet.err(j, L.t("Perangkat itu tidak bisa dihubungi.")) }
                }
                sig = ""; render()
            }
        }.start()
    }

    private fun header(c: Context, n: Recv.Near?) {
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(ShareUi.icon(c, if (n?.kind == "laptop") Icon.PC else Icon.PHONE, Ui.SOFT, Ui.ACCENT, 44))
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(Ui.text(c, data?.optString("name")?.ifEmpty { null } ?: n?.name ?: L.t("Perangkat"), 17f, true))
        val mode = data?.optString("mode") ?: n?.share?.optString("mode") ?: ""
        val left = data?.let { if (it.isNull("left")) null else it.optLong("left") - (System.currentTimeMillis() - lastLoad) / 1000 } ?: n?.shareLeft
        val forWho = when (mode) { "all" -> L.t("Untuk semua di Wi-Fi ini"); "code" -> L.t("Dengan kode"); else -> L.t("Untuk perangkat tepercaya") }
        col.addView(Ui.text(c, forWho + " · " + ShareUi.leftText(left?.coerceAtLeast(0)), 13f, false, Ui.MUTED))
        row.addView(col, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        scr.content.addView(row, Ui.lp(c, b = 14))
    }

    private fun render() {
        val job = ShareGet.jobs[id]
        val s = "$state|${data?.optString("sid")}|${data?.optJSONArray("items")?.length()}|$msg|$codeErr|${job?.state}|${job?.done}|${job?.bytes?.div(200_000)}|${if (state == "code") "" else ((near()?.shareLeft ?: 0) + 59) / 60}"
        if (s == sig) return
        sig = s
        val c: Context = this
        val col = scr.content
        col.removeAllViews()
        val n = near()
        header(c, n)
        when (state) {
            "load" -> col.addView(Ui.text(c, L.t("Memuat…"), 14f, false, Ui.MUTED), Ui.lp(c, t = 10))
            "msg" -> col.addView(Ui.group(c, listOf(DevRow.empty(c, msg))))
            "code" -> codeForm(c)
            else -> list(c, job)
        }
    }

    private fun codeForm(c: Context) {
        val card = Ui.card(c, pad = 16)
        card.addView(Ui.text(c, L.t("Masukkan kode"), 16f, true))
        card.addView(Ui.text(c, L.t("Kode 4 angka ada di layar perangkat yang membagikan."), 13f, false, Ui.MUTED), Ui.lp(c, t = 4))
        val e = Ui.input(c, "0000", InputType.TYPE_CLASS_NUMBER).apply {
            filters = arrayOf(android.text.InputFilter.LengthFilter(4)); textSize = 24f; gravity = Gravity.CENTER
        }
        card.addView(e, Ui.lp(c, t = 12))
        if (codeErr.isNotEmpty()) card.addView(Ui.text(c, codeErr, 13f, true, Ui.DANGER), Ui.lp(c, t = 6))
        card.addView(Ui.button(c, L.t("Buka"), Ui.Kind.PRIMARY, 52) {
            val v = e.text.toString().trim()
            if (!Regex("\\d{4}").matches(v)) { codeErr = L.t("Kode berisi 4 angka."); sig = ""; render(); return@button }
            ShareGet.setCode(id, v); state = "load"; sig = ""; render(); load()
        }, Ui.lp(c, t = 12))
        scr.content.addView(card)
        e.requestFocus()
    }

    private fun list(c: Context, job: ShareGet.Job?) {
        val d = data ?: return
        val sid = d.optString("sid")
        val col = scr.content
        val arr = d.optJSONArray("items")
        val files = ArrayList<JSONObject>(); val texts = ArrayList<JSONObject>()
        for (i in 0 until (arr?.length() ?: 0)) arr!!.optJSONObject(i)?.let { if (it.optString("kind") == "text") texts.add(it) else files.add(it) }
        if (job != null && job.state == "run") {
            val card = Ui.card(c, pad = 14)
            val pct = if (job.total > 0) (job.bytes * 100 / job.total).toInt().coerceIn(0, 100) else 0
            card.addView(Ui.text(c, L.f("Mengunduh {} dari {} · {}%", minOf(job.done + 1, job.count), job.count, pct), 14f, true))
            card.addView(BarView(c).apply { fillColor = Ui.ACCENT; trackColor = Ui.FIELD; fraction = pct / 100f }, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 6)).apply { topMargin = Ui.dp(c, 8) })
            col.addView(card, Ui.lp(c, b = 12))
        } else if (job != null && job.state == "error" && job.error.isNotEmpty()) {
            col.addView(Ui.text(c, job.error, 13f, true, Ui.DANGER), Ui.lp(c, b = 10))
        }
        val running = job?.state == "run"
        val photos = files.filter { FileSaver.mimeOf(it.optString("name")).startsWith("image/") }
        val others = files.filter { it !in photos }
        fun dl(items: List<JSONObject>) {
            if (running) { Toast.makeText(this, L.t("Tunggu unduhan yang berjalan selesai."), Toast.LENGTH_SHORT).show(); return }
            val want = items.filter { !ShareGet.has(sid, it.optString("id")) }.ifEmpty { items }
            near()?.let { ShareGet.fetch(this, it, sid, want); sig = ""; render() }
        }
        val rows = ArrayList<View>()
        val grid = photos.size >= 2
        if (grid) col.addView(photoGrid(c, sid, photos) { dl(photos) }, Ui.lp(c, b = 12)) // 4.3.2: kisi gambar kecil (papan 64)
        for (f in if (grid) others else files) {
            val have = ShareGet.has(sid, f.optString("id"))
            rows.add(ShareUi.row(c, ShareUi.kindIcon(f.optString("name")), f.optString("name"), Xfer.size(f.optLong("size")),
                if (have) Ui.text(c, L.t("✓ Sudah di HP"), 13f, true, Ui.OK) else ShareUi.mini(c, L.t("Unduh"), false) { dl(listOf(f)) }))
        }
        if (rows.isNotEmpty()) col.addView(ShareUi.group(c, rows), Ui.lp(c, b = 12))
        for (t in texts) col.addView(ShareUi.textCard(c, t.optString("text"), L.t("Tautan bisa diketuk. Teks tidak disimpan sebagai file, cukup disalin.")), Ui.lp(c, b = 12))
        if (files.isEmpty() && texts.isEmpty()) col.addView(Ui.group(c, listOf(DevRow.empty(c, L.t("Kosong.")))))
        if (files.isNotEmpty()) {
            val all = files.all { ShareGet.has(sid, it.optString("id")) }
            val b = if (all) Ui.iconButton(c, Icon.CHECK, L.t("Semua sudah di HP"), Ui.Kind.SOFT, 56) { }
                else Ui.iconButton(c, Icon.DOWN, L.f("Unduh semua ({} file)", files.count { !ShareGet.has(sid, it.optString("id")) }), Ui.Kind.PRIMARY, 56) { dl(files) }
            if (running) b.alpha = 0.5f
            col.addView(b, Ui.lp(c, t = 4, b = 8))
            col.addView(ShareUi.note(c, L.t("Disimpan ke Galeri (foto) dan Download › DropBridge. Setelah waktu habis daftar ini hilang; yang sudah diunduh tetap ada.")).apply { gravity = Gravity.CENTER }, Ui.lp(c, b = 20))
        }
    }

    /** Kisi 4 kolom gambar kecil (maks. 8, sisanya "+N") + "N foto · ukuran" + Unduh N. */
    private fun photoGrid(c: Context, sid: String, photos: List<JSONObject>, onDl: () -> Unit): LinearLayout {
        val card = Ui.card(c, pad = 12)
        val n = Recv.near[id]
        val show = photos.take(8)
        val gap = Ui.dp(c, 6)
        var rowL: LinearLayout? = null
        show.forEachIndexed { i, p ->
            if (i % 4 == 0) { rowL = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }; card.addView(rowL, Ui.lp(c, b = if (i + 4 < show.size) 6 else 0)) }
            val tile = android.widget.FrameLayout(c).apply { background = Ui.rounded(c, Ui.FIELD, 10); clipToOutline = true }
            val img = android.widget.ImageView(c).apply { scaleType = android.widget.ImageView.ScaleType.CENTER_CROP }
            tile.addView(img, android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            if (i == 7 && photos.size > 8) tile.addView(Ui.text(c, "+${photos.size - 7}", 16f, true, Color.WHITE).apply {
                gravity = Gravity.CENTER; setBackgroundColor(Color.argb(120, 0, 0, 0))
            }, android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            if (ShareGet.has(sid, p.optString("id"))) tile.addView(Ui.text(c, "✓", 13f, true, Color.WHITE).apply {
                gravity = Gravity.CENTER; background = Ui.rounded(c, Ui.OK, 99)
            }, android.widget.FrameLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20), Gravity.END or Gravity.BOTTOM).apply { setMargins(0, 0, gap / 2, gap / 2) })
            rowL!!.addView(SquareBox(c).apply { addView(tile) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { if (i % 4 != 3) rightMargin = gap })
            if (n != null) Thread {
                val bm = ShareGet.thumb(n, sid, p.optString("id"))
                if (bm != null) handler.post { img.setImageBitmap(bm) }
            }.start()
        }
        val left = photos.count { !ShareGet.has(sid, it.optString("id")) }
        val foot = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(c, 2), Ui.dp(c, 10), 0, 0) }
        foot.addView(Ui.text(c, L.f("{} foto", photos.size) + " · " + Xfer.size(photos.sumOf { it.optLong("size") }), 13f, false, Ui.MUTED), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        foot.addView(if (left == 0) Ui.text(c, L.t("✓ Sudah di HP"), 13f, true, Ui.OK) else ShareUi.mini(c, L.f("Unduh {}", left), false) { onDl() })
        card.addView(foot)
        return card
    }

    override fun onResume() {
        super.onResume()
        if (Ui.themeStale(this, builtDark)) { recreate(); return }
        sig = ""
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }
}
