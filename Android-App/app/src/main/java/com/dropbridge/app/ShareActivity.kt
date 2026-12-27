package com.dropbridge.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * 4.2.1 "Ke HP tanpa aplikasi" (ilustrasi 18–20): HP ini membuka halaman untuk browser HP teman.
 * Satu jaringan (Wi-Fi, hotspot, Tailscale) = 1 QR. Tanpa jaringan bersama: HP ini membuat Wi-Fi
 * sendiri, lalu 2 QR berurutan. Dibuka dari tab Kirim (pilih file dulu) atau Perangkat › Cara lain (terima).
 */
class ShareActivity : Activity() {

    private var builtDark = false

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var scr: Screen
    private lateinit var hero: LinearLayout
    private lateinit var stepRow: LinearLayout
    private lateinit var step1: TextView
    private lateinit var step2: TextView
    private lateinit var qr: QrView
    private lateinit var qrTitle: TextView
    private lateinit var qrHint: TextView
    private lateinit var codeView: TextView
    private lateinit var addrView: TextView
    private lateinit var warn: LinearLayout
    private lateinit var warnText: TextView
    private lateinit var retryBtn: View
    private lateinit var joinedBtn: View
    private lateinit var sharedTitle: TextView
    private lateinit var sharedCount: TextView
    private lateinit var sharedList: LinearLayout
    private lateinit var recvCount: TextView
    private lateinit var addBtn: View
    private lateinit var shareSub: TextView
    private lateinit var guestBox: LinearLayout
    private var guestSig = ""
    private var listSig = ""
    private val pendingUris = ArrayList<Uri>()
    private val pendingFiles = ArrayList<String>()
    private var step = 1
    private var chosen = 0
    private var shownKey = ""
    private var updating = false

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    private fun stepTab(c: Context, label: String, n: Int): TextView =
        Ui.text(c, label, 14f, true, Ui.HERO_SOFT).apply {
            gravity = Gravity.CENTER
            minimumHeight = Ui.dp(c, 40)
            isClickable = true
            setOnClickListener { step = n; shownKey = ""; refresh() }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        val c: Context = this
        val recvMode = intent.getBooleanExtra("recv", false)
        scr = Ui.screen(this, if (recvMode) L.t("Terima dari HP tanpa aplikasi") else L.t("Ke HP tanpa aplikasi"), null, back = true)
        builtDark = Ui.dark
        val col = scr.content

        // Satu kalimat untuk orang awam, lalu QR besar
        col.addView(Ui.text(c, if (recvMode) L.t("Teman scan QR dengan kamera, lalu ketuk Kirim di halaman yang terbuka. Tanpa internet, tanpa pasang apa pun.")
            else L.t("Teman cukup scan QR dengan kamera. Tanpa internet, tanpa pasang apa pun. iPhone juga bisa."), 14f, false, Ui.MUTED), Ui.lp(c, b = 4))
        val sw = Ui.card(c)
        val swRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val swText = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        swText.addView(Ui.text(c, L.t("Berbagi aktif"), 16f, true))
        shareSub = Ui.text(c, L.t("Menyalakan…"), 13f, false, Ui.MUTED)
        swText.addView(shareSub)
        swRow.addView(swText, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        swRow.addView(Ui.button(c, L.t("Selesai"), Ui.Kind.OUTLINE, 40) { turnOff() }.apply { textSize = 14f })
        sw.addView(swRow)
        guestBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        sw.addView(guestBox, Ui.lp(c, t = 10))
        col.addView(sw, Ui.lp(c, t = 8))

        // Peringatan bila hotspot belum menyala
        warn = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(c, Ui.AMBER_BG, 16)
            setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12))
            visibility = View.GONE
        }
        warnText = Ui.text(c, "", 13f, false, Ui.AMBER_TX)
        warn.addView(warnText)
        val wb = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        retryBtn = Ui.button(c, L.t("Coba buat Wi-Fi lagi"), Ui.Kind.OUTLINE, 44) { requestHotspot() }
        wb.addView(retryBtn, Ui.lp(c, b = 8))
        wb.addView(Ui.button(c, L.t("Buka Pengaturan HP"), Ui.Kind.OUTLINE, 44) {
            try { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
            catch (e: Exception) { Toast.makeText(this, L.t("Buka pengaturan hotspot dari menu Pengaturan HP"), Toast.LENGTH_LONG).show() }
        }, Ui.lp(c))
        warn.addView(wb, Ui.lp(c, t = 10))
        col.addView(warn, Ui.lp(c, t = 12))


        // Kartu QR
        hero = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.rounded(c, Ui.HERO, 24)
            setPadding(Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 18))
        }
        stepRow = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(c, Color.argb(26, 255, 255, 255), 14)
            setPadding(Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4))
        }
        step1 = stepTab(c, L.t("1 · Masuk Wi-Fi HP ini"), 1)
        step2 = stepTab(c, L.t("2 · Buka file"), 2)
        stepRow.addView(step1, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        stepRow.addView(step2, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        hero.addView(stepRow, Ui.lp(c, b = 12))
        qr = QrView(c)
        hero.addView(qr, Ui.lp(c, Ui.WRAP, Ui.WRAP))
        qrTitle = Ui.text(c, "", 15f, true, Ui.WHITE).apply { gravity = Gravity.CENTER }
        hero.addView(qrTitle, Ui.lp(c, t = 12))
        qrHint = Ui.text(c, "", 13f, false, Ui.HERO_SOFT).apply { gravity = Gravity.CENTER }
        hero.addView(qrHint, Ui.lp(c, t = 4))
        val info = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        codeView = Ui.text(c, "", 15f, true, Ui.WHITE).apply { background = Ui.rounded(c, Color.argb(30, 255, 255, 255), 10); setPadding(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6)) }
        addrView = Ui.text(c, "", 15f, true, Ui.WHITE).apply { background = Ui.rounded(c, Color.argb(30, 255, 255, 255), 10); setPadding(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6)) }
        info.addView(codeView)
        info.addView(addrView, Ui.lp(c, Ui.WRAP, Ui.WRAP, l = 8))
        hero.addView(info, Ui.lp(c, Ui.WRAP, Ui.WRAP, t = 12))
        // HP ini tidak bisa tahu kapan teman masuk Wi-Fi-nya: teman/pemilik cukup ketuk ini
        joinedBtn = Ui.button(c, L.t("Teman sudah masuk Wi-Fi → langkah 2"), Ui.Kind.SOFT, 44) { step = 2; shownKey = ""; refresh() }.apply { textSize = 14f }
        hero.addView(joinedBtn, Ui.lp(c, t = 12))
        col.addView(hero, Ui.lp(c, t = 12))
        col.addView(Ui.text(c, L.t("Sering berbagi? Pasang aplikasinya →"), 14f, true, Ui.ACCENT).apply {
            minimumHeight = Ui.dp(c, 44); gravity = Gravity.CENTER; isClickable = true; isFocusable = true
            setOnClickListener {
                android.app.AlertDialog.Builder(this@ShareActivity).setTitle(L.t("Pasang DropBridge di HP teman"))
                    .setMessage(L.t("HP Android: di halaman yang terbuka setelah scan QR, ketuk \"Pasang DropBridge (Android)\". Aplikasi diambil langsung dari HP ini, tanpa internet.\n\nSetelah terpasang, dua HP saling menemukan sendiri di tab Perangkat, tanpa QR lagi.\n\niPhone: tetap lewat browser."))
                    .setPositiveButton(L.t("Oke"), null).show()
            }
        }, Ui.lp(c, t = 4))

        // File yang dibagikan ke HP lain
        val shareCard = Ui.card(c, pad = 14)
        val sh = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sharedTitle = Ui.text(c, L.t("Dibagikan ke HP lain"), 15f, true)
        sh.addView(sharedTitle, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        sharedCount = Ui.text(c, "", 13f, false, Ui.MUTED)
        sh.addView(sharedCount)
        shareCard.addView(sh)
        sharedList = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        shareCard.addView(sharedList, Ui.lp(c, t = 4))
        addBtn = Ui.iconButton(c, Icon.UP, L.t("Tambah file untuk HP lain"), Ui.Kind.PRIMARY, 48) { pickFiles() }
        shareCard.addView(addBtn, Ui.lp(c, t = 10))
        // 4.2.4: satu arah per layar. Dari tab Terima tanpa "Tambah file"; dari Kirim tanpa kartu masuk
        // (kalau teman tetap mengirim balik, file masuk ke tab Terima › Baru masuk, ada titik merah).
        if (!recvMode) col.addView(shareCard, Ui.lp(c, t = 12))

        // 4.2.3: yang masuk dari teman tercatat di daftar yang sama dengan tab Terima (tidak ada daftar kedua di sini)
        val recvCard = Ui.card(c, pad = 14)
        recvCount = Ui.text(c, "", 14f, true)
        recvCard.addView(recvCount)
        recvCard.addView(Ui.button(c, L.t("Lihat yang masuk"), Ui.Kind.OUTLINE, 44) {
            startActivity(Intent(this, ReceivedActivity::class.java))
        }, Ui.lp(c, t = 10))
        if (recvMode) col.addView(recvCard, Ui.lp(c, t = 12))


        if (savedInstanceState == null) {
            intent.getStringArrayListExtra("files")?.let { pendingFiles.addAll(it) }
            val pick = intent.getBooleanExtra("pick", false)
            if (Host.server == null) turnOn()
            if (pick) pickFiles()
        }
        refresh()
    }

    private fun turnOn() {
        HostService.start(this)
        step = 1
        shownKey = ""
        requestHotspot()
    }

    private fun turnOff() {
        HostService.stop(this)
        if (Prefs.sendTo == "qr") Prefs.sendTo = "pc"
        Hotspot.stop()
        finish()
    }

    /** Nyalakan hotspot khusus (minta izin dulu bila perlu). Tidak perlu bila hotspot biasa sudah menyala. */
    private fun requestHotspot() {
        if (Net.hotspotOn() || !Hotspot.supported()) return
        val need = Hotspot.permissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) {
            requestPermissions(need.toTypedArray(), 21)
            return
        }
        Hotspot.start(this) { shownKey = ""; refresh() }
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 21) return
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            Hotspot.start(this) { shownKey = ""; refresh() }
        } else {
            Hotspot.error = L.t("Izin ditolak, jadi HP ini tidak bisa membuat Wi-Fi sendiri.")
        }
        refresh()
    }

    private fun pickFiles(code: Int = 9) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(i, code)
    }

    private fun ago(ms: Long): String {
        val d = (System.currentTimeMillis() - ms) / 1000
        return when {
            d < 45 -> L.t("baru saja")
            d < 3600 -> L.f("{} mnt lalu", d / 60)
            else -> L.f("{} jam lalu", d / 3600)
        }
    }

    /** Baris file kecil: ikon jenis file, nama, keterangan. */
    private fun fileLine(c: Context, name: String, sub: String): View {
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = Ui.dp(c, 52) }
        val mime = FileSaver.mimeOf(name)
        val ic = when {
            mime.startsWith("image/") -> Icon.IMAGE
            mime.startsWith("video/") -> Icon.PLAY
            else -> Icon.FILE
        }
        row.addView(android.widget.FrameLayout(c).apply {
            background = Ui.rounded(c, Ui.SOFT, 10)
            addView(IconView(c, ic, Ui.ACCENT, 18, 2f), android.widget.FrameLayout.LayoutParams(Ui.dp(c, 18), Ui.dp(c, 18), Gravity.CENTER))
        }, LinearLayout.LayoutParams(Ui.dp(c, 38), Ui.dp(c, 38)).apply { rightMargin = Ui.dp(c, 12) })
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(Ui.text(c, name, 14f, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
        col.addView(Ui.text(c, sub, 12f, false, Ui.MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        row.addView(col, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        return row
    }

    /** Tamu lewat browser di kartu berbagi: nama, aktif/terakhir, jumlah file. */
    private fun fillGuests(gs: List<Guest>) {
        val fmt = java.text.SimpleDateFormat("HH.mm", java.util.Locale.getDefault())
        fun st(g: Guest) = (if (g.active) "aktif" else L.t("terakhir ") + fmt.format(java.util.Date(g.last))) +
            (if (g.sent > 0) L.f(" · kirim {} file", g.sent) else "") + (if (g.got > 0) L.f(" · ambil {} file", g.got) else "")
        val sig = gs.joinToString("|") { it.name + st(it) }
        if (sig == guestSig) return
        guestSig = sig
        val c: Context = this
        guestBox.removeAllViews()
        guestBox.visibility = if (gs.isEmpty()) View.GONE else View.VISIBLE
        for (g in gs) {
            val r = LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = Ui.dp(c, 52)
            }
            r.addView(android.widget.FrameLayout(c).apply {
                background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(if (g.active) Ui.ACCENT else Ui.FIELD) }
                addView(IconView(c, Icon.PHONE, if (g.active) android.graphics.Color.WHITE else Ui.ACCENT, 18, 2f), android.widget.FrameLayout.LayoutParams(Ui.dp(c, 18), Ui.dp(c, 18), Gravity.CENTER))
            }, LinearLayout.LayoutParams(Ui.dp(c, 36), Ui.dp(c, 36)).apply { rightMargin = Ui.dp(c, 12) })
            val t = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
            t.addView(Ui.text(c, g.name, 14f, true))
            t.addView(Ui.text(c, st(g), 12f, false, Ui.MUTED))
            r.addView(t, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            guestBox.addView(r)
        }
    }

    private fun fillLists(srv: HostServer?) {
        val c: Context = this
        val shared = srv?.shared?.toList() ?: emptyList()
        val recv = srv?.receivedList?.toList() ?: emptyList()
        val waiting = pendingUris.size + pendingFiles.size
        val sig = shared.joinToString("|") { it.name + ":" + it.taken } + "#" + recv.joinToString("|") { it.name + ":" + ago(it.time) } + "#$waiting#${srv != null}"
        if (sig == listSig) return
        listSig = sig
        sharedList.removeAllViews()
        sharedCount.text = if (shared.isEmpty()) "" else L.f("{} file", shared.size)
        if (shared.isEmpty()) {
            sharedList.addView(Ui.text(c, when {
                waiting > 0 -> L.f("{} file menunggu host menyala...", waiting)
                srv == null -> L.t("Nyalakan saklar, lalu pilih file apa saja untuk diambil teman.")
                else -> L.t("Belum ada. Tambahkan foto, video, PDF, atau file lain.")
            }, 13f, false, Ui.MUTED), Ui.lp(c, t = 4))
        }
        for ((i, f) in shared.take(6).withIndex()) {
            if (i > 0) sharedList.addView(View(c).apply { setBackgroundColor(Ui.DIVIDER) }, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1)))
            sharedList.addView(fileLine(c, f.name, Xfer.size(f.size) + if (f.taken > 0) L.f(" · diambil {}×", f.taken) else L.t(" · belum diambil")), Ui.lp(c))
        }
        if (shared.size > 6) sharedList.addView(Ui.text(c, L.f("dan {} file lagi", shared.size - 6), 12f, false, Ui.MUTED), Ui.lp(c, t = 4))

        recvCount.text = if (recv.isEmpty()) L.t("Belum ada file masuk dari teman.") else L.f("{} file masuk dari teman · tersimpan di Galeri / Download › DropBridge", recv.size)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 9 || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (k in 0 until clip.itemCount) uris.add(clip.getItemAt(k).uri)
        } else {
            data.data?.let { uris.add(it) }
        }
        for (u in uris) {
            try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { /* izin sementara cukup */ }
        }
        pendingUris.addAll(uris)
        refresh()
        if (uris.isNotEmpty()) Toast.makeText(this, L.f("{} file siap diambil. Minta teman scan QR.", uris.size), Toast.LENGTH_LONG).show()
    }

    private fun setStepTab(t: TextView, on: Boolean) {
        val c: Context = this
        t.background = if (on) Ui.rounded(c, Ui.CARD, 11) else null
        t.setTextColor(if (on) Ui.HERO else Ui.HERO_SOFT)
    }

    private fun refresh() {
        val srv = Host.server
        Ui.setChip(scr.chip, "")

        if (srv == null) {
            shareSub.text = L.t("Menyalakan…")
            warn.visibility = View.GONE
            hero.visibility = View.GONE
            addBtn.visibility = View.GONE
            fillLists(null)
            fillGuests(emptyList())
            shownKey = ""
            return
        }
        hero.visibility = View.VISIBLE

        // File yang menunggu host siap
        if (pendingUris.isNotEmpty()) {
            for (u in pendingUris) srv.addShared(u)
            pendingUris.clear()
        }
        if (pendingFiles.isNotEmpty()) {
            for (p in pendingFiles) srv.addSharedFile(java.io.File(p))
            pendingFiles.clear()
        }

        val gs = srv.guests()
        shareSub.text = (if (gs.isEmpty()) L.f("Menunggu teman… · kode {}", srv.code) else L.f("✓ {} HP tersambung · ", gs.size) + gs.joinToString { it.name }) + L.t("\nBerhenti saat menekan Selesai")
        addBtn.visibility = View.VISIBLE
        qr.visibility = View.VISIBLE

        // Wi-Fi/hotspot dulu; Tailscale hanya bila tidak ada jaringan lain (HP teman perlu Tailscale juga)
        val ips = Net.lanIps().ifEmpty { listOfNotNull(Net.tailscaleIp()) }
        if (chosen >= ips.size) chosen = 0
        val ip = ips.getOrNull(chosen)
        val wifiStep = Hotspot.active
        if (!wifiStep) step = 2

        // Peringatan hotspot
        val showWarn = !wifiStep && !Net.hotspotOn()
        warn.visibility = if (showWarn) View.VISIBLE else View.GONE
        if (showWarn) {
            warnText.text = when {
                Hotspot.starting -> L.t("Membuat Wi-Fi dari HP ini…")
                Hotspot.error.isNotEmpty() -> L.f("{}\nBisa juga lewat Wi-Fi yang sama, atau nyalakan hotspot dari Pengaturan HP lalu teman menyambung ke situ.", Hotspot.error)
                else -> L.t("Lewat Wi-Fi kantor, HP teman kadang tidak bisa membuka alamat ini. Bila gagal, ketuk Coba buat Wi-Fi lagi.")
            }
            retryBtn.visibility = if (Hotspot.supported() && !Hotspot.starting) View.VISIBLE else View.GONE
        }

        stepRow.visibility = if (wifiStep) View.VISIBLE else View.GONE
        setStepTab(step1, step == 1)
        setStepTab(step2, step == 2)
        joinedBtn.visibility = if (wifiStep && step == 1) View.VISIBLE else View.GONE

        val link = if (ip != null) "http://$ip:${srv.port}/?k=${srv.code}" else ""
        val key = "$step|${Hotspot.ssid}|$link"
        if (key != shownKey) {
            shownKey = key
            if (step == 1 && wifiStep) {
                qr.matrix = QrCode.encode(Hotspot.wifiQr())
                qrTitle.text = L.t("Tidak ada Wi-Fi bersama: HP ini membuat Wi-Fi sendiri")
                qrHint.text = L.f("Scan dengan kamera HP teman → ketuk Sambungkan. Nama Wi-Fi: {}. Tanpa kuota internet.", Hotspot.ssid)
            } else if (link.isNotEmpty()) {
                qr.matrix = QrCode.encode(link)
                qrTitle.text = L.t("Buka kamera di HP teman, arahkan ke kotak ini")
                qrHint.text = (if (wifiStep) L.f("HP teman harus sudah masuk Wi-Fi {}.", Hotspot.ssid) else L.t("Atau buka alamat di bawah, lalu ketik kodenya.")) +
                    if (ip != null && Net.isTailscale(ip)) L.t("\nLewat Tailscale: HP teman perlu Tailscale juga.") else ""
            } else {
                qr.matrix = null
                qrTitle.text = L.t("Belum ada jaringan")
                qrHint.text = L.t("Nyalakan hotspot atau sambungkan Wi-Fi.")
            }
        }
        codeView.text = L.f("Kode {}", srv.code)
        addrView.text = if (ip != null) "$ip:${srv.port}" else ""
        addrView.setOnClickListener { if (ips.size > 1) { chosen = (chosen + 1) % ips.size; shownKey = ""; refresh() } }

        fillLists(srv)
        fillGuests(gs)
    }

    private var shownSubText = ""
    private fun setSub(t: String, dot: Int) {
        if (t == shownSubText) return
        shownSubText = t
        val sp = android.text.SpannableString("● $t")
        sp.setSpan(android.text.style.ForegroundColorSpan(dot), 0, 1, 0)
        scr.subtitle.text = sp
        scr.subtitle.visibility = View.VISIBLE
    }

    override fun onResume() {
        super.onResume()
        if (Ui.themeStale(this, builtDark)) { recreate(); return }
        Beat.kick()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }
}