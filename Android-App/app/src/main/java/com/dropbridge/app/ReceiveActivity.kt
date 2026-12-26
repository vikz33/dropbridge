package com.dropbridge.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * 4.2.3 tab Terima (ilustrasi 26–27): satu tempat untuk semua yang masuk.
 *  - HP ini: nama ✎, siap menerima, Tolak / Tanya dulu, saklar "Terima juga saat aplikasi ditutup".
 *  - Menunggu jawaban: Terima/Tolak langsung di halaman (notifikasi tetap ada untuk saat aplikasi tertutup).
 *  - Sedang masuk, Baru masuk (laptop, HP lain, browser, cara lama PIN: satu daftar).
 *  - Terima dari HP tanpa aplikasi.
 */
class ReceiveActivity : Activity() {

    companion object {
        /** Tab Terima sedang terlihat: permintaan baru tidak perlu lembar terpisah. */
        @Volatile var shown = false
    }

    private var builtDark = false
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var meName: TextView
    private lateinit var meState: TextView
    private lateinit var meHint: TextView
    private lateinit var segBox: LinearLayout
    private lateinit var askBox: LinearLayout
    private lateinit var liveBox: LinearLayout
    private lateinit var recentBox: LinearLayout
    private var askSig = ""
    private var liveSig = ""
    private var recentSig = ""

    private val ticker = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        RecvService.ensure(this)
        val c: Context = this
        // 4.2.9 (papan 48): ↻ = periksa ulang "siap menerima" (nyalakan lagi bila mati) + Baru masuk
        var me0: Screen? = null
        val scr = Ui.screen(this, "Terima", null, back = false, nav = Ui.TAB_RECV, onRefresh = {
            me0?.spin(true)
            RecvService.ensure(this)
            refresh()
            me0?.root?.postDelayed({ refresh(); me0?.spin(false); Ui.updated(this) }, 1200)
        })
        me0 = scr
        builtDark = Ui.dark
        val col = scr.content

