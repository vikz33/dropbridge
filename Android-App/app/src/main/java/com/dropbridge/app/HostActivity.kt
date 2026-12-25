package com.dropbridge.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Canvas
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
 * Tab Perangkat 4.2.1 (ilustrasi 21–25): tiga kotak saja.
 *  1. HP ini: nama ✎, siap menerima, Tolak / Tanya dulu.
 *  2. Tepercaya: laptop + HP yang sudah disambung (kirim langsung, tanpa ditanya).
 *  3. Sekitar: yang terlihat di Wi-Fi ini, belum dikenal (ditanya dulu).
 * Ketuk perangkat = kirim ke sana. ⋮ = pilihan lain. Sisanya di "Cara lain menyambung…".
 */
class HostActivity : Activity() {

    private var builtDark = false
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var scr: Screen
    private lateinit var meName: TextView
    private lateinit var meState: TextView
    private lateinit var segBox: LinearLayout
    private lateinit var trustedCap: TextView
    private lateinit var trustedBox: LinearLayout
    private lateinit var nearCap: TextView
    private lateinit var nearBox: LinearLayout
    private var found: List<Net.Found> = emptyList()
    private val viaTs = HashMap<String, Net.Found>()  // pasangan yang terjangkau lewat Tailscale
    private var searching = false
    private var lastSearch = 0L
    private var devKey = ""

    private val ticker = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        val c: Context = this
        scr = Ui.screen(this, "Perangkat", null, back = false, nav = Ui.TAB_HOST)
        builtDark = Ui.dark
        val col = scr.content

