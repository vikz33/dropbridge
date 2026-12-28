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
 * Ketuk perangkat = kirim ke sana. ⋮ = pilihan lain. Sisanya di "Tambah perangkat…".
 */
class HostActivity : Activity() {

    private var builtDark = false
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var scr: Screen
    private lateinit var trustedCap: TextView
    private lateinit var trustedBox: LinearLayout
    private lateinit var nearCap: TextView
    private lateinit var nearBox: LinearLayout
    private var found: List<Net.Found> = emptyList()
    private val viaTs = HashMap<String, Net.Found>()  // pasangan yang terjangkau lewat Tailscale
    private var searching = false
    private var lastSearch = 0L
    private var devKey = ""
    /** 4.2.5: true = layar "Kelola perangkat" (semua tepercaya, terjangkau atau tidak). */
    private var manage = false
    private var updCard: LinearLayout? = null
    private var relinkCard: LinearLayout? = null
    private var userRefresh = false
    private var manageRow: TextView? = null

    private val ticker = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        Queue.init(this)
        manage = intent.getBooleanExtra("manage", false)
        val c: Context = this
        scr = if (manage) Ui.screen(this, L.t("Kelola perangkat"), L.t("Semua perangkat tepercaya"), back = true)
            else Ui.screen(this, L.t("Perangkat"), null, back = false, nav = Ui.TAB_HOST, onRefresh = { userRefresh = true; search() })
        builtDark = Ui.dark
        val col = scr.content

        // 4.2.5: kartu pembaruan aplikasi pindah dari Kirim ke halaman pertama ini
        if (!manage) AppUpdate.card(this) {}.also { updCard = it; col.addView(it, Ui.lp(c, b = 12)) }