        // ---------- HP ini ----------
        col.addView(cap(c, "HP ini"))
        val me = Ui.card(c, pad = 14)
        val top = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(FrameLayout(c).apply {
            background = Ui.rounded(c, Ui.ACCENT, 12)
            addView(IconView(c, Icon.PHONE, Color.WHITE, 22, 2f), FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
        }, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)).apply { rightMargin = Ui.dp(c, 12) })
        val tc = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        meName = Ui.text(c, "", 17f, true).apply {
            isClickable = true; isFocusable = true; minimumHeight = Ui.dp(c, 32); gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { askName() }
        }
        tc.addView(meName)
        meState = Ui.text(c, "", 13f, true, Ui.OK)
        tc.addView(meState)
        top.addView(tc, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        me.addView(top)
        // 4.2.7: "ada yang mau kirim ke saya" → di sini jawabannya (papan 39)
        meHint = Ui.text(c, "", 13f, false, Ui.DEEP).apply {
            background = Ui.rounded(c, Ui.SOFT, 10)
            setPadding(Ui.dp(c, 11), Ui.dp(c, 9), Ui.dp(c, 11), Ui.dp(c, 9))
        }
        me.addView(meHint, Ui.lp(c, t = 10))
        val uRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        uRow.addView(Ui.text(c, "Dari yang belum dikenal", 13f, false, Ui.MUTED), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        segBox = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; background = Ui.rounded(c, Ui.FIELD, 12)
            setPadding(Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3))
        }
        uRow.addView(segBox)
        me.addView(uRow, Ui.lp(c, t = 10))
        val bgRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bgRow.addView(Ui.text(c, "Terima juga saat aplikasi ditutup", 13f, false, Ui.MUTED), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        bgRow.addView(Ui.switch(c, Recv.on, "Terima juga saat aplikasi ditutup") { on ->
            Recv.on = on
            RecvService.ensure(this)
            refresh()
        })
        me.addView(bgRow, Ui.lp(c, t = 6))
        col.addView(me, Ui.lp(c, b = 14))
        renderSeg()

        askBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(askBox)
        liveBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(liveBox)
        recentBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(recentBox)

        // ---------- HP tanpa aplikasi ----------
        col.addView(Ui.group(c, listOf(Ui.settingRow(c, "Terima dari HP tanpa aplikasi", "Teman scan QR, kirim lewat browser",
            IconView(c, Icon.QR, Ui.ACCENT, 20, 2f)) { startActivity(Intent(this, ShareActivity::class.java).putExtra("recv", true)) })), Ui.lp(c, t = 4, b = 16))
        refresh()
    }

    private fun cap(c: Context, t: String): TextView = Ui.caption(c, t).apply { setPadding(Ui.dp(c, 6), 0, 0, Ui.dp(c, 6)) }

    private fun renderSeg() {
        val c: Context = this
        segBox.removeAllViews()
        for ((ask, label) in listOf(false to "Tolak", true to "Tanya dulu")) {
            val on = Recv.askUnknown == ask
            segBox.addView(Ui.text(c, label, 13f, true, if (on) Color.WHITE else Ui.MUTED).apply {
                gravity = Gravity.CENTER; minimumHeight = Ui.dp(c, 34); setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), 0)
                isClickable = true; isFocusable = true
                contentDescription = "Kiriman dari yang belum dikenal: $label" + if (on) ", dipilih" else ""
                background = if (on) Ui.rounded(c, Ui.ACCENT, 9) else null
                setOnClickListener { if (!on) { Recv.askUnknown = ask; renderSeg() } }
            })
        }
    }

    /** Permintaan yang menunggu: dijawab di sini. */
    private fun renderAsks() {
        val asks = Recv.asks()
        val sig = asks.joinToString { it.id }
        if (sig == askSig) return
        askSig = sig
        val c: Context = this
        askBox.removeAllViews()
        if (asks.isEmpty()) return
        askBox.addView(cap(c, "Menunggu jawaban"))
        for (a in asks) {
            val card = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.rounded(c, Ui.AMBER_BG, 16)
                setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12))
            }
            card.addView(Ui.text(c, if (a.pair) "${a.fromName} ingin tersambung" else if (a.count == 0) "${a.fromName} ingin mengirim teks"
                else "${a.fromName} ingin mengirim ${a.count} file", 15f, true, Ui.AMBER_TX))
            val sub = if (a.pair) "Kode ${a.code} · cocokkan dengan layar ${a.fromName}"
                else "belum dikenal" + (if (a.count > 0) " · ${Xfer.size(a.total)} · " + a.names.take(3).joinToString { it.first } + (if (a.names.size > 3) ", …" else "") else "")
            card.addView(Ui.text(c, sub, 13f, false, Ui.INK), Ui.lp(c, t = 4))
            val btns = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
            btns.addView(Ui.button(c, "Tolak", Ui.Kind.OUTLINE, 44) { reply(a.id, false) }, Ui.lp(c, 0, Ui.WRAP, r = 5, weight = 1f))
            btns.addView(Ui.button(c, if (a.pair) "Sambung" else "Terima", Ui.Kind.PRIMARY, 44) { reply(a.id, true) }, Ui.lp(c, 0, Ui.WRAP, l = 5, weight = 1f))
            card.addView(btns, Ui.lp(c, t = 10))
            askBox.addView(card, Ui.lp(c, b = 10))
        }
        askBox.addView(View(c), Ui.lp(c, b = 4))
    }

    private fun reply(id: String, accept: Boolean) {
        Recv.answer(id, accept)
        RecvNote.askDone(this, id)
        askSig = ""
        refresh()
    }

    private fun renderLive() {
        val l = Recv.live?.takeIf { System.currentTimeMillis() - it.at < 30_000 }
        val sig = if (l == null) "" else "${l.from}|${l.i}|${l.n}"
        if (sig == liveSig) return
        liveSig = sig
        val c: Context = this
        liveBox.removeAllViews()
        if (l == null) return
        liveBox.addView(cap(c, "Sedang masuk"))
        val card = Ui.card(c, pad = 14)
        card.addView(Ui.text(c, "Menerima ${l.i} dari ${l.n} · ${l.from}", 14f, true))
        card.addView(BarView(c).apply { fillColor = Ui.ACCENT; trackColor = Ui.FIELD; fraction = (l.i - 1).coerceAtLeast(0) / l.n.toFloat() }, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 6)).apply { topMargin = Ui.dp(c, 8) })
        liveBox.addView(card, Ui.lp(c, b = 14))
    }

    /** Baru masuk: kiriman terakhir (dikelompokkan), semua sumber. "Semua" membuka daftar lengkap. */
    private fun renderRecent() {
        val log = Recv.log()
        val sig = log.take(40).joinToString { it.ts.toString() + it.name }
        if (sig == recentSig) return
        recentSig = sig
        val c: Context = this
        recentBox.removeAllViews()
        val head = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(cap(c, "Baru masuk"), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        if (log.isNotEmpty()) head.addView(Ui.text(c, "Semua", 14f, true, Ui.ACCENT).apply {
            minimumHeight = Ui.dp(c, 40); gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 6), 0)
            isClickable = true; isFocusable = true
            setOnClickListener { startActivity(Intent(this@ReceiveActivity, ReceivedActivity::class.java)) }
        })
        recentBox.addView(head)
        if (log.isEmpty()) {
            recentBox.addView(Ui.group(c, listOf(DevRow.empty(c, "Belum ada kiriman. Laptop dan HP lain bisa mengirim ke HP ini selama terlihat \"Siap menerima\"."))), Ui.lp(c, b = 10))
        } else {
            val fmt = java.text.SimpleDateFormat("d MMM · HH.mm", java.util.Locale("id", "ID"))
            val groups = LinkedHashMap<String, MutableList<Recv.Got>>()
            for (g in log) groups.getOrPut(if (g.batch.isNotEmpty()) g.batch else "t${g.ts}") { ArrayList() }.add(g)
            val rows = ArrayList<View>()
            for ((_, items) in groups.entries.take(4)) {
                val first = items.first()
                val photos = items.count { FileSaver.mimeOf(it.name).startsWith("image/") }
                val isText = first.text.isNotEmpty()
                val title = when {
                    isText -> "Teks dari ${first.from}"
                    items.size == 1 -> "${first.name} dari ${first.from}"
                    else -> "${items.size} ${if (photos == items.size) "foto" else "file"} dari ${first.from}"
                }
                val where = if (isText) "\"${first.text.take(40)}\" · ketuk = salin"
                    else (if (photos == items.size) "Galeri › DropBridge" else "Download › DropBridge") + " · " + fmt.format(java.util.Date(first.ts))
                rows.add(DevRow.make(c, if (isText) Icon.TEXT else if (photos == items.size) Icon.IMAGE else Icon.FILE, true, title, where, null, null) {
                    when {
                        isText -> {
                            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("DropBridge", first.text))
                            Toast.makeText(this, "Teks disalin", Toast.LENGTH_SHORT).show()
                        }
                        items.size == 1 -> openFile(first)
                        else -> startActivity(Intent(this, ReceivedActivity::class.java))
                    }
                })
            }
            val g = Ui.group(c, emptyList())
            rows.forEachIndexed { i, v -> if (i > 0) g.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1))); g.addView(v) }
            recentBox.addView(g, Ui.lp(c, b = 10))
        }
        val ob = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        ob.addView(Ui.iconButton(c, Icon.IMAGE, "Galeri", Ui.Kind.OUTLINE, 44, 14f) { openGallery() }, Ui.lp(c, 0, Ui.WRAP, r = 5, weight = 1f))
        ob.addView(Ui.iconButton(c, Icon.DOWN, "Download", Ui.Kind.OUTLINE, 44, 14f) { openDownloads() }, Ui.lp(c, 0, Ui.WRAP, l = 5, weight = 1f))
        recentBox.addView(ob, Ui.lp(c, b = 14))
        if (shown) Recv.markSeen()
    }

    private fun openFile(g: Recv.Got) {
        val u = recvUri(g)
        if (u == null) { openDownloads(); return }
        try {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, FileSaver.mimeOf(g.name)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka ${g.name}", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "File sudah dihapus atau dipindah.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openGallery() {
        try { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)) }
        catch (e: Exception) { Toast.makeText(this, "Buka aplikasi Galeri, album DropBridge", Toast.LENGTH_LONG).show() }
    }

    private fun openDownloads() {
        try { startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { Toast.makeText(this, "Buka aplikasi File, folder Download › DropBridge", Toast.LENGTH_LONG).show() }
    }

    /** Ganti nama HP ini: satu-satunya tempat (4.2.3). Ikut dikirim ke laptop. */
    private fun askName() {
        val c: Context = this
        val box = Ui.input(c, "Mis. HP Gudang", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS, Net.deviceName())
        val wrap = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(c, 20), Ui.dp(c, 4), Ui.dp(c, 20), 0)
            addView(box, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        AlertDialog.Builder(this).setTitle("Nama HP ini").setMessage("Nama ini yang terlihat di laptop dan HP lain.").setView(wrap)
            .setPositiveButton("Simpan") { _, _ ->
                Prefs.devName = box.text.toString().trim().take(40)
                refresh()
                Thread {
                    try {
                        val base = Net.ensureServer() ?: return@Thread
                        Net.rename(base, Net.ensureToken(base), Net.deviceName())
                    } catch (e: Exception) { /* tersimpan di HP; dikirim saat login berikutnya */ }
                }.start()
            }.setNegativeButton("Batal", null).show()
    }

    private fun refresh() {
        val nm = Net.deviceName() + "  ✎"
        meHint.text = "Mau dikirimi dari HP/laptop beraplikasi? Pengirim cukup buka Kirim lalu pilih ${Net.deviceName()}. Tanpa aplikasi: pakai QR di bawah."
        if (meName.text.toString() != nm) { meName.text = nm; meName.contentDescription = "Nama HP ini: ${Net.deviceName()}. Ketuk untuk mengganti" }
        val ready = Recv.server != null
        val lan = Net.lanIps().isNotEmpty()
        val st = when {
            ready && !lan && Net.tailscaleIp() != null -> "● Siap menerima · lewat Tailscale"
            ready && !lan -> "● Belum ada Wi-Fi"
            ready && Recv.on -> "● Siap menerima di Wi-Fi ini"
            ready -> "● Siap menerima selama aplikasi dibuka"
            else -> "● Menyalakan…"
        }
        if (meState.text.toString() != st) {
            meState.text = st
            meState.setTextColor(if (ready && (lan || st.contains("Tailscale"))) Ui.OK else Ui.PENDING)
        }
        renderAsks()
        renderLive()
        renderRecent()
    }

    override fun onResume() {
        super.onResume()
        if (Ui.themeStale(this, builtDark)) { recreate(); return }
        shown = true
        RecvService.ensure(this)
        renderSeg()
        recentSig = ""
        Recv.markSeen()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        shown = false
        handler.removeCallbacks(ticker)
    }
}
