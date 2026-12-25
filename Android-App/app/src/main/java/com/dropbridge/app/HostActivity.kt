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

/** Menggambar kode QR. */
class QrView(ctx: Context, private val sizeDp: Int = 210) : View(ctx) {
    var matrix: Array<BooleanArray>? = null
        set(v) { field = v; invalidate() }
    private val paint = Paint()

    override fun onMeasure(w: Int, h: Int) {
        val s = (sizeDp * resources.displayMetrics.density).toInt()
        setMeasuredDimension(s, s)
    }

    override fun onDraw(c: Canvas) {
        val m = matrix ?: return
        paint.color = Color.WHITE
        c.drawRoundRect(android.graphics.RectF(0f, 0f, width.toFloat(), height.toFloat()), 18f * resources.displayMetrics.density, 18f * resources.displayMetrics.density, paint)
        val quiet = 3
        val cell = width.toFloat() / (m.size + quiet * 2)
        paint.color = Color.BLACK
        for (y in m.indices) for (x in m.indices) {
            if (m[y][x]) c.drawRect((x + quiet) * cell, (y + quiet) * cell, (x + quiet + 1) * cell, (y + quiet + 1) * cell, paint)
        }
    }
}

/**
 * Tab Ekosistem: HP ini jadi host. Hotspot khusus menyala otomatis, lalu teman scan
 * QR Wi-Fi (langkah 1) dan QR halaman (langkah 2). Bila hotspot khusus gagal,
 * teman memakai hotspot biasa atau Wi-Fi yang sama, dan cukup satu QR.
 */
class HostActivity : Activity() {

    private var builtDark = false

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var scr: Screen
    private lateinit var toggle: Switch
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
    private lateinit var offCard: LinearLayout
    private lateinit var sharedTitle: TextView
    private lateinit var sharedCount: TextView
    private lateinit var sharedList: LinearLayout
    private lateinit var recvCount: TextView
    private lateinit var recvList: LinearLayout
    private lateinit var addBtn: View
    private lateinit var orbit: OrbitMap
    private lateinit var pcRow: LinearLayout
    private lateinit var pcView: TextView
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
        scr = Ui.screen(this, "Perangkat", null, back = false, nav = Ui.TAB_HOST)
        builtDark = Ui.dark
        val col = scr.content