        // ---------- 1. HP ini ----------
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
        val uRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        uRow.addView(Ui.text(c, "Dari yang belum dikenal", 13f, false, Ui.MUTED), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        segBox = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; background = Ui.rounded(c, Ui.FIELD, 12)
            setPadding(Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3))
        }
        uRow.addView(segBox)
        me.addView(uRow, Ui.lp(c, t = 10))
        col.addView(me, Ui.lp(c, b = 16))
        renderSeg()

        // ---------- 2. Tepercaya ----------
        trustedCap = cap(c, "Tepercaya")
        col.addView(trustedCap)
        trustedBox = Ui.group(c, emptyList())
        col.addView(trustedBox, Ui.lp(c, b = 16))

        // ---------- 3. Sekitar ----------
        val nearHead = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        nearCap = cap(c, "Sekitar · ditanya dulu")
        nearHead.addView(nearCap, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        nearHead.addView(Ui.text(c, "Cari lagi", 14f, true, Ui.ACCENT).apply {
            minimumHeight = Ui.dp(c, 40); gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 6), 0)
            isClickable = true; isFocusable = true; setOnClickListener { search() }
        })
        col.addView(nearHead)
        nearBox = Ui.group(c, emptyList())
        col.addView(nearBox, Ui.lp(c, b = 8))
        col.addView(Ui.text(c, "Ketuk perangkat = kirim ke sana. ⋮ = pilihan lain.", 12f, false, Ui.MUTED).apply {
            setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), 0)
        }, Ui.lp(c, b = 16))

        // ---------- Jarang dipakai ----------
        col.addView(Ui.group(c, listOf(Ui.settingRow(c, "Cara lain menyambung…", "Buat Wi-Fi · gabung Wi-Fi HP lain · isi alamat · HP tanpa aplikasi",
            IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) { otherWays() })), Ui.lp(c, b = 16))
        refresh()
    }

    private fun cap(c: Context, t: String): TextView = Ui.caption(c, t).apply { setPadding(Ui.dp(c, 6), 0, 0, Ui.dp(c, 6)) }

    /** Tolak / Tanya dulu, sama dengan Pengaturan › Terima. */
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

    private fun search() {
        if (searching) return
        searching = true
        lastSearch = System.currentTimeMillis()
        renderDevices(true)
        Thread {
            val r = try { Net.discoverAll(2, phones = true) } catch (e: Exception) { emptyList() }
            // Pasangan yang tidak terlihat di Wi-Fi: coba alamat Tailscale yang diingat
            val ts = HashMap<String, Net.Found>()
            for (m in Recv.mates()) {
                if (m.ts.isEmpty() || r.any { it.id == m.id }) continue
                val base = "http://${m.ts}"
                val j = Peer.info(base)
                if (j != null && j.optString("id") == m.id) ts[m.id] = Net.Found(base, m.id, m.name, "Android", j.optString("app"), "phone")
            }
            runOnUiThread { found = r; viaTs.clear(); viaTs.putAll(ts); searching = false; renderDevices(true) }
        }.start()
    }

    private fun dots(c: Context, click: () -> Unit): View = TextView(c).apply {
        text = "⋮"; textSize = 22f; setTextColor(Ui.MUTED); gravity = Gravity.CENTER
        minimumWidth = Ui.dp(c, 40); minimumHeight = Ui.dp(c, 44)
        isClickable = true; isFocusable = true; contentDescription = "Pilihan lain"
        background = Ui.ripple(c, Ui.CARD, 12)
        setOnClickListener { click() }
    }

    private fun renderDevices(force: Boolean = false) {
        val c: Context = this
        val saved = Pcs.all().let { all -> if (Pcs.active().server.isNotEmpty() && Peer.hasLogin() && all.none { Pcs.isActive(it) }) listOf(Pcs.active()) + all else all }
        val queued = Queue.all().size
        val mates = Recv.mates().filter { it.kind != "laptop" }
        val key = listOf(saved.joinToString { it.id + it.server + it.label }, found.joinToString { it.id + it.base }, searching, queued,
            mates.joinToString { it.id + it.name }, viaTs.keys.joinToString(), Beat.alive(), Prefs.pcId).joinToString("|")
        if (!force && key == devKey) return
        devKey = key

        // ---------- Tepercaya: laptop + HP ----------
        val rows = ArrayList<View>()
        for (e in saved) {
            val f = found.firstOrNull { (e.id.isNotEmpty() && it.id == e.id) || it.base == e.server }
            val active = Pcs.isActive(e)
            val here = f != null || (active && Beat.alive())
            val sub = (if (active) "Tujuan utama · " else "") +
                (if (active && Beat.alive() && Net.viaRemote) "Lewat internet (Tailscale) · siap" else if (here) "Wi-Fi ini · siap" else if (searching) "Mencari…" else "Tidak terjangkau") +
                (if (active && queued > 0) " · $queued antre" else "")
            rows.add(DevRow.make(c, Icon.LAPTOP, here, (if (active) "★ " else "") + e.label + if (e.os.isNotEmpty()) " · ${e.os}" else "", sub, null,
                dots(c) { laptopMenu(e, f) }) { sendLaptop(e, f) })
        }
        for (m in mates) {
            val wifi = found.firstOrNull { it.kind == "phone" && it.id == m.id }
            val ts = viaTs[m.id]
            val f = wifi ?: ts
            val sub = when {
                wifi != null -> "Wi-Fi ini · siap"
                ts != null -> "Lewat internet (Tailscale) · siap"
                searching -> "Mencari…"
                else -> "Tidak terlihat sekarang"
            }
            rows.add(DevRow.make(c, Icon.PHONE, f != null, m.name, sub, null, dots(c) { phoneMenu(f, m) }) {
                if (f != null) PeerSendActivity.open(this, f) else Toast.makeText(this, "${m.name} tidak terlihat. Pastikan satu Wi-Fi, atau Tailscale menyala.", Toast.LENGTH_LONG).show()
            })
        }
        trustedCap.text = "TEPERCAYA · kirim langsung"
        trustedBox.removeAllViews()
        if (rows.isEmpty()) rows.add(DevRow.empty(c, "Belum ada. Sambungkan perangkat di Sekitar lewat ⋮ › Sambung."))
        rows.forEachIndexed { i, v -> if (i > 0) trustedBox.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1))); trustedBox.addView(v) }

        // ---------- Sekitar: belum dikenal (laptop + HP) ----------
        val known = saved.map { it.id }.filter { it.isNotEmpty() }.toSet() + mates.map { it.id }
        val near = found.filter { (it.id.isEmpty() || it.id !in known) && saved.none { s -> s.server == it.base && s.id.isEmpty() } }
        nearBox.removeAllViews()
        if (near.isEmpty()) nearBox.addView(DevRow.empty(c, if (searching) "Mencari di Wi-Fi ini…" else "Tidak ada perangkat lain dengan DropBridge di Wi-Fi ini."))
        near.forEachIndexed { i, f ->
            if (i > 0) nearBox.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1)))
            val phone = f.kind == "phone"
            val name = f.host.ifEmpty { f.base.removePrefix("http://") }
            val sub = (if (phone) "Android" else f.os.ifEmpty { "Laptop" }) + " · Wi-Fi ini" + if (!phone && f.version.isNotEmpty()) " · DropBridge ${f.version}" else ""
            nearBox.addView(DevRow.make(c, if (phone) Icon.PHONE else Icon.LAPTOP, true, name, sub, "Ditanya", dots(c) { nearMenu(f) }) {
                PeerSendActivity.open(this, f)
            })
        }
    }

    // ---------- Ketuk = kirim ----------
    private fun pickLaptop(e: PcEntry, f: Net.Found?) {
        if (!Pcs.isActive(e)) Pcs.switchTo(if (f != null) e.copy(server = f.base) else e)
        Prefs.sendTo = "pc"
        Conn.connect(this)
    }

    /** Laptop tepercaya: kirim lewat tab Kirim (antrean, folder tujuan, terkirim sendiri bila sempat terputus). */
    private fun sendLaptop(e: PcEntry, f: Net.Found?) { pickLaptop(e, f); Ui.goTab(this, Ui.TAB_SEND) }

    private fun menu(title: String, opts: List<Pair<String, () -> Unit>>) {
        AlertDialog.Builder(this).setTitle(title).setItems(opts.map { it.first }.toTypedArray()) { _, w -> opts[w].second() }.show()
    }

    private fun laptopMenu(e: PcEntry, f: Net.Found?) {
        val opts = ArrayList<Pair<String, () -> Unit>>()
        opts.add("Kirim file" to { sendLaptop(e, f) })
        opts.add("Lihat isi folder" to { pickLaptop(e, f); Ui.goTab(this, Ui.TAB_FILES) })
        if (!Pcs.isActive(e)) opts.add("★ Jadikan tujuan utama" to { pickLaptop(e, f); renderDevices(true) })
        opts.add("Putus" to {
            AlertDialog.Builder(this).setTitle("Putus dengan ${e.label}?")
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
        menu(e.label, opts)
    }

    private fun phoneMenu(f: Net.Found?, m: Recv.Mate) {
        val opts = ArrayList<Pair<String, () -> Unit>>()
        if (f != null) opts.add("Kirim file" to { PeerSendActivity.open(this, f) })
        opts.add("Putus" to {
            AlertDialog.Builder(this).setTitle("Putus dengan ${m.name}?")
                .setMessage("Kiriman dari ${m.name} akan ditanya lagi, dan sebaliknya.")
                .setPositiveButton("Putus") { _, _ ->
                    val base = f?.base ?: ""
                    Thread { if (base.isNotEmpty()) Peer.unpair(base, m.id); Recv.forgetMate(m.id); runOnUiThread { renderDevices(true) } }.start()
                }.setNegativeButton("Batal", null).show()
        })
        menu(m.name, opts)
    }

    private fun nearMenu(f: Net.Found) {
        val name = f.host.ifEmpty { f.base.removePrefix("http://") }
        menu(name, listOf(
            "Kirim sekali (ditanya Terima/Tolak)" to { PeerSendActivity.open(this, f) },
            "Sambung (sekali, lalu kirim tanpa ditanya)" to { PairSheet.open(this, f) { if (f.kind != "phone") Conn.connect(this); search() } },
        ))
    }

    // ---------- Cara lain menyambung ----------
    private fun otherWays() {
        val c: Context = this
        val (d, box) = Ui.sheet(this, "Cara lain menyambung")
        fun row(icon: Int, t: String, s: String, go: () -> Unit) {
            box.addView(Ui.settingRow(c, t, s, IconView(c, icon, Ui.ACCENT, 20, 2f)) { d.dismiss(); go() })
        }
        row(Icon.WIFI, "Buat Wi-Fi untuk HP lain", "Tidak ada Wi-Fi? HP lain scan 1 QR, lalu saling terlihat") { makeWifi() }
        row(Icon.CAMERA, "Gabung ke Wi-Fi HP lain", "Scan QR \"Buat Wi-Fi\" dari HP lain") { joinWifi() }
        row(Icon.LAPTOP, "Isi alamat manual", "Alamat laptop / Tailscale, atau PIN lama") { manual() }
        row(Icon.QR, "Terima dari HP tanpa aplikasi", "Teman scan QR, kirim lewat browser") {
            startActivity(Intent(this, ShareActivity::class.java).putExtra("recv", true))
        }
        box.addView(Ui.text(c, "Kirim ke HP tanpa aplikasi ada di tab Kirim: pilih tujuan \"HP lain tanpa aplikasi\".", 12f, false, Ui.MUTED).apply {
            setPadding(Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 4), 0)
        })
        d.show()
    }

    /** Buat Wi-Fi (hotspot khusus): HP lain scan 1 QR dari kamera, lalu dua HP saling terlihat di Sekitar. */
    private fun makeWifi() {
        if (!Hotspot.supported()) {
            AlertDialog.Builder(this).setTitle("Buat Wi-Fi").setMessage("HP ini (Android lama) tidak bisa membuat Wi-Fi sendiri. Nyalakan hotspot biasa dari Pengaturan HP, lalu HP lain menyambung ke situ.")
                .setPositiveButton("Oke", null).show()
            return
        }
        val need = Hotspot.permissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) { requestPermissions(need.toTypedArray(), 22); return }
        val c: Context = this
        val (d, box) = Ui.sheet(this, "Buat Wi-Fi")
        val hint = Ui.text(c, "Menyalakan Wi-Fi…", 15f, true).apply { gravity = Gravity.CENTER }
        val qr = QrView(c, 200)
        val sub = Ui.text(c, "", 13f, false, Ui.MUTED).apply { gravity = Gravity.CENTER }
        box.addView(hint, Ui.lp(c, t = 4, b = 10))
        box.addView(qr, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(sub, Ui.lp(c, t = 10))
        box.addView(Ui.button(c, "Matikan Wi-Fi ini", Ui.Kind.OUTLINE, 48) { Hotspot.stop(); d.dismiss() }, Ui.lp(c, t = 12))
        fun show() {
            if (Hotspot.active) {
                qr.matrix = QrCode.encode(Hotspot.wifiQr())
                hint.text = "Di HP lain: scan kotak ini dengan kamera, lalu ketuk Sambungkan"
                sub.text = "Wi-Fi: ${Hotspot.ssid} · tanpa kuota internet\nSetelah tersambung, HP itu muncul di Sekitar. Dari aplikasinya: Perangkat › Cara lain › Gabung."
            } else if (Hotspot.error.isNotEmpty()) {
                hint.text = "Wi-Fi tidak bisa dibuat"
                sub.text = Hotspot.error + "\nNyalakan hotspot biasa dari Pengaturan HP sebagai gantinya."
            }
        }
        if (Hotspot.active) show() else Hotspot.start(this) { runOnUiThread { show(); search() } }
        d.show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 22) return
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) makeWifi()
        else Toast.makeText(this, "Izin ditolak, jadi Wi-Fi tidak bisa dibuat.", Toast.LENGTH_LONG).show()
    }

    /** Gabung: kamera HP (bawaan) bisa membaca QR Wi-Fi dan menyambung sendiri. */
    private fun joinWifi() {
        AlertDialog.Builder(this).setTitle("Gabung ke Wi-Fi HP lain")
            .setMessage("1. Di HP lain: Perangkat › Cara lain › Buat Wi-Fi.\n2. Scan QR-nya dengan kamera HP ini, lalu ketuk Sambungkan.\n3. Kembali ke sini: HP itu muncul di Sekitar.\n\nSelama tersambung ke Wi-Fi itu, HP ini tidak memakai internet. Setelah selesai, Wi-Fi biasa kembali sendiri.")
            .setPositiveButton("Buka kamera") { _, _ ->
                try { startActivity(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }
                catch (e: Exception) { Toast.makeText(this, "Buka aplikasi kamera, lalu arahkan ke QR", Toast.LENGTH_LONG).show() }
            }
            .setNegativeButton("Tutup", null).show()
    }

    /** Isi alamat manual: laptop yang tidak ketemu otomatis (alamat Wi-Fi atau Tailscale), atau PIN cara lama. */
    private fun manual() {
        val c: Context = this
        val (d, box) = Ui.sheet(this, "Isi alamat manual")
        box.addView(Ui.text(c, "Alamat laptop", 12f, true, Ui.MUTED))
        val addrEdit = Ui.input(c, "mis. 192.168.1.19 atau 100.x.x.x", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, Prefs.server.removePrefix("http://"))
        box.addView(addrEdit, Ui.lp(c, t = 4))
        box.addView(Ui.text(c, "PIN (opsional, cara lama)", 12f, true, Ui.MUTED), Ui.lp(c, t = 10))
        val pinEdit = Ui.input(c, "PIN dari laptop (Pengaturan › PIN)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD, Prefs.pin)
        box.addView(pinEdit, Ui.lp(c, t = 4))
        box.addView(Ui.text(c, if (Prefs.remoteServer.isNotEmpty())
            "Dari luar jaringan: ${Prefs.remoteServer} (Tailscale), dipakai sendiri bila Wi-Fi laptop tidak terjangkau."
        else
            "Dari luar jaringan: pasang Tailscale di laptop dan HP (akun sama), lalu sambungkan sekali lewat Wi-Fi.", 12f, false, Ui.MUTED), Ui.lp(c, t = 8))
        box.addView(Ui.button(c, "Sambungkan", Ui.Kind.PRIMARY, 48) {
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
            Conn.connect(this, rescan = addr.isEmpty()) { }
            d.dismiss()
        }, Ui.lp(c, t = 12))
        d.show()
    }

    /** Ganti nama HP ini (sama dengan Pengaturan › Nama perangkat). */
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
        Beat.tick()
        val nm = Net.deviceName() + "  ✎"
        if (meName.text.toString() != nm) { meName.text = nm; meName.contentDescription = "Nama HP ini: ${Net.deviceName()}. Ketuk untuk mengganti" }
        val ready = Recv.server != null
        val st = when {
            ready && Net.lanIps().isEmpty() && Net.tailscaleIp() != null -> "● Siap menerima · lewat Tailscale"
            ready && Net.lanIps().isEmpty() -> "● Belum ada Wi-Fi"
            ready -> "● Siap menerima di Wi-Fi ini"
            else -> "● Menerima mati · nyalakan di Pengaturan › Terima"
        }
        if (meState.text.toString() != st) {
            meState.text = st
            meState.setTextColor(if (ready && Net.lanIps().isNotEmpty() || st.contains("Tailscale")) Ui.OK else Ui.PENDING)
        }
        scr.subtitle.visibility = View.GONE
        Ui.setChip(scr.chip, "")
        renderDevices()
    }

    override fun onResume() {
        super.onResume()
        if (Ui.themeStale(this, builtDark)) { recreate(); return }
        RecvService.ensure(this)
        Beat.kick()
        renderSeg()
        handler.post(ticker)
        if (System.currentTimeMillis() - lastSearch > 20_000) search() else renderDevices(true)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }
}