        // 4.2.9 (papan 51): HP yang dulu masuk dengan PIN dan belum naik kelas → Sambung ulang
        relinkCard = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(c, Ui.AMBER_BG, 14)
            setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12))
            visibility = View.GONE
            addView(Ui.text(c, L.t("Komputer perlu disambung ulang"), 15f, true, Ui.AMBER_TX))
            addView(Ui.text(c, L.t("HP ini masih masuk dengan PIN (cara lama, sudah tidak dipakai). Sambung sekali dengan kode 4 angka, lalu semua jalan seperti biasa."), 13f, false, Ui.AMBER_TX), Ui.lp(c, t = 4, b = 8))
            addView(Ui.button(c, L.t("Sambung ulang"), Ui.Kind.PRIMARY, 44) { relink() }, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
        }
        if (!manage) col.addView(relinkCard, Ui.lp(c, b = 12))

        // ---------- Tepercaya (di sekitar: hanya yang terjangkau; Kelola: semua) ----------
        val th = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        trustedCap = cap(c, L.t("Tepercaya"))
        th.addView(trustedCap, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        col.addView(th)
        trustedBox = Ui.group(c, emptyList())
        col.addView(trustedBox, Ui.lp(c, b = 16))

        // ---------- Di sekitar: belum dikenal ----------
        nearCap = cap(c, L.t("Di sekitar · ditanya dulu"))
        nearBox = Ui.group(c, emptyList())
        if (!manage) {
            col.addView(nearCap)
            col.addView(nearBox, Ui.lp(c, b = 8))
        }
        col.addView(Ui.text(c, if (manage) L.t("⋮ = kirim, lihat isi folder, tujuan utama, putus.") else L.t("Ketuk perangkat = kirim ke sana. Hanya yang terjangkau sekarang."), 12f, false, Ui.MUTED).apply {
            setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), 0)
        }, Ui.lp(c, b = 16))

        if (!manage) {
            val mr = Ui.settingRow(c, L.t("Kelola perangkat"), L.t("Semua tepercaya: putus, tujuan utama, lihat isi"),
                IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) { startActivity(Intent(this, HostActivity::class.java).putExtra("manage", true)) }
            manageRow = (mr.getChildAt(0) as? LinearLayout)?.getChildAt(0) as? TextView
            col.addView(Ui.group(c, listOf(mr,
                Ui.settingRow(c, L.t("Tambah perangkat…"), L.t("Sambung perangkat beraplikasi · tidak muncul?"),
                    IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) { otherWays() })), Ui.lp(c, b = 16))
        }
        refresh()
    }

    private fun cap(c: Context, t: String): TextView = Ui.caption(c, t).apply { setPadding(Ui.dp(c, 6), 0, 0, Ui.dp(c, 6)) }

    private fun search() {
        if (searching) return
        searching = true
        scr.spin(true)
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
            Pcs.learnNames(r)
            Titip.kick(this) { runOnUiThread { renderDevices(true) } }
            runOnUiThread {
                found = r; viaTs.clear(); viaTs.putAll(ts); searching = false; renderDevices(true)
                scr.spin(false)
                if (userRefresh) { userRefresh = false; Ui.updated(this) }
            }
        }.start()
    }

    private fun dots(c: Context, click: () -> Unit): View = TextView(c).apply {
        text = "⋮"; textSize = 22f; setTextColor(Ui.MUTED); gravity = Gravity.CENTER
        minimumWidth = Ui.dp(c, 40); minimumHeight = Ui.dp(c, 44)
        isClickable = true; isFocusable = true; contentDescription = L.t("Pilihan lain")
        background = Ui.ripple(c, Ui.CARD, 12)
        setOnClickListener { click() }
    }

    private fun renderDevices(force: Boolean = false) {
        val c: Context = this
        val saved = Pcs.all().let { all -> if (Pcs.active().server.isNotEmpty() && Peer.hasLogin() && all.none { Pcs.isActive(it) }) listOf(Pcs.active()) + all else all }
        val queued = Queue.all().size
        val mates = Recv.mates().filter { it.kind != "laptop" }
        val key = listOf(saved.joinToString { it.id + it.server + it.label }, found.joinToString { it.id + it.base }, searching, queued,
            mates.joinToString { it.id + it.name + Titip.count(it.id) }, viaTs.keys.joinToString(), Beat.alive(), Prefs.pcId, System.currentTimeMillis() / 60_000).joinToString("|")
        if (!force && key == devKey) return
        devKey = key

        // ---------- Tepercaya: laptop + HP ----------
        // 4.2.4 (B): yang terjangkau di atas; yang tidak terjangkau dipudarkan + "terlihat … lalu";
        // lebih dari 30 hari tidak terlihat dilipat ke "Lama tidak terlihat (N)".
        class Item(val here: Boolean, val seen: Long, val view: View)
        val items = ArrayList<Item>()
        for (e in saved) {
            val f = found.firstOrNull { (e.id.isNotEmpty() && it.id == e.id) || it.base == e.server }
            val active = Pcs.isActive(e)
            val here = f != null || (active && Beat.alive())
            val sk = e.id.ifEmpty { e.server }
            if (here) Seen.mark(sk)
            val seen = Seen.at(sk)
            val relinkThis = active && Net.needsRelink()
            val sub = if (relinkThis) L.t("Perlu disambung ulang · PIN lama") else (if (active) L.t("Tujuan utama · ") else "") +
                (if (active && Beat.alive() && Net.viaRemote) L.t("Lewat internet (Tailscale) · siap") else if (here) L.t("Wi-Fi ini · siap")
                    else if (searching) L.t("Mencari…") else L.f("Tidak terjangkau{} · kiriman masuk antrean", Seen.ago(seen))) +
                (if (active && queued > 0) L.f(" · {} antre", queued) else "")
            val v = DevRow.make(c, Icon.LAPTOP, here, (if (Fav.laptop(e)) "★ " else "") + e.label + if (e.os.isNotEmpty()) " · ${e.os}" else "", sub, null,
                dots(c) { laptopMenu(e, f) }) { if (relinkThis) relink() else sendLaptop(e, f) }
            items.add(Item(here, seen, v))
        }
        for (m in mates) {
            val wifi = found.firstOrNull { it.kind == "phone" && it.id == m.id }
            val ts = viaTs[m.id]
            val f = wifi ?: ts
            if (f != null) Seen.mark(m.id)
            val seen = Seen.at(m.id)
            val nt = Titip.count(m.id)
            val sub = when {
                wifi != null -> Recv.untilText(m.id)?.let { L.t("Wi-Fi ini") + " · " + it } ?: L.t("Wi-Fi ini · siap") // 4.3.2
                ts != null -> L.t("Lewat internet (Tailscale) · siap")
                searching -> L.t("Mencari…")
                nt > 0 -> L.f("Tidak terjangkau · ⏳ Titip {} file, terkirim saat tersambung", nt)
                else -> L.f("Tidak terjangkau{} · bisa dititipi", Seen.ago(seen))
            }
            val v = DevRow.make(c, Icon.PHONE, f != null, (if (Fav.has(m.id)) "★ " else "") + m.name, sub, null, dots(c) { phoneMenu(f, m) }) {
                // 4.3.6: sama dengan laptop: buka tab Kirim dengan HP ini terpilih (Foto langsung / Pilih file). Titipan lewat ⋮.
                sendPhone(m.id, f)
            }
            items.add(Item(f != null, seen, v))
        }
        // 4.2.5: di halaman Perangkat hanya yang terjangkau; semua ada di Kelola perangkat
        items.sortWith(compareByDescending<Item> { it.here }.thenByDescending { it.seen })
        val rows = ArrayList<View>((if (manage) items else items.filter { it.here }).map { it.view })
        relinkCard?.visibility = if (Net.needsRelink()) View.VISIBLE else View.GONE
        manageRow?.text = L.f("Kelola perangkat ({})", items.size)
        trustedCap.text = if (manage) L.f("TEPERCAYA · {}", items.size) else L.t("DI SEKITAR · TEPERCAYA")
        trustedBox.removeAllViews()
        if (rows.isEmpty()) rows.add(DevRow.empty(c, when {
            manage -> L.t("Belum ada. Sambungkan perangkat di tab Perangkat lewat ⋮ › Sambung.")
            searching -> L.t("Mencari di Wi-Fi ini…")
            items.isEmpty() -> L.t("Belum ada perangkat tepercaya. Sambungkan di bawah lewat ⋮ › Sambung.")
            else -> L.t("Tidak ada perangkat tepercaya yang terjangkau. Kiriman ke komputer tetap bisa dari tab Kirim: masuk antrean, terkirim sendiri.")
        }))
        rows.forEachIndexed { i, v -> if (i > 0) trustedBox.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1))); trustedBox.addView(v) }

        // ---------- Sekitar: belum dikenal (laptop + HP) ----------
        val known = saved.map { it.id }.filter { it.isNotEmpty() }.toSet() + mates.map { it.id }
        val near = found.filter { (it.id.isEmpty() || it.id !in known) && saved.none { s -> s.server == it.base && s.id.isEmpty() } }
        nearBox.removeAllViews()
        if (near.isEmpty()) nearBox.addView(DevRow.empty(c, if (searching) L.t("Mencari di Wi-Fi ini…") else L.t("Tidak ada perangkat lain dengan DropBridge di Wi-Fi ini.")))
        near.forEachIndexed { i, f ->
            if (i > 0) nearBox.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1)))
            val phone = f.kind == "phone"
            val name = f.host.ifEmpty { f.base.removePrefix("http://") }
            val sub = (if (phone) "Android" else f.os.ifEmpty { L.t("Komputer") }) + L.t(" · Wi-Fi ini") + if (!phone && f.version.isNotEmpty()) " · DropBridge ${f.version}" else ""
            nearBox.addView(DevRow.make(c, if (phone) Icon.PHONE else Icon.LAPTOP, true, name, sub, L.t("Ditanya"), dots(c) { nearMenu(f) }) {
                if (phone && f.id.isNotEmpty()) sendPhone(f.id, f) else PeerSendActivity.open(this, f)
            })
        }
    }

    // ---------- Ketuk = kirim ----------
    private fun pickLaptop(e: PcEntry, f: Net.Found?) {
        if (!Pcs.isActive(e)) Pcs.switchTo(if (f != null) e.copy(server = f.base) else e)
        Prefs.sendTo = "pc"
        DevTiles.peer = ""  // 4.3.7: laptop yang diketuk jadi tujuan, bukan HP yang terakhir dipilih
        Conn.connect(this)
    }

    /** Laptop tepercaya: kirim lewat tab Kirim (antrean, folder tujuan, terkirim sendiri bila sempat terputus). */
    private fun sendLaptop(e: PcEntry, f: Net.Found?) { pickLaptop(e, f); Ui.goTab(this, Ui.TAB_SEND) }

    /** 4.3.6: HP jadi tujuan di tab Kirim (seperti laptop), bukan langsung membuka pemilih file. */
    private fun sendPhone(id: String, f: Net.Found?) {
        if (f != null && DevTiles.found.none { it.id == f.id }) DevTiles.found = DevTiles.found + f
        DevTiles.peer = id
        Ui.goTab(this, Ui.TAB_SEND)
    }

    private fun menu(title: String, opts: List<Pair<String, () -> Unit>>) {
        AlertDialog.Builder(this).setTitle(title).setItems(opts.map { it.first }.toTypedArray()) { _, w -> opts[w].second() }.show()
    }

    private fun laptopMenu(e: PcEntry, f: Net.Found?) {
        val opts = ArrayList<Pair<String, () -> Unit>>()
        opts.add("Kirim file" to { sendLaptop(e, f) })
        opts.add("Lihat isi folder" to { pickLaptop(e, f); Ui.goTab(this, Ui.TAB_FILES) })
        if (!Pcs.isActive(e)) opts.add("★ Jadikan tujuan utama" to { pickLaptop(e, f); renderDevices(true) })
        if (!Pcs.isActive(e)) {
            val fav = Fav.has(Fav.key(e))
            opts.add((if (fav) L.t("☆ Hapus dari favorit") else L.t("★ Jadikan favorit")) to { Fav.set(Fav.key(e), !fav); renderDevices(true) })
        }
        opts.add("Putus" to {
            AlertDialog.Builder(this).setTitle(L.f("Putus dengan {}?", e.label))
                .setMessage(L.f("HP ini hilang dari daftar Tepercaya {}. Untuk tersambung lagi perlu kode sambung.", e.label))
                .setPositiveButton(L.t("Putus")) { _, _ ->
                    if (Pcs.isActive(e)) {
                        val base = Net.current.ifEmpty { Prefs.server }; val id = e.id
                        Thread { Peer.unpair(base, id) }.start()
                        Pcs.forgetLogin(); Prefs.token = ""; Prefs.pin = ""
                    }
                    Pcs.forget(e)
                    renderDevices(true)
                }.setNegativeButton(L.t("Batal"), null).show()
        })
        menu(e.label, opts)
    }

    private fun phoneMenu(f: Net.Found?, m: Recv.Mate) {
        val opts = ArrayList<Pair<String, () -> Unit>>()
        opts.add("Kirim file" to { sendPhone(m.id, f) })
        val fav = Fav.has(m.id)
        opts.add((if (fav) L.t("☆ Hapus dari favorit") else L.t("★ Jadikan favorit")) to { Fav.set(m.id, !fav); renderDevices(true) })
        if (Titip.count(m.id) > 0) opts.add(L.f("Lihat titipan ({})", Titip.count(m.id)) to { Titip.sheet(this, m.id, m.name) { renderDevices(true) } })
        opts.add("Putus" to {
            AlertDialog.Builder(this).setTitle(L.f("Putus dengan {}?", m.name))
                .setMessage(L.f("Kiriman dari {} akan ditanya lagi, dan sebaliknya.", m.name))
                .setPositiveButton(L.t("Putus")) { _, _ ->
                    val base = f?.base ?: ""
                    Titip.cancel(m.id)
                    Thread { if (base.isNotEmpty()) Peer.unpair(base, m.id); Recv.forgetMate(m.id); runOnUiThread { renderDevices(true) } }.start()
                }.setNegativeButton(L.t("Batal"), null).show()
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

    // ---------- Tambah perangkat (4.2.7, papan 40; dulu "Cara lain menyambung") ----------
    private fun otherWays() {
        val c: Context = this
        val (d, box) = Ui.sheet(this, L.t("Tambah perangkat"))
        box.addView(Ui.text(c, L.t("Punya aplikasi DropBridge dan satu Wi-Fi? Ia muncul sendiri di Di sekitar. Ketuk ⋮ › Sambung, lalu cocokkan kode 4 angka di dua layar."), 13f, false, Ui.DEEP).apply {
            background = Ui.rounded(c, Ui.SOFT, 12)
            setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10))
        }, Ui.lp(c, b = 10))
        box.addView(Ui.caption(c, L.t("Tidak muncul?")).apply { setPadding(Ui.dp(c, 6), 0, 0, Ui.dp(c, 4)) })
        fun row(icon: Int, t: String, s: String, go: () -> Unit) {
            box.addView(Ui.settingRow(c, t, s, IconView(c, icon, Ui.ACCENT, 20, 2f)) { d.dismiss(); go() })
        }
        row(Icon.WIFI, L.t("Buat Wi-Fi untuk HP lain"), L.t("Tidak ada Wi-Fi? HP lain scan 1 QR, lalu saling terlihat")) { makeWifi() }
        row(Icon.CAMERA, L.t("Gabung ke Wi-Fi HP lain"), L.t("Scan QR \"Buat Wi-Fi\" dari HP lain")) { joinWifi() }
        row(Icon.LAPTOP, L.t("Isi alamat manual"), L.t("Alamat komputer (Wi-Fi atau Tailscale)")) { manual() }
        box.addView(Ui.text(c, L.t("Tanpa aplikasi? Terima lewat tab Terima, kirim lewat tab Kirim."), 12f, false, Ui.MUTED).apply {
            setPadding(Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 4), 0)
        })
        d.show()
    }

    /** Buat Wi-Fi (hotspot khusus): HP lain scan 1 QR dari kamera, lalu dua HP saling terlihat di Sekitar. */
    private fun makeWifi() {
        if (!Hotspot.supported()) {
            AlertDialog.Builder(this).setTitle(L.t("Buat Wi-Fi")).setMessage(L.t("HP ini (Android lama) tidak bisa membuat Wi-Fi sendiri. Nyalakan hotspot biasa dari Pengaturan HP, lalu HP lain menyambung ke situ."))
                .setPositiveButton(L.t("Oke"), null).show()
            return
        }
        val need = Hotspot.permissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) { requestPermissions(need.toTypedArray(), 22); return }
        val c: Context = this
        val (d, box) = Ui.sheet(this, L.t("Buat Wi-Fi"))
        val hint = Ui.text(c, L.t("Menyalakan Wi-Fi…"), 15f, true).apply { gravity = Gravity.CENTER }
        val qr = QrView(c, 200)
        val sub = Ui.text(c, "", 13f, false, Ui.MUTED).apply { gravity = Gravity.CENTER }
        box.addView(hint, Ui.lp(c, t = 4, b = 10))
        box.addView(qr, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(sub, Ui.lp(c, t = 10))
        box.addView(Ui.button(c, L.t("Matikan Wi-Fi ini"), Ui.Kind.OUTLINE, 48) { Hotspot.stop(); d.dismiss() }, Ui.lp(c, t = 12))
        fun show() {
            if (Hotspot.active) {
                qr.matrix = QrCode.encode(Hotspot.wifiQr())
                hint.text = L.t("Di HP lain: scan kotak ini dengan kamera, lalu ketuk Sambungkan")
                sub.text = L.f("Wi-Fi: {} · tanpa kuota internet\nSetelah tersambung, HP itu muncul di Sekitar. Dari aplikasinya: Perangkat › Cara lain › Gabung.", Hotspot.ssid)
            } else if (Hotspot.error.isNotEmpty()) {
                hint.text = L.t("Wi-Fi tidak bisa dibuat")
                sub.text = Hotspot.error + L.t("\nNyalakan hotspot biasa dari Pengaturan HP sebagai gantinya.")
            }
        }
        if (Hotspot.active) show() else Hotspot.start(this) { runOnUiThread { show(); search() } }
        d.show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 22) return
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) makeWifi()
        else Toast.makeText(this, L.t("Izin ditolak, jadi Wi-Fi tidak bisa dibuat."), Toast.LENGTH_LONG).show()
    }

    /** Gabung: kamera HP (bawaan) bisa membaca QR Wi-Fi dan menyambung sendiri. */
    private fun joinWifi() {
        AlertDialog.Builder(this).setTitle(L.t("Gabung ke Wi-Fi HP lain"))
            .setMessage(L.t("1. Di HP lain: Perangkat › Cara lain › Buat Wi-Fi.\n2. Scan QR-nya dengan kamera HP ini, lalu ketuk Sambungkan.\n3. Kembali ke sini: HP itu muncul di Sekitar.\n\nSelama tersambung ke Wi-Fi itu, HP ini tidak memakai internet. Setelah selesai, Wi-Fi biasa kembali sendiri."))
            .setPositiveButton(L.t("Buka kamera")) { _, _ ->
                try { startActivity(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }
                catch (e: Exception) { Toast.makeText(this, L.t("Buka aplikasi kamera, lalu arahkan ke QR"), Toast.LENGTH_LONG).show() }
            }
            .setNegativeButton(L.t("Tutup"), null).show()
    }

    /** 4.2.9: Sambung ulang laptop yang dulu dipakai dengan PIN: cari di sekitar, lalu kode 4 angka. */
    private fun relink() {
        val f = found.firstOrNull { (Prefs.pcId.isNotEmpty() && it.id == Prefs.pcId) || it.base == Prefs.server }
        if (f != null) PairSheet.open(this, f) { Conn.connect(this); search() } else manual()
    }

    /** Isi alamat manual: laptop yang tidak ketemu otomatis (alamat Wi-Fi atau Tailscale), lalu Sambung dengan kode. */
    private fun manual() {
        val c: Context = this
        val (d, box) = Ui.sheet(this, L.t("Isi alamat manual"))
        box.addView(Ui.text(c, L.t("Alamat komputer"), 12f, true, Ui.MUTED))
        val addrEdit = Ui.input(c, L.t("mis. 192.168.1.19 atau 100.x.x.x"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, Prefs.server.removePrefix("http://"))
        box.addView(addrEdit, Ui.lp(c, t = 4))
        box.addView(Ui.text(c, if (Prefs.remoteServer.isNotEmpty())
            L.f("Dari luar jaringan: {} (Tailscale), dipakai sendiri bila Wi-Fi komputer tidak terjangkau.", Prefs.remoteServer)
        else
            L.t("Dari luar jaringan: pasang Tailscale di komputer dan HP (akun sama), lalu sambungkan sekali lewat Wi-Fi."), 12f, false, Ui.MUTED), Ui.lp(c, t = 8))
        box.addView(Ui.button(c, L.t("Sambungkan"), Ui.Kind.PRIMARY, 48) {
            val addr = addrEdit.text.toString().trim()
            val newAddr = if (addr.isNotEmpty()) Conn.normalize(addr) else ""
            if (newAddr.isNotEmpty() && newAddr != Prefs.server) {
                // Alamat lain = bisa jadi laptop lain: simpan yang lama di daftar, mulai yang baru
                Pcs.saveActive()
                Prefs.pcId = ""; Prefs.pcOs = ""; Prefs.pcName = ""; Prefs.token = ""; Prefs.remoteServer = ""
                Prefs.server = newAddr
            }
            d.dismiss()
            if (Peer.link(Prefs.pcId) != null) { Toast.makeText(this, L.t("Menyambungkan..."), Toast.LENGTH_SHORT).show(); Conn.connect(this, rescan = addr.isEmpty()) { }; return@button }
            // Belum tersambung: tanya laptop di alamat itu, lalu Sambung dengan kode 4 angka
            val base = Prefs.server
            Thread {
                val j = if (base.isNotEmpty()) Peer.info(base) else null
                runOnUiThread {
                    if (j == null) Toast.makeText(this, L.t("Komputer di alamat itu tidak menjawab, atau masih DropBridge versi lama."), Toast.LENGTH_LONG).show()
                    else PairSheet.open(this, Net.Found(base, j.optString("id"), j.optString("name"), j.optString("os"), j.optString("app"), j.optString("kind", "laptop"))) { Conn.connect(this); search() }
                }
            }.start()
        }, Ui.lp(c, t = 12))
        d.show()
    }


    private fun refresh() {
        Beat.tick()
        if (manage) scr.subtitle.visibility = View.GONE
        else { scr.subtitle.text = Ui.meLine(); scr.subtitle.visibility = View.VISIBLE }  // 4.3.8: status HP ini
        Ui.setChip(scr.chip, "")
        updCard?.let { AppUpdate.bind(it) }
        renderDevices()
    }

    override fun onResume() {
        super.onResume()
        if (Ui.themeStale(this, builtDark)) { recreate(); return }
        RecvService.ensure(this)
        Beat.kick()
        NetWatch.start(this)
        Titip.init(this)
        handler.post(ticker)
        if (System.currentTimeMillis() - lastSearch > 20_000) search() else renderDevices(true)
    }

    override fun onPause() {
        super.onPause()
        NetWatch.stop(this)
        handler.removeCallbacks(ticker)
    }
}

/** 4.2.4: kapan perangkat tepercaya terakhir terlihat (laptop: id atau alamat; HP: id). */
object Seen {
    private fun map(): org.json.JSONObject = try { org.json.JSONObject(Prefs.get("seenAt").ifEmpty { "{}" }) } catch (e: Exception) { org.json.JSONObject() }

    fun mark(id: String) {
        if (id.isEmpty()) return
        val m = map()
        val now = System.currentTimeMillis()
        if (now - m.optLong(id) < 60_000) return  // cukup sekali semenit
        Prefs.put("seenAt", m.put(id, now).toString())
    }

    /** Belum pernah tercatat: anggap terlihat sekarang (supaya tidak langsung dilipat). */
    fun at(id: String): Long {
        val m = map()
        val t = m.optLong(id)
        if (t > 0 || id.isEmpty()) return t
        val now = System.currentTimeMillis()
        Prefs.put("seenAt", m.put(id, now).toString())
        return now
    }

    fun ago(t: Long): String {
        if (t <= 0) return ""
        val m = (System.currentTimeMillis() - t) / 60_000
        return L.t(" · terlihat ") + when {
            m < 2 -> L.t("baru saja")
            m < 60 -> L.f("{} menit lalu", m)
            m < 24 * 60 -> L.f("{} jam lalu", m / 60)
            m < 2 * 24 * 60 -> "kemarin"
            else -> L.f("{} hari lalu", m / (24 * 60))
        }
    }
}