        // ---------- 4.1: daftar berkelompok (Tepercaya / Sekitar), peta tata surya hanya pilihan ----------
        val meRow = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rounded(c, Ui.FIELD, 12)
            setPadding(Ui.dp(c, 14), Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 6))
        }
        meRow.addView(IconView(c, Icon.WIFI, Ui.ACCENT, 18, 2f), LinearLayout.LayoutParams(Ui.dp(c, 18), Ui.dp(c, 18)).apply { rightMargin = Ui.dp(c, 8) })
        meRow.addView(Ui.text(c, "HP ini terlihat sebagai ${Net.deviceName()}", 14f, false, Ui.MUTED), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        mapBtn = Ui.text(c, "", 14f, true, Ui.ACCENT).apply {
            minimumHeight = Ui.dp(c, 44); gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 10), 0)
            isClickable = true; isFocusable = true
            setOnClickListener { Prefs.put("showMap", if (Prefs.get("showMap") == "1") "0" else "1"); applyMap() }
        }
        meRow.addView(mapBtn)
        col.addView(meRow, Ui.lp(c, b = 12))
        orbit = OrbitMap(this) { refresh() }
        col.addView(orbit.root, Ui.lp(c, b = 16))
        trustedCap = Ui.caption(c, "Tepercaya").apply { setPadding(Ui.dp(c, 6), 0, 0, Ui.dp(c, 6)) }
        col.addView(trustedCap)
        trustedBox = Ui.group(c, emptyList())
        col.addView(trustedBox, Ui.lp(c, b = 16))
        phoneCap = Ui.caption(c, "HP lain").apply { setPadding(Ui.dp(c, 6), 0, 0, Ui.dp(c, 6)) }
        col.addView(phoneCap)
        phoneBox = Ui.group(c, emptyList())
        col.addView(phoneBox, Ui.lp(c, b = 16))
        val nearHead = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        nearHead.addView(Ui.caption(c, "Sekitar · belum dikenal").apply { setPadding(Ui.dp(c, 6), 0, 0, 0) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        nearHead.addView(Ui.text(c, "Cari lagi", 14f, true, Ui.ACCENT).apply {
            minimumHeight = Ui.dp(c, 40); gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 6), 0)
            isClickable = true; isFocusable = true; setOnClickListener { search() }
        })
        col.addView(nearHead, Ui.lp(c, b = 4))
        nearBox = Ui.group(c, emptyList())
        col.addView(nearBox, Ui.lp(c, b = 16))

        // ---------- Isi alamat manual (bila laptop tidak ketemu otomatis) ----------
        pcRow = Ui.card(c, pad = 0)
        val top = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12))
        }
        top.addView(android.widget.FrameLayout(c).apply {
            background = Ui.rounded(c, Ui.SOFT, 12)
            addView(IconView(c, Icon.LAPTOP, Ui.ACCENT, 22, 2f), android.widget.FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
        }, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)).apply { rightMargin = Ui.dp(c, 12) })
        pcView = Ui.text(c, "", 14f, false, Ui.INK)
        top.addView(pcView, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        top.addView(Ui.button(c, "Ganti", Ui.Kind.OUTLINE, 40) {
            PcPicker.open(this) { Conn.connect(this); refresh() }
        }.apply { textSize = 14f }, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.dp(c, 8) })
        top.visibility = View.GONE  // 4.1: laptop tujuan dipilih di daftar Tepercaya di atas
        pcRow.addView(top)
        // Isi manual dilipat: hanya bila laptop tidak ketemu otomatis
        val manual = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), Ui.dp(c, 14))
            visibility = View.GONE
        }
        val manChev = IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f).apply { rotation = 90f }
        val manRow = Ui.settingRow(c, "Isi alamat manual", "Bila laptop tidak ketemu otomatis", manChev) {
            val open = manual.visibility != View.VISIBLE
            manual.visibility = if (open) View.VISIBLE else View.GONE
            manChev.rotation = if (open) 270f else 90f
        }
        pcRow.addView(manRow)
        manual.addView(Ui.text(c, "PIN", 12f, true, Ui.MUTED))
        val pinEdit = Ui.input(c, "PIN dari laptop (Pengaturan › PIN)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD, Prefs.pin)
        manual.addView(pinEdit, Ui.lp(c, t = 4))
        manual.addView(Ui.text(c, "Alamat laptop (opsional)", 12f, true, Ui.MUTED), Ui.lp(c, t = 10))
        val addrEdit = Ui.input(c, "mis. 192.168.1.19", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, Prefs.server.removePrefix("http://"))
        manual.addView(addrEdit, Ui.lp(c, t = 4))
        manual.addView(Ui.text(c, if (Prefs.remoteServer.isNotEmpty())
            "Dari luar jaringan: ${Prefs.remoteServer} (Tailscale), dipakai sendiri bila Wi-Fi laptop tidak terjangkau."
        else
            "Dari luar jaringan: pasang Tailscale di laptop dan HP (akun sama), lalu sambungkan sekali lewat Wi-Fi.", 12f, false, Ui.MUTED), Ui.lp(c, t = 8))
        manual.addView(Ui.button(c, "Sambungkan", Ui.Kind.PRIMARY, 48) {
            val pin = pinEdit.text.toString().trim()
            val addr = addrEdit.text.toString().trim()
            val newAddr = if (addr.isNotEmpty()) Conn.normalize(addr) else ""
            if (newAddr.isNotEmpty() && newAddr != Prefs.server) {
                // Alamat lain = bisa jadi laptop lain: simpan yang lama di daftar, mulai yang baru
                Pcs.saveActive()
                Prefs.pcId = ""; Prefs.pcOs = ""; Prefs.pcName = ""; Prefs.token = ""; Prefs.remoteServer = ""
                Prefs.server = newAddr
            }
            if (pin.isNotEmpty() && pin != Prefs.pin) { Prefs.pin = pin; Prefs.token = "" }
            Toast.makeText(this, "Menyambungkan...", Toast.LENGTH_SHORT).show()
            Conn.connect(this, rescan = addr.isEmpty()) { addrEdit.setText(it.removePrefix("http://")) }
        }, Ui.lp(c, t = 12))
        pcRow.addView(manual)
        col.addView(pcRow, Ui.lp(c, b = 16))

        // ---------- HP lain ----------
        col.addView(Ui.caption(c, "Browser tanpa aplikasi").apply { setPadding(Ui.dp(c, 6), 0, 0, Ui.dp(c, 6)) })
        val sw = Ui.card(c)
        val swRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val swText = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        swText.addView(Ui.text(c, "Berbagi dengan HP lain", 16f, true))
        shareSub = Ui.text(c, "HP teman dan PC bisa masuk lewat browser", 13f, false, Ui.MUTED)
        swText.addView(shareSub)
        swRow.addView(swText, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        toggle = Switch(c).apply {
            contentDescription = "Berbagi dengan HP lain"
            setOnCheckedChangeListener { _, on ->
                if (updating) return@setOnCheckedChangeListener
                if (on) turnOn() else turnOff()
            }
        }
        swRow.addView(toggle)
        sw.addView(swRow)
        guestBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        sw.addView(guestBox, Ui.lp(c, t = 10))
        col.addView(sw, Ui.lp(c))

        // Peringatan bila hotspot belum menyala
        warn = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(c, Ui.AMBER_BG, 16)
            setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12))
            visibility = View.GONE
        }
        warnText = Ui.text(c, "", 13f, false, Ui.AMBER_TX)
        warn.addView(warnText)
        val wb = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        retryBtn = Ui.button(c, "Coba hotspot otomatis", Ui.Kind.OUTLINE, 40) { requestHotspot() }
        wb.addView(retryBtn, Ui.lp(c, Ui.WRAP, Ui.WRAP, r = 8))
        wb.addView(Ui.button(c, "Pengaturan hotspot", Ui.Kind.OUTLINE, 40) {
            try { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
            catch (e: Exception) { Toast.makeText(this, "Buka pengaturan hotspot dari menu Pengaturan HP", Toast.LENGTH_LONG).show() }
        }, Ui.lp(c, Ui.WRAP, Ui.WRAP))
        warn.addView(wb, Ui.lp(c, t = 10))
        col.addView(warn, Ui.lp(c, t = 12))

        // Saat host mati: penjelasan singkat, bukan kartu QR kosong
        offCard = Ui.card(c)
        offCard.addView(Ui.text(c, "Berbagi tanpa aplikasi", 15f, true))
        for ((n, t) in listOf("1" to "Nyalakan saklar di atas. HP ini membuat hotspot sendiri, tidak butuh internet atau kuota.",
                              "2" to "Teman scan QR dengan kamera, iPhone juga bisa.",
                              "3" to "Teman kirim atau ambil file apa saja: foto, video, PDF, dokumen.")) {
            val r = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            r.addView(Ui.text(c, n, 13f, true, Ui.INDIGO_INK).apply { gravity = Gravity.CENTER; background = Ui.rounded(c, Ui.INDIGO_SOFT, 999) },
                LinearLayout.LayoutParams(Ui.dp(c, 28), Ui.dp(c, 28)).apply { rightMargin = Ui.dp(c, 12) })
            r.addView(Ui.text(c, t, 14f, false, Ui.INK), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            offCard.addView(r, Ui.lp(c, t = 10))
        }
        col.addView(offCard, Ui.lp(c, t = 12))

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
        step1 = stepTab(c, "1. Sambung Wi-Fi", 1)
        step2 = stepTab(c, "2. Buka halaman", 2)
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
        col.addView(hero, Ui.lp(c, t = 12))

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
            if (intent.getBooleanExtra("start", false) && Host.server == null) turnOn()
            if (pendingFiles.isNotEmpty() || pick) {
                if (Host.server == null) turnOn()
                if (pick) pickFiles()
            }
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
        if (Prefs.sendTo == "qr") Prefs.sendTo = "pc"  // berbagi dimatikan: tab Kirim kembali ke laptop
        Hotspot.stop()
        step = 1
        shownKey = ""
        refresh()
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
            Hotspot.error = "Izin ditolak, jadi hotspot otomatis tidak bisa dibuat."
        }
        refresh()
    }

    // ---------- Daftar perangkat ----------
    private lateinit var mapBtn: TextView
    private lateinit var trustedCap: TextView
    private lateinit var trustedBox: LinearLayout
    private lateinit var nearBox: LinearLayout
    private lateinit var phoneCap: TextView
    private lateinit var phoneBox: LinearLayout
    private var found: List<Net.Found> = emptyList()
    private var searching = false
    private var lastSearch = 0L
    private var devKey = ""
    private var unknownTarget: Net.Found? = null

    private fun applyMap() {
        val on = Prefs.get("showMap") == "1"
        orbit.root.visibility = if (on) View.VISIBLE else View.GONE
        mapBtn.text = if (on) "Sembunyikan peta" else "Tampilan peta"
    }

    private fun search() {
        if (searching) return
        searching = true
        lastSearch = System.currentTimeMillis()
        renderDevices(true)
        Thread {
            val r = try { Net.discoverAll(2, phones = true) } catch (e: Exception) { emptyList() }
            runOnUiThread { found = r; searching = false; renderDevices(true) }
        }.start()
    }

    private fun renderDevices(force: Boolean = false) {
        val c: Context = this
        val saved = Pcs.all().let { all -> if (Pcs.active().server.isNotEmpty() && Peer.hasLogin() && all.none { Pcs.isActive(it) }) listOf(Pcs.active()) + all else all }
        val queued = Queue.all().size
        val mates = Recv.mates().filter { it.kind != "laptop" }
        val key = listOf(saved.joinToString { it.id + it.server + it.label }, found.joinToString { it.id + it.base }, searching, queued, mates.joinToString { it.id + it.name },
            Beat.alive(), Prefs.pcId, Prefs.sendTo).joinToString("|")
        if (!force && key == devKey) return
        devKey = key
        trustedCap.text = "TEPERCAYA · ${saved.size}"
        val rows = ArrayList<View>()
        for (e in saved) {
            val f = found.firstOrNull { (e.id.isNotEmpty() && it.id == e.id) || it.base == e.server }
            val active = Pcs.isActive(e)
            val here = f != null || (active && Beat.alive())
            val how = if (Peer.codeOnly(e.id) != null) "kode" else "PIN"
            val sub = (if (active && Prefs.sendTo != "qr") "Tujuan kirim · " else "") +
                (if (here) "Wi-Fi · siap" else if (searching) "Mencari…" else "Tidak terjangkau") + " · disambung dengan $how"
            rows.add(DevRow.make(c, Icon.LAPTOP, here, e.label + if (e.os.isNotEmpty()) " · ${e.os}" else "", sub,
                if (active && queued > 0) "$queued antre" else null, null) { trustedMenu(e, f) })
        }
        if (rows.isEmpty()) rows.add(DevRow.empty(c, "Belum ada laptop. Sambungkan laptop di Sekitar supaya kiriman langsung diterima."))
        trustedBox.removeAllViews()
        rows.forEachIndexed { i, v -> if (i > 0) trustedBox.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1))); trustedBox.addView(v) }

        val known = saved.map { it.id }.filter { it.isNotEmpty() }.toSet()
        renderPhones(mates)
        val near = found.filter { it.kind == "laptop" && (it.id.isEmpty() || it.id !in known) && saved.none { s -> s.server == it.base && s.id.isEmpty() } }
        nearBox.removeAllViews()
        if (near.isEmpty()) {
            nearBox.addView(DevRow.empty(c, if (searching) "Mencari DropBridge di Wi-Fi ini…" else "Tidak ada laptop lain dengan DropBridge di Wi-Fi ini."))
        }
        near.forEachIndexed { i, f ->
            if (i > 0) nearBox.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1)))
            val name = f.host.ifEmpty { f.base.removePrefix("http://") }
            val sambung = Ui.button(c, "Sambung", Ui.Kind.SOFT, 40) { PairSheet.open(this, f) { Conn.connect(this); search() } }.apply { textSize = 14f }
            nearBox.addView(DevRow.make(c, Icon.LAPTOP, true, name + if (f.os.isNotEmpty()) " · ${f.os}" else "",
                "Wi-Fi" + (if (f.version.isNotEmpty()) " · DropBridge ${f.version}" else ""), null, sambung) { nearMenu(f) })
        }
    }

    /** 4.2: HP lain yang memakai aplikasi (ilustrasi "10"): Tepercaya dulu, lalu yang terlihat di Wi-Fi ini. */
    private fun renderPhones(mates: List<Recv.Mate>) {
        val c: Context = this
        val phones = found.filter { it.kind == "phone" }
        val rows = ArrayList<View>()
        for (m in mates) {
            val f = phones.firstOrNull { it.id == m.id } ?: if (m.addr.isNotEmpty()) Net.Found("http://${m.addr}", m.id, m.name, "Android", "", "phone") else null
            val here = phones.any { it.id == m.id }
            rows.add(DevRow.make(c, Icon.PHONE, here, m.name, (if (here) "Wi-Fi · siap" else if (searching) "Mencari…" else "Tidak terlihat sekarang") +
                " · kiriman langsung diterima", "Tepercaya".takeIf { false }, null) { phoneMenu(f, m) })
        }
        for (f in phones.filter { p -> mates.none { it.id == p.id } }) {
            val sambung = Ui.button(c, "Kirim", Ui.Kind.SOFT, 40) { unknownTarget = f; pickFiles(10) }.apply { textSize = 14f }
            rows.add(DevRow.make(c, Icon.PHONE, true, f.host, "Wi-Fi · belum dikenal · ditanya Terima/Tolak", null, sambung) { phoneMenu(f, null) })
        }
        phoneCap.text = "HP LAIN · ${rows.size}"
        if (rows.isEmpty()) rows.add(DevRow.empty(c, if (searching) "Mencari HP lain di Wi-Fi ini…" else "Tidak ada HP lain dengan DropBridge 4.2 di Wi-Fi ini."))
        phoneBox.removeAllViews()
        rows.forEachIndexed { i, v -> if (i > 0) phoneBox.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1))); phoneBox.addView(v) }
    }

    private fun phoneMenu(f: Net.Found?, m: Recv.Mate?) {
        val name = m?.name ?: f?.host ?: "HP"
        val opts = ArrayList<Pair<String, () -> Unit>>()
        if (f != null) opts.add((if (m != null) "Kirim file" else "Kirim file (HP itu ditanya Terima/Tolak)") to { unknownTarget = f; pickFiles(10) })
        if (f != null && m == null) opts.add("Sambung (sekali, lalu kiriman langsung diterima)" to { PairSheet.open(this, f) { search() } })
        if (m != null) opts.add("Putus" to {
            android.app.AlertDialog.Builder(this).setTitle("Putus dengan $name?")
                .setMessage("Kiriman dari $name akan ditanya lagi, dan sebaliknya.")
                .setPositiveButton("Putus") { _, _ ->
                    val base = f?.base ?: ""
                    Thread { if (base.isNotEmpty()) Peer.unpair(base, m.id); Recv.forgetMate(m.id); runOnUiThread { renderDevices(true) } }.start()
                }.setNegativeButton("Batal", null).show()
        })
        if (opts.isEmpty()) { Toast.makeText(this, "$name tidak terlihat di Wi-Fi ini.", Toast.LENGTH_SHORT).show(); return }
        android.app.AlertDialog.Builder(this).setTitle(name).setItems(opts.map { it.first }.toTypedArray()) { _, w -> opts[w].second() }.show()
    }

    private fun trustedMenu(e: PcEntry, f: Net.Found?) {
        val opts = ArrayList<Pair<String, () -> Unit>>()
        val pick = { if (!Pcs.isActive(e)) Pcs.switchTo(if (f != null) e.copy(server = f.base) else e); Prefs.sendTo = "pc"; Conn.connect(this) }
        opts.add("Kirim ke sini" to { pick(); Ui.goTab(this, Ui.TAB_SEND) })
        opts.add("Lihat isi" to { pick(); Ui.goTab(this, Ui.TAB_FILES) })
        opts.add("Putus" to {
            android.app.AlertDialog.Builder(this).setTitle("Putus dengan ${e.label}?")
                .setMessage("HP ini hilang dari daftar Tepercaya ${e.label}. Untuk tersambung lagi perlu kode sambung atau PIN.")
                .setPositiveButton("Putus") { _, _ ->
                    if (Pcs.isActive(e)) {
                        val base = Net.current.ifEmpty { Prefs.server }; val token = Prefs.token; val id = e.id
                        Thread { if (token.isNotEmpty()) Net.logout(base, token); Peer.unpair(base, id) }.start()
                        Pcs.forgetLogin(); Prefs.token = ""; Prefs.pin = ""
                    }
                    Pcs.forget(e)
                    renderDevices(true)
                }.setNegativeButton("Batal", null).show()
        })
        android.app.AlertDialog.Builder(this).setTitle(e.label).setItems(opts.map { it.first }.toTypedArray()) { _, w -> opts[w].second() }.show()
    }

    private fun nearMenu(f: Net.Found) {
        val name = f.host.ifEmpty { f.base.removePrefix("http://") }
        val opts = listOf<Pair<String, () -> Unit>>(
            "Sambung (sekali, lalu kirim tanpa ditanya)" to { PairSheet.open(this, f) { Conn.connect(this); search() } },
            "Kirim file sekali (laptop ditanya Terima/Tolak)" to { unknownTarget = f; pickFiles(10) },
        )
        android.app.AlertDialog.Builder(this).setTitle(name).setItems(opts.map { it.first }.toTypedArray()) { _, w -> opts[w].second() }.show()
    }

    /** Kirim sekali ke laptop belum dikenal: salin ke cache, tawarkan, tunggu Terima, kirim. */
    private fun sendUnknown(f: Net.Found, uris: List<Uri>) {
        val name = f.host.ifEmpty { f.base.removePrefix("http://") }
        val msg = Ui.text(this, "Menyiapkan file…", 15f, false, Ui.INK).apply { setPadding(Ui.dp(this@HostActivity, 24), Ui.dp(this@HostActivity, 12), Ui.dp(this@HostActivity, 24), 0) }
        var stop = false
        val dlg = android.app.AlertDialog.Builder(this).setTitle("Kirim ke $name").setView(msg)
            .setNegativeButton("Tutup") { _, _ -> stop = true }.setCancelable(false).show()
        Thread {
            val dir = java.io.File(cacheDir, "kirim-sekali").apply { deleteRecursively(); mkdirs() }
            try {
                val files = uris.mapIndexedNotNull { i, u ->
                    var nm = "file"
                    try {
                        contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                            if (cur.moveToFirst() && !cur.isNull(0)) nm = cur.getString(0)
                        }
                    } catch (e: Exception) { /* pakai nama awal */ }
                    val dst = java.io.File(dir, "$i")
                    val ok = try { contentResolver.openInputStream(u)?.use { ins -> dst.outputStream().use { ins.copyTo(it) } } != null } catch (e: Exception) { false }
                    if (ok) dst to nm else null
                }
                if (files.isEmpty()) throw java.io.IOException("File tidak bisa dibaca.")
                val phone = f.kind == "phone"
                val n = if (phone) Peer.sendTo(f.base, Peer.linkById(f.id), name, files) { t -> if (!stop) runOnUiThread { msg.text = t } }
                    else Peer.sendUnknown(f.base, files) { t -> if (!stop) runOnUiThread { msg.text = t } }
                runOnUiThread { msg.text = if (phone) "$n file terkirim ke $name." else "$n file terkirim ke $name, masuk folder Masuk." }
            } catch (e: Exception) {
                runOnUiThread { msg.text = e.message ?: "Gagal mengirim." }
            } finally { dir.deleteRecursively() }
            runOnUiThread { dlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.text = "Selesai" }
        }.start()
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
        if ((requestCode != 9 && requestCode != 10) || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (k in 0 until clip.itemCount) uris.add(clip.getItemAt(k).uri)
        } else {
            data.data?.let { uris.add(it) }
        }
        if (requestCode == 10) { unknownTarget?.let { sendUnknown(it, uris) }; unknownTarget = null; return }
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
        if (::orbit.isInitialized) orbit.tick()
        if (::nearBox.isInitialized) renderDevices()
        val srv = Host.server
        updating = true
        toggle.isChecked = srv != null
        updating = false

        Beat.tick()
        val line = Status.line
        val alive = Beat.alive()
        val pcn = Prefs.pcName.ifEmpty { Prefs.server.removePrefix("http://") }
        // Judul: status laptop (sama dengan halaman Kirim). Status berbagi ada di bagian HP lain.
        when {
            alive -> setSub(pcn + if (Net.viaRemote) " · lewat internet" else " · Wi-Fi", Ui.OK)
            line == Net.PENDING -> setSub("Menunggu izin dari $pcn", Ui.PENDING)
            !Peer.hasLogin() -> setSub("Belum tersambung ke laptop", Ui.PENDING)
            line.startsWith("Mencari") -> setSub("Mencari laptop...", Ui.MUTED)
            else -> setSub("$pcn tidak terjangkau${Beat.lastSeen()}", Ui.PENDING)
        }
        val pcText = when {
            alive -> "$pcn${if (Prefs.pcOs.isNotEmpty()) " · " + Prefs.pcOs else ""}\n" + (if (Net.viaRemote) "Lewat internet (Tailscale)" else "Wi-Fi yang sama") + (if (Prefs.role == "send") " · hanya kirim" else " · akses penuh")
            line == Net.PENDING -> "$pcn\nMenunggu izin. Tekan Izinkan di laptop."
            !Peer.hasLogin() -> "Belum tersambung\nKetuk Ganti untuk memilih laptop"
            else -> "$pcn\nTidak terjangkau${Beat.lastSeen()}"
        }
        if (pcView.text.toString() != pcText) {
            val sp = android.text.SpannableString(pcText)
            val nl = pcText.indexOf('\n')
            sp.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, nl, 0)
            sp.setSpan(android.text.style.ForegroundColorSpan(Ui.MUTED), nl, pcText.length, 0)
            pcView.text = sp
        }
        Ui.setChip(scr.chip, "")

        if (srv == null) {
            shareSub.text = "HP teman dan PC bisa masuk lewat browser"
            warn.visibility = View.GONE
            hero.visibility = View.GONE
            offCard.visibility = View.VISIBLE
            addBtn.visibility = View.GONE
            fillLists(null)
            fillGuests(emptyList())
            shownKey = ""
            return
        }
        hero.visibility = View.VISIBLE
        offCard.visibility = View.GONE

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
        shareSub.text = "Berbagi aktif · kode ${srv.code}" + if (gs.isNotEmpty()) " · ${gs.size} HP tamu" else ""
        addBtn.visibility = View.VISIBLE
        qr.visibility = View.VISIBLE

        val ips = Net.lanIps()
        if (chosen >= ips.size) chosen = 0
        val ip = ips.getOrNull(chosen)
        val wifiStep = Hotspot.active
        if (!wifiStep) step = 2

        // Peringatan hotspot
        val showWarn = !wifiStep && !Net.hotspotOn()
        warn.visibility = if (showWarn) View.VISIBLE else View.GONE
        if (showWarn) {
            warnText.text = when {
                Hotspot.starting -> "Menyalakan hotspot otomatis..."
                Hotspot.error.isNotEmpty() -> "${Hotspot.error}\nKalau HP teman tidak bisa membuka alamat di bawah, nyalakan hotspot biasa dan minta teman menyambung ke situ."
                else -> "Hotspot belum menyala. Lewat Wi-Fi kantor, HP lain sering tidak bisa membuka alamat ini."
            }
            retryBtn.visibility = if (Hotspot.supported() && !Hotspot.starting) View.VISIBLE else View.GONE
        }

        stepRow.visibility = if (wifiStep) View.VISIBLE else View.GONE
        setStepTab(step1, step == 1)
        setStepTab(step2, step == 2)

        val link = if (ip != null) "http://$ip:${srv.port}/?k=${srv.code}" else ""
        val key = "$step|${Hotspot.ssid}|$link"
        if (key != shownKey) {
            shownKey = key
            if (step == 1 && wifiStep) {
                qr.matrix = QrCode.encode(Hotspot.wifiQr())
                qrTitle.text = "Teman scan dengan kamera"
                qrHint.text = "Langsung tersambung ke Wi-Fi ${Hotspot.ssid} tanpa password. Setelah itu ketuk langkah 2."
            } else if (link.isNotEmpty()) {
                qr.matrix = QrCode.encode(link)
                qrTitle.text = "Teman scan untuk membuka halaman"
                qrHint.text = if (wifiStep) "Pastikan HP teman sudah tersambung ke ${Hotspot.ssid}." else "Atau buka alamat di bawah, lalu ketik kodenya."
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
        applyMap()
        orbit.start()
        if (System.currentTimeMillis() - lastSearch > 20_000) search() else renderDevices(true)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
        orbit.stop()  // peta berhenti berputar saat layar tidak terlihat
    }
}
