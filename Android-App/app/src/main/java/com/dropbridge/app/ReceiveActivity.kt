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
    private lateinit var nearBox: LinearLayout
    private lateinit var mineBox: LinearLayout
    private var nearSig = ""
    private lateinit var modeBox: LinearLayout
    private lateinit var timedBox: LinearLayout
    private var modeSig = ""
    private var timedLeft: TextView? = null
    private var mineSig = ""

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
        val scr = Ui.screen(this, if (L.en) "Receive" else "Terima", null, back = false, nav = Ui.TAB_RECV, onRefresh = {
            me0?.spin(true)
            RecvService.ensure(this)
            refresh()
            me0?.root?.postDelayed({ refresh(); me0?.spin(false); Ui.updated(this) }, 1200)
        })
        me0 = scr
        builtDark = Ui.dark
        val col = scr.content

        // 4.3 (papan 63): yang sedang dibagikan perangkat lain di sekitar
        nearBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(nearBox)

        // ---------- HP ini ----------
        col.addView(cap(c, L.t("HP ini")))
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
        uRow.addView(Ui.text(c, L.t("Dari yang belum dikenal"), 13f, false, Ui.MUTED), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        segBox = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; background = Ui.rounded(c, Ui.FIELD, 12)
            setPadding(Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3))
        }
        uRow.addView(segBox)
        me.addView(uRow, Ui.lp(c, t = 10))
        // 4.3.2 (papan 66): Saat dibuka · 10 menit · Selalu
        me.addView(Ui.text(c, L.t("Terima walau aplikasi ditutup"), 13f, true), Ui.lp(c, t = 12))
        modeBox = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; background = Ui.rounded(c, Ui.FIELD, 12)
            setPadding(Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3))
        }
        me.addView(modeBox, Ui.lp(c, t = 6))
        me.addView(Ui.text(c, L.t("10 menit cocok saat menunggu kiriman sebentar; Selalu memakai baterai sedikit lebih banyak."), 12f, false, Ui.MUTED), Ui.lp(c, t = 6))
        col.addView(me, Ui.lp(c, b = 10))
        timedBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(timedBox)
        mineBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(mineBox, Ui.lp(c, b = 14))
        renderSeg()

        askBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(askBox)
        liveBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(liveBox)
        recentBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(recentBox)

        // ---------- HP tanpa aplikasi ----------
        col.addView(Ui.group(c, listOf(Ui.settingRow(c, L.t("Terima dari HP tanpa aplikasi"), L.t("Teman scan QR, kirim lewat browser"),
            IconView(c, Icon.QR, Ui.ACCENT, 20, 2f)) { startActivity(Intent(this, ShareActivity::class.java).putExtra("recv", true)) })), Ui.lp(c, t = 4, b = 16))
        refresh()
    }

    private fun cap(c: Context, t: String): TextView = Ui.caption(c, t).apply { setPadding(Ui.dp(c, 6), 0, 0, Ui.dp(c, 6)) }

    private fun renderSeg() {
        val c: Context = this
        segBox.removeAllViews()
        for ((ask, label) in listOf(false to L.t("Tolak"), true to L.t("Tanya dulu"))) {
            val on = Recv.askUnknown == ask
            segBox.addView(Ui.text(c, label, 13f, true, if (on) Color.WHITE else Ui.MUTED).apply {
                gravity = Gravity.CENTER; minimumHeight = Ui.dp(c, 34); setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), 0)
                isClickable = true; isFocusable = true
                contentDescription = L.f("Kiriman dari yang belum dikenal: {}", label) + if (on) L.t(", dipilih") else ""
                background = if (on) Ui.rounded(c, Ui.ACCENT, 9) else null
                setOnClickListener { if (!on) { Recv.askUnknown = ask; renderSeg() } }
            })
        }
    }

    /** 4.3.2: pilihan Terima walau aplikasi ditutup + kartu "Menerima sampai …". */
    private fun renderMode() {
        val m = Recv.mode
        val c: Context = this
        val sig = if (m == "timed") m + Recv.until else m  // +10 mnt mengubah jam berakhir
        if (sig != modeSig) {
            modeSig = sig
            modeBox.removeAllViews()
            for ((k, label) in listOf("open" to L.t("Saat dibuka"), "timed" to L.t("10 menit"), "always" to L.t("Selalu"))) {
                val on = m == k
                modeBox.addView(Ui.text(c, label, 13f, true, if (on) Color.WHITE else Ui.MUTED).apply {
                    gravity = Gravity.CENTER; minimumHeight = Ui.dp(c, 36); isClickable = true; isFocusable = true
                    contentDescription = L.t("Terima walau aplikasi ditutup") + ": " + label + if (on) L.t(", dipilih") else ""
                    background = if (on) Ui.rounded(c, Ui.ACCENT, 9) else null
                    setOnClickListener { Recv.setMode(this@ReceiveActivity, k); refresh() }
                }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            }
            timedBox.removeAllViews(); timedLeft = null
            if (m == "timed") {
                val b = LinearLayout(c).apply {
                    orientation = LinearLayout.VERTICAL; background = Ui.rounded(c, Ui.SOFT, 16)
                    setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12))
                }
                val top = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                top.addView(Ui.text(c, L.f("Menerima sampai {}", java.text.SimpleDateFormat("HH.mm", L.locale()).format(java.util.Date(Recv.until))), 15f, true, Ui.DEEP), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                val t = Ui.text(c, "", 20f, true, Ui.DEEP).apply { fontFeatureSettings = "tnum" }
                timedLeft = t; top.addView(t)
                b.addView(top)
                b.addView(Ui.text(c, L.t("Terlihat dan bisa dikirimi walau aplikasi ditutup."), 12f, false, Ui.DEEP), Ui.lp(c, t = 4))
                val btns = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
                btns.addView(ShareUi.mini(c, L.t("+10 mnt"), false) { Recv.extend(this, 10); refresh() }.apply { background = Ui.ripple(c, Ui.CARD, 10) }, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { rightMargin = Ui.dp(c, 8) })
                btns.addView(ShareUi.mini(c, L.t("Hentikan"), false) { Recv.setMode(this, "open"); refresh() }.apply { background = Ui.ripple(c, Ui.CARD, 10) })
                b.addView(btns, Ui.lp(c, t = 8))
                timedBox.addView(b, Ui.lp(c, b = 10))
            }
        }
        if (m == "timed") {
            timedLeft?.text = ShareUi.clock(maxOf(0L, (Recv.until - System.currentTimeMillis()) / 1000))
        }
    }

    /** 4.3: Dibagikan di sekitar. Tidak ada yang masuk sendiri: ketuk Lihat untuk memilih. */
    private fun renderNear() {
        val list = Recv.shares()
        val sig = list.joinToString { it.id + it.share.toString().hashCode() + "|" + ((it.shareLeft ?: -60) + 59) / 60 + it.needCode } + Ui.dark
        if (sig == nearSig) return
        nearSig = sig
        val c: Context = this
        nearBox.removeAllViews()
        if (list.isEmpty()) return
        nearBox.addView(cap(c, L.t("Dibagikan di sekitar")))
        val rows = list.map { n ->
            val sh = n.share!!
            val sub = if (n.needCode) ShareUi.what(sh.optInt("n"), sh.optInt("tx")) + " · " + L.t("perlu kode")
                else ShareUi.what(sh.optInt("n"), sh.optInt("tx")) + (if (sh.optLong("total") > 0) " · " + Xfer.size(sh.optLong("total")) else "") + " · " + ShareUi.leftText(n.shareLeft)
            val open = { startActivity(Intent(this, ShareViewActivity::class.java).putExtra("id", n.id)) }
            DevRow.make(c, if (n.kind == "laptop") Icon.PC else Icon.PHONE, true, n.name, sub, null,
                ShareUi.mini(c, if (n.needCode) L.t("Kode") else L.t("Lihat"), !n.needCode) { open() }) { open() }
        }
        nearBox.addView(ShareUi.group(c, rows), Ui.lp(c, b = 6))
        nearBox.addView(ShareUi.note(c, L.t("Tidak ada yang masuk sendiri: ketuk Lihat untuk memilih yang mau diambil.")), Ui.lp(c, b = 14))
    }

    /** 4.3: HP ini membagikan ke sekitar (papan 61–62). */
    private fun renderMine() {
        val left = Share.left()
        val sig = "${Share.active}|${Share.list().size}|${left?.let { (it + 59) / 60 }}|${Ui.dark}"
        if (sig == mineSig) return
        mineSig = sig
        val c: Context = this
        mineBox.removeAllViews()
        val sub = if (Share.active) L.t("Sedang dibagikan") + " · " + ShareUi.what(Share.files().size, Share.texts().size) + " · " + ShareUi.leftText(left)
            else L.t("File atau teks untuk diambil sendiri oleh yang di sekitar")
        val row = ShareUi.row(c, Icon.BROADCAST, L.t("Bagikan ke sekitar"), sub,
            if (Share.active) Ui.text(c, "●", 16f, true, Ui.OK) else Ui.text(c, "›", 22f, true, Ui.HINT)) {
            startActivity(Intent(this, ShareNearActivity::class.java))
        }
        mineBox.addView(ShareUi.group(c, listOf(row)))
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
        askBox.addView(cap(c, L.t("Menunggu jawaban")))
        for (a in asks) {
            val card = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.rounded(c, Ui.AMBER_BG, 16)
                setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12))
            }
            card.addView(Ui.text(c, if (a.pair) L.f("{} ingin tersambung", a.fromName) else if (a.count == 0) L.f("{} ingin mengirim teks", a.fromName)
                else L.f("{} ingin mengirim {} file", a.fromName, a.count), 15f, true, Ui.AMBER_TX))
            val sub = if (a.pair) L.f("Kode {} · cocokkan dengan layar {}", a.code, a.fromName)
                else L.t("belum dikenal") + (if (a.count > 0) " · ${Xfer.size(a.total)} · " + a.names.take(3).joinToString { it.first } + (if (a.names.size > 3) ", …" else "") else "")
            card.addView(Ui.text(c, sub, 13f, false, Ui.INK), Ui.lp(c, t = 4))
            val btns = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
            btns.addView(Ui.button(c, L.t("Tolak"), Ui.Kind.OUTLINE, 44) { reply(a.id, false) }, Ui.lp(c, 0, Ui.WRAP, r = 5, weight = 1f))
            btns.addView(Ui.button(c, if (a.pair) L.t("Sambung") else L.t("Terima"), Ui.Kind.PRIMARY, 44) { reply(a.id, true) }, Ui.lp(c, 0, Ui.WRAP, l = 5, weight = 1f))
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
        liveBox.addView(cap(c, L.t("Sedang masuk")))
        val card = Ui.card(c, pad = 14)
        card.addView(Ui.text(c, L.f("Menerima {} dari {} · {}", l.i, l.n, l.from), 14f, true))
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
        head.addView(cap(c, L.t("Baru masuk")), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        if (log.isNotEmpty()) head.addView(Ui.text(c, L.t("Semua"), 14f, true, Ui.ACCENT).apply {
            minimumHeight = Ui.dp(c, 40); gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 6), 0)
            isClickable = true; isFocusable = true
            setOnClickListener { startActivity(Intent(this@ReceiveActivity, ReceivedActivity::class.java)) }
        })
        recentBox.addView(head)
        if (log.isEmpty()) {
            recentBox.addView(Ui.group(c, listOf(DevRow.empty(c, L.t("Belum ada kiriman. Laptop dan HP lain bisa mengirim ke HP ini selama terlihat \"Siap menerima\".")))), Ui.lp(c, b = 10))
        } else {
            val fmt = java.text.SimpleDateFormat("d MMM · HH.mm", L.locale())
            val groups = LinkedHashMap<String, MutableList<Recv.Got>>()
            for (g in log) groups.getOrPut(if (g.batch.isNotEmpty()) g.batch else "t${g.ts}") { ArrayList() }.add(g)
            val rows = ArrayList<View>()
            for ((_, items) in groups.entries.take(4)) {
                val first = items.first()
                val photos = items.count { FileSaver.mimeOf(it.name).startsWith("image/") }
                val isText = first.text.isNotEmpty()
                val title = when {
                    isText -> L.f("Teks dari {}", first.from)
                    items.size == 1 -> L.f("{} dari {}", first.name, first.from)
                    else -> L.f("{} dari {}", if (photos == items.size) L.f("{} foto", items.size) else L.f("{} file", items.size), first.from)
                }
                val where = if (isText) L.f("\"{}\" · ketuk = salin", first.text.take(40))
                    else (if (photos == items.size) L.t("Galeri › DropBridge") else "Download › DropBridge") + " · " + fmt.format(java.util.Date(first.ts))
                rows.add(DevRow.make(c, if (isText) Icon.TEXT else if (photos == items.size) Icon.IMAGE else Icon.FILE, true, title, where, null, null) {
                    when {
                        isText -> {
                            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("DropBridge", first.text))
                            Toast.makeText(this, L.t("Teks disalin"), Toast.LENGTH_SHORT).show()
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
        ob.addView(Ui.iconButton(c, Icon.IMAGE, L.t("Galeri"), Ui.Kind.OUTLINE, 44, 14f) { openGallery() }, Ui.lp(c, 0, Ui.WRAP, r = 5, weight = 1f))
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
            Toast.makeText(this, L.f("Tidak ada aplikasi untuk membuka {}", g.name), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, L.t("File sudah dihapus atau dipindah."), Toast.LENGTH_SHORT).show()
        }
    }

    private fun openGallery() {
        try { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)) }
        catch (e: Exception) { Toast.makeText(this, L.t("Buka aplikasi Galeri, album DropBridge"), Toast.LENGTH_LONG).show() }
    }

    private fun openDownloads() {
        try { startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { Toast.makeText(this, L.t("Buka aplikasi File, folder Download › DropBridge"), Toast.LENGTH_LONG).show() }
    }

    /** Ganti nama HP ini: satu-satunya tempat (4.2.3). Ikut dikirim ke laptop. */
    private fun askName() {
        val c: Context = this
        val box = Ui.input(c, L.t("Mis. HP Gudang"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS, Net.deviceName())
        val wrap = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(c, 20), Ui.dp(c, 4), Ui.dp(c, 20), 0)
            addView(box, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        AlertDialog.Builder(this).setTitle(L.t("Nama HP ini")).setMessage(L.t("Nama ini yang terlihat di laptop dan HP lain.")).setView(wrap)
            .setPositiveButton(L.t("Simpan")) { _, _ ->
                Prefs.devName = box.text.toString().trim().take(40)
                refresh()  // laptop/HP lain membaca nama baru dari siaran DropBridge berikutnya
            }.setNegativeButton(L.t("Batal"), null).show()
    }

    private fun refresh() {
        val nm = Net.deviceName() + "  ✎"
        meHint.text = L.f("Mau dikirimi dari HP/laptop beraplikasi? Pengirim cukup buka Kirim lalu pilih {}. Tanpa aplikasi: pakai QR di bawah.", Net.deviceName())
        if (meName.text.toString() != nm) { meName.text = nm; meName.contentDescription = L.f("Nama HP ini: {}. Ketuk untuk mengganti", Net.deviceName()) }
        val ready = Recv.server != null
        val lan = Net.lanIps().isNotEmpty()
        val st = when {
            ready && !lan && Net.tailscaleIp() != null -> L.t("● Siap menerima · lewat Tailscale")
            ready && !lan -> L.t("● Belum ada Wi-Fi")
            ready && Recv.timed -> L.f("● Siap menerima · sampai {}", java.text.SimpleDateFormat("HH.mm", L.locale()).format(java.util.Date(Recv.until)))
            ready && Recv.on -> L.t("● Siap menerima di Wi-Fi ini")
            ready -> L.t("● Siap menerima selama aplikasi dibuka")
            else -> L.t("● Menyalakan…")
        }
        if (meState.text.toString() != st) {
            meState.text = st
            meState.setTextColor(if (ready && (lan || st.contains("Tailscale"))) Ui.OK else Ui.PENDING)
        }
        renderMode()
        renderNear()
        renderMine()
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
        recentSig = ""; nearSig = ""; mineSig = ""; modeSig = ""
        Recv.markSeen()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        shown = false
        handler.removeCallbacks(ticker)
    }
}
