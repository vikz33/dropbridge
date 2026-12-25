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
    private lateinit var recvList: LinearLayout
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
        Ui.text(c, label, 14f, true, Ui.INDIGO_SOFT).apply {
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
        scr = Ui.screen(this, if (recvMode) "Terima dari HP tanpa aplikasi" else "Ke HP tanpa aplikasi", null, back = true)
        builtDark = Ui.dark
        val col = scr.content

        // Satu kalimat untuk orang awam, lalu QR besar
        col.addView(Ui.text(c, if (recvMode) "Teman scan QR dengan kamera, lalu ketuk Kirim di halaman yang terbuka. Tanpa internet, tanpa pasang apa pun."
            else "Teman cukup scan QR dengan kamera. Tanpa internet, tanpa pasang apa pun. iPhone juga bisa.", 14f, false, Ui.MUTED), Ui.lp(c, b = 4))
        val sw = Ui.card(c)
        val swRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val swText = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        swText.addView(Ui.text(c, "Berbagi aktif", 16f, true))
        shareSub = Ui.text(c, "Menyalakan…", 13f, false, Ui.MUTED)
        swText.addView(shareSub)
        swRow.addView(swText, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        swRow.addView(Ui.button(c, "Selesai", Ui.Kind.OUTLINE, 40) { turnOff() }.apply { textSize = 14f })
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
        retryBtn = Ui.button(c, "Coba buat Wi-Fi lagi", Ui.Kind.OUTLINE, 44) { requestHotspot() }
        wb.addView(retryBtn, Ui.lp(c, b = 8))
        wb.addView(Ui.button(c, "Buka Pengaturan HP", Ui.Kind.OUTLINE, 44) {
            try { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
            catch (e: Exception) { Toast.makeText(this, "Buka pengaturan hotspot dari menu Pengaturan HP", Toast.LENGTH_LONG).show() }
        }, Ui.lp(c))
        warn.addView(wb, Ui.lp(c, t = 10))
        col.addView(warn, Ui.lp(c, t = 12))


        // Kartu QR
        hero = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.rounded(c, Ui.INDIGO_DEEP, 24)
            setPadding(Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 18))
        }
        stepRow = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(c, Color.argb(26, 255, 255, 255), 14)
            setPadding(Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4))
        }
        step1 = stepTab(c, "1 · Masuk Wi-Fi HP ini", 1)
        step2 = stepTab(c, "2 · Buka file", 2)
        stepRow.addView(step1, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        stepRow.addView(step2, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        hero.addView(stepRow, Ui.lp(c, b = 12))
        qr = QrView(c)
        hero.addView(qr, Ui.lp(c, Ui.WRAP, Ui.WRAP))
        qrTitle = Ui.text(c, "", 15f, true, Ui.WHITE).apply { gravity = Gravity.CENTER }
        hero.addView(qrTitle, Ui.lp(c, t = 12))
        qrHint = Ui.text(c, "", 13f, false, Color.parseColor("#C7D2FE")).apply { gravity = Gravity.CENTER }
        hero.addView(qrHint, Ui.lp(c, t = 4))
        val info = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        codeView = Ui.text(c, "", 15f, true, Ui.WHITE).apply { background = Ui.rounded(c, Color.argb(30, 255, 255, 255), 10); setPadding(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6)) }
        addrView = Ui.text(c, "", 15f, true, Ui.WHITE).apply { background = Ui.rounded(c, Color.argb(30, 255, 255, 255), 10); setPadding(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6)) }
        info.addView(codeView)
        info.addView(addrView, Ui.lp(c, Ui.WRAP, Ui.WRAP, l = 8))
        hero.addView(info, Ui.lp(c, Ui.WRAP, Ui.WRAP, t = 12))
        // HP ini tidak bisa tahu kapan teman masuk Wi-Fi-nya: teman/pemilik cukup ketuk ini
        joinedBtn = Ui.button(c, "Teman sudah masuk Wi-Fi → langkah 2", Ui.Kind.SOFT, 44) { step = 2; shownKey = ""; refresh() }.apply { textSize = 14f }
        hero.addView(joinedBtn, Ui.lp(c, t = 12))
        col.addView(hero, Ui.lp(c, t = 12))
        col.addView(Ui.text(c, "Sering berbagi? Pasang aplikasinya →", 14f, true, Ui.ACCENT).apply {
            minimumHeight = Ui.dp(c, 44); gravity = Gravity.CENTER; isClickable = true; isFocusable = true
            setOnClickListener {
                android.app.AlertDialog.Builder(this@ShareActivity).setTitle("Pasang DropBridge di HP teman")
                    .setMessage("HP Android: di halaman yang terbuka setelah scan QR, ketuk \"Pasang DropBridge (Android)\". Aplikasi diambil langsung dari HP ini, tanpa internet.\n\nSetelah terpasang, dua HP saling menemukan sendiri di tab Perangkat, tanpa QR lagi.\n\niPhone: tetap lewat browser.")
                    .setPositiveButton("Oke", null).show()
            }
        }, Ui.lp(c, t = 4))

        // File yang dibagikan ke HP lain
        val shareCard = Ui.card(c, pad = 14)
        val sh = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sharedTitle = Ui.text(c, "Dibagikan ke HP lain", 15f, true)
        sh.addView(sharedTitle, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        sharedCount = Ui.text(c, "", 13f, false, Ui.MUTED)
        sh.addView(sharedCount)
        shareCard.addView(sh)
        sharedList = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        shareCard.addView(sharedList, Ui.lp(c, t = 4))
        addBtn = Ui.iconButton(c, Icon.UP, "Tambah file untuk HP lain", Ui.Kind.INDIGO, 48) { pickFiles() }
        shareCard.addView(addBtn, Ui.lp(c, t = 10))
        col.addView(shareCard, Ui.lp(c, t = 12))

        // File yang diterima dari HP lain (semua jenis file)
        val recvCard = Ui.card(c, pad = 14)
        val rh = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        rh.addView(Ui.text(c, "Diterima dari HP lain", 15f, true), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        recvCount = Ui.text(c, "", 13f, false, Ui.MUTED)
        rh.addView(recvCount)
        recvCard.addView(rh)
        recvList = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        recvCard.addView(recvList, Ui.lp(c, t = 4))
        recvCard.addView(Ui.text(c, "Foto dan video masuk ke Galeri › DropBridge. File lain (PDF, dokumen, ZIP, dll.) masuk ke Download › DropBridge.", 12f, false, Ui.MUTED), Ui.lp(c, t = 8))
        val ob = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        ob.addView(Ui.iconButton(c, Icon.IMAGE, "Galeri", Ui.Kind.OUTLINE, 44, 14f) { openGallery() }, Ui.lp(c, 0, Ui.WRAP, r = 5, weight = 1f))
        ob.addView(Ui.iconButton(c, Icon.DOWN, "Download", Ui.Kind.OUTLINE, 44, 14f) { openDownloads() }, Ui.lp(c, 0, Ui.WRAP, l = 5, weight = 1f))
        recvCard.addView(ob, Ui.lp(c, t = 10))
        col.addView(recvCard, Ui.lp(c, t = 12))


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
            Hotspot.error = "Izin ditolak, jadi HP ini tidak bisa membuat Wi-Fi sendiri."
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

    private fun openDownloads() {
        try {
            startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(this, "Buka aplikasi File, folder Download › DropBridge", Toast.LENGTH_LONG).show()
        }
    }

    private fun ago(ms: Long): String {
        val d = (System.currentTimeMillis() - ms) / 1000
        return when {
            d < 45 -> "baru saja"
            d < 3600 -> "${d / 60} mnt lalu"
            else -> "${d / 3600} jam lalu"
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
            background = Ui.rounded(c, Ui.INDIGO_SOFT, 10)
            addView(IconView(c, ic, Ui.INDIGO, 18, 2f), android.widget.FrameLayout.LayoutParams(Ui.dp(c, 18), Ui.dp(c, 18), Gravity.CENTER))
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
        fun st(g: Guest) = (if (g.active) "aktif" else "terakhir " + fmt.format(java.util.Date(g.last))) +
            (if (g.sent > 0) " · kirim ${g.sent} file" else "") + (if (g.got > 0) " · ambil ${g.got} file" else "")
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
                background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(if (g.active) Ui.INDIGO else Ui.FIELD) }
                addView(IconView(c, Icon.PHONE, if (g.active) android.graphics.Color.WHITE else Ui.INDIGO, 18, 2f), android.widget.FrameLayout.LayoutParams(Ui.dp(c, 18), Ui.dp(c, 18), Gravity.CENTER))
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
        sharedCount.text = if (shared.isEmpty()) "" else "${shared.size} file"
        if (shared.isEmpty()) {
            sharedList.addView(Ui.text(c, when {
                waiting > 0 -> "$waiting file menunggu host menyala..."
                srv == null -> "Nyalakan saklar, lalu pilih file apa saja untuk diambil teman."
                else -> "Belum ada. Tambahkan foto, video, PDF, atau file lain."
            }, 13f, false, Ui.MUTED), Ui.lp(c, t = 4))
        }
        for ((i, f) in shared.take(6).withIndex()) {
            if (i > 0) sharedList.addView(View(c).apply { setBackgroundColor(Ui.DIVIDER) }, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1)))
            sharedList.addView(fileLine(c, f.name, Xfer.size(f.size) + if (f.taken > 0) " · diambil ${f.taken}×" else " · belum diambil"), Ui.lp(c))
        }
        if (shared.size > 6) sharedList.addView(Ui.text(c, "dan ${shared.size - 6} file lagi", 12f, false, Ui.MUTED), Ui.lp(c, t = 4))

        recvList.removeAllViews()
        recvCount.text = if (recv.isEmpty()) "" else "${recv.size} file"
        if (recv.isEmpty()) {
            recvList.addView(Ui.text(c, "Belum ada file dari HP lain.", 13f, false, Ui.MUTED), Ui.lp(c, t = 4))
        }
        for ((i, f) in recv.take(5).withIndex()) {
            if (i > 0) recvList.addView(View(c).apply { setBackgroundColor(Ui.DIVIDER) }, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1)))
            recvList.addView(fileLine(c, f.name, "${Xfer.size(f.size)} · ${f.where} · ${ago(f.time)}"), Ui.lp(c))
        }
        if (recv.size > 5) recvList.addView(Ui.text(c, "dan ${recv.size - 5} file lagi", 12f, false, Ui.MUTED), Ui.lp(c, t = 4))
    }

    private fun openGallery() {
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY))
        } catch (e: Exception) {
            Toast.makeText(this, "Buka aplikasi Galeri, album DropBridge", Toast.LENGTH_LONG).show()
        }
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
        if (uris.isNotEmpty()) Toast.makeText(this, "${uris.size} file siap diambil. Minta teman scan QR.", Toast.LENGTH_LONG).show()
    }

    private fun setStepTab(t: TextView, on: Boolean) {
        val c: Context = this
        t.background = if (on) Ui.rounded(c, Ui.CARD, 11) else null
        t.setTextColor(if (on) Ui.INDIGO_DEEP else Ui.INDIGO_SOFT)
    }

    private fun refresh() {
        val srv = Host.server
        Ui.setChip(scr.chip, "")

        if (srv == null) {
            shareSub.text = "Menyalakan…"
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
        shareSub.text = (if (gs.isEmpty()) "Menunggu teman… · kode ${srv.code}" else "✓ ${gs.size} HP tersambung · " + gs.joinToString { it.name }) + "\nBerhenti saat menekan Selesai"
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
                Hotspot.starting -> "Membuat Wi-Fi dari HP ini…"
                Hotspot.error.isNotEmpty() -> "${Hotspot.error}\nBisa juga lewat Wi-Fi yang sama, atau nyalakan hotspot dari Pengaturan HP lalu teman menyambung ke situ."
                else -> "Lewat Wi-Fi kantor, HP teman kadang tidak bisa membuka alamat ini. Bila gagal, ketuk Coba buat Wi-Fi lagi."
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
                qrTitle.text = "Tidak ada Wi-Fi bersama: HP ini membuat Wi-Fi sendiri"
                qrHint.text = "Scan dengan kamera HP teman → ketuk Sambungkan. Nama Wi-Fi: ${Hotspot.ssid}. Tanpa kuota internet."
            } else if (link.isNotEmpty()) {
                qr.matrix = QrCode.encode(link)
                qrTitle.text = "Buka kamera di HP teman, arahkan ke kotak ini"
                qrHint.text = (if (wifiStep) "HP teman harus sudah masuk Wi-Fi ${Hotspot.ssid}." else "Atau buka alamat di bawah, lalu ketik kodenya.") +
                    if (ip != null && Net.isTailscale(ip)) "\nLewat Tailscale: HP teman perlu Tailscale juga." else ""
            } else {
                qr.matrix = null
                qrTitle.text = "Belum ada jaringan"
                qrHint.text = "Nyalakan hotspot atau sambungkan Wi-Fi."
            }
        }
        codeView.text = "Kode ${srv.code}"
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