package com.dropbridge.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Tab Kirim (Home bersih, DropBridge 3): kartu tujuan (laptop + folder), Foto langsung, Pilih file,
 * dan baris ikon berlabel kecil. Yang lain hanya muncul saat perlu: progres kirim, antrean, peringatan.
 * 4.3.3 (papan 67): tujuan dipilih lewat kotak perangkat di bawah (DevTiles): laptop, HP lain, HP tanpa aplikasi, Lainnya….
 */
class MainActivity : Activity() {

    private var builtDark = false

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var scr: Screen
    private lateinit var routeIcon: FrameLayout
    private lateinit var routeDot: View
    private lateinit var routeTitle: TextView
    private lateinit var routeSub: TextView
    private lateinit var routeBtn: TextView
    private lateinit var routeWarn: TextView
    private lateinit var destCard: LinearLayout
    private var shownRoute = ""
    private lateinit var folderEdit: AutoCompleteTextView
    private lateinit var folderAdapter: ArrayAdapter<String>
    private lateinit var folderHint: TextView
    private lateinit var warnCard: LinearLayout
    private lateinit var warnText: TextView
    private lateinit var xferCard: LinearLayout
    private lateinit var xferTitle: TextView
    private lateinit var xferName: TextView
    private lateinit var xferBar: BarView
    private lateinit var xferSize: TextView
    private lateinit var toolsBox: FrameLayout
    // Tujuan "HP tanpa aplikasi" (berbagi lewat QR)
    private lateinit var routeCap: TextView
    private lateinit var folderBlock: LinearLayout
    private lateinit var fotoBtn: View
    private lateinit var pickBtn: View
    private var shownTools = ""
    private var shownSub = ""
    private var shownFolders = "-"
    private var pendingAt = 0L
    // Mode Foto langsung: kamera dibuka berulang sampai dibatalkan
    private var capName = ""
    private var capFolder = ""
    private var capCount = 0
    // 4.3.3: tujuan HP lain (DevTiles.peer) — foto langsung dikumpulkan lalu dikirim sekaligus
    private val capUris = ArrayList<android.net.Uri>()
    private lateinit var tilesBox: LinearLayout
    private lateinit var peerNote: TextView
    private var tilesSig = ""

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    /** Jalur folder dari ketikan: "A / B" → "A/B" (bagian kosong dibuang). */
    private fun cleanPath(t: String): String =
        t.split('/', '\\').map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }.joinToString("/")

    /** Folder tujuan dari kolom ("" = Tanpa folder), atau null bila belum diisi (kolom diberi fokus). */
    private fun target(): String? {
        val raw = folderEdit.text.toString()
        if (FolderPicker.isRoot(raw)) return ""
        val t = cleanPath(raw)
        if (t.isEmpty()) {
            Toast.makeText(this, L.t("Isi atau pilih folder tujuan dulu"), Toast.LENGTH_SHORT).show()
            folderEdit.requestFocus()
            return null
        }
        if (t.count { it == '/' } + 1 > MAX_DEPTH) {
            Toast.makeText(this, L.f("Folder maksimal {} tingkat", MAX_DEPTH), Toast.LENGTH_SHORT).show()
            return null
        }
        return t
    }

    private fun updateHint() {
        val raw = folderEdit.text.toString()
        val t = cleanPath(raw)
        val exists = t.isNotEmpty() && Prefs.folders.any { it.equals(t, ignoreCase = true) }
        val depth = if (t.isEmpty()) 0 else t.count { it == '/' } + 1
        folderHint.text = when {
            FolderPicker.isRoot(raw) -> L.t("Langsung di penyimpanan")
            t.isEmpty() -> ""
            depth > MAX_DEPTH -> L.f("Maks. {} tingkat", MAX_DEPTH)
            exists -> L.t("Sudah ada")
            t.contains('/') -> L.t("Subfolder baru")
            else -> L.t("Folder baru")
        }
        folderHint.setTextColor(if (depth > MAX_DEPTH) Ui.DANGER else if (exists || FolderPicker.isRoot(raw)) Ui.ACCENT else Ui.MUTED)
        folderEdit.background = Ui.rounded(this, Ui.CARD, 12).also { it.setStroke(Ui.dp(this, 2), if (raw.isBlank()) Ui.LINE2 else Ui.ACCENT) }
    }

    private fun setTarget(p: String) {
        folderEdit.setText(p)
        folderEdit.setSelection(p.length)
        folderEdit.dismissDropDown()
        Prefs.lastFolder = p
    }

    private fun openPicker() {
        FolderPicker.open(this, folderEdit.text.toString()) { p -> shownFolders = ""; setTarget(p) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        // 4.2.5: aplikasi dibuka dari ikon → halaman pertama = Perangkat (Kirim tetap satu ketukan di menu bawah)
        if (savedInstanceState == null && isTaskRoot && intent?.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            startActivity(Intent(this, HostActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
            finish()
            return
        }
        Queue.init(this)
        RecvService.ensure(this) // 4.2: HP ikut bisa menerima
        if (Prefs.sendTo == "qr") Prefs.sendTo = "pc"  // 4.2.1: QR pindah ke layar sendiri
        savedInstanceState?.let {
            capName = it.getString("capName", "")
            capFolder = it.getString("capFolder", "")
            capCount = it.getInt("capCount", 0)
            @Suppress("DEPRECATION") it.getParcelableArrayList<android.net.Uri>("capUris")?.let { l -> capUris.addAll(l) }
        }
        val c: Context = this
        scr = Ui.screen(this, L.t("Kirim"), " ", back = false, nav = Ui.TAB_SEND, onRefresh = { reloadAll() })
        builtDark = Ui.dark
        val col = scr.content

        // 4.2.5: kartu pembaruan aplikasi ada di tab Perangkat (halaman pertama)

        // ---------- Kartu tujuan: laptop + folder ----------
        destCard = Ui.card(c, pad = 14)
        val rrow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val iconBox = FrameLayout(c)
        routeIcon = FrameLayout(c)
        iconBox.addView(routeIcon, FrameLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)))
        routeDot = Ui.dot(c, Ui.OK).apply { (background as android.graphics.drawable.GradientDrawable).setStroke(Ui.dp(c, 2), Ui.CARD) }
        iconBox.addView(routeDot, FrameLayout.LayoutParams(Ui.dp(c, 14), Ui.dp(c, 14), Gravity.BOTTOM or Gravity.END))
        rrow.addView(iconBox, LinearLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48)).apply { rightMargin = Ui.dp(c, 10) })
        val rcol = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        routeCap = Ui.caption(c, L.t("Ke komputer"))
        rcol.addView(routeCap)
        routeTitle = Ui.text(c, "", 16f, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        routeSub = Ui.text(c, "", 12f, false, Ui.MUTED).apply { maxLines = 2 }
        rcol.addView(routeTitle)
        rcol.addView(routeSub)
        rrow.addView(rcol, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        routeBtn = Ui.text(c, L.t("Ganti"), 14f, true, Ui.INK).apply {
            gravity = Gravity.CENTER
            minimumHeight = Ui.dp(c, 40)
            setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), 0)
            background = Ui.ripple(c, Ui.CARD, 12, Ui.LINE)
            isClickable = true
            isFocusable = true
            contentDescription = L.t("Ganti komputer tujuan")
            // Pilih PC tujuan (laptop Windows, laptop Linux, ...) atau hubungkan PC baru
            setOnClickListener {
                PcPicker.open(this@MainActivity, onQr = { goQr() }) {
                    shownRoute = ""; shownSub = ""; shownFolders = "-"
                    Conn.connect(this@MainActivity)
                    refresh()
                }
            }
        }
        routeBtn.visibility = View.GONE  // 4.3.3: diganti kotak perangkat (Lainnya… = daftar lengkap)
        rrow.addView(routeBtn, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.dp(c, 8) })
        destCard.addView(rrow)
        routeWarn = Ui.text(c, "", 13f, true, Ui.WARN_TX).apply {
            visibility = View.GONE
            background = Ui.rounded(c, Ui.WARN_BG, 12)
            setPadding(Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8))
        }
        destCard.addView(routeWarn, Ui.lp(c, t = 10))
        folderBlock = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        folderBlock.addView(View(c).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1)).apply { topMargin = Ui.dp(c, 12) })
        val fhead = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fhead.addView(Ui.caption(c, L.t("Ke folder")), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        folderHint = Ui.text(c, "", 12f, true, Ui.ACCENT)
        fhead.addView(folderHint)
        folderBlock.addView(fhead, Ui.lp(c, t = 12))
        folderAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, ArrayList(Prefs.folders))
        folderEdit = AutoCompleteTextView(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setAdapter(folderAdapter)
            threshold = 1
            setText(Prefs.startFolder())
            setDropDownBackgroundDrawable(Ui.rounded(c, Ui.CARD, 12, Ui.LINE))
        }
        Ui.styleInput(c, folderEdit, L.t("Ketik atau pilih folder"))
        folderEdit.textSize = 17f
        folderEdit.typeface = Ui.FONT_BOLD  // 4.3.8: huruf biasa, bukan mesin ketik
        folderEdit.minimumHeight = Ui.dp(c, 52)
        folderEdit.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), 0)
        folderEdit.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) { updateHint() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
        })
        // Ikon folder di kiri kolom: buka panel Pilih folder
        val frow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        frow.addView(FrameLayout(c).apply {
            isClickable = true
            isFocusable = true
            contentDescription = L.t("Pilih folder")
            background = Ui.ripple(c, Ui.FIELD, 12)
            setOnClickListener { openPicker() }
            addView(IconView(c, Icon.FOLDER, Ui.ACCENT, 22, 2f), FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
        }, LinearLayout.LayoutParams(Ui.dp(c, 52), Ui.dp(c, 52)).apply { rightMargin = Ui.dp(c, 8) })
        frow.addView(folderEdit, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        folderBlock.addView(frow, Ui.lp(c, t = 8))
        destCard.addView(folderBlock)
        peerNote = Ui.text(c, L.t("Masuk Galeri (foto) dan Download › DropBridge di HP itu."), 12f, false, Ui.MUTED).apply { visibility = View.GONE }
        destCard.addView(peerNote, Ui.lp(c, t = 10))

        col.addView(destCard, Ui.lp(c))

        // ---------- Muncul saat perlu: progres kirim ----------
        xferCard = Ui.card(c, pad = 14)
        xferCard.visibility = View.GONE
        xferTitle = Ui.text(c, "", 14f, true)
        xferCard.addView(xferTitle)
        xferBar = BarView(c).apply { fillColor = Ui.ACCENT; trackColor = Ui.FIELD }
        xferCard.addView(xferBar, Ui.lp(c, t = 8))
        xferSize = Ui.text(c, "", 12f, false, Ui.MUTED)
        xferCard.addView(xferSize, Ui.lp(c, t = 6))
        xferName = Ui.text(c, "", 12f, false, Ui.MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }
        xferCard.addView(xferName, Ui.lp(c, t = 2))
        col.addView(xferCard, Ui.lp(c, t = 12))

        // ---------- Muncul saat perlu: antrean menunggu laptop ----------
        warnCard = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.ripple(c, Ui.WARN_BG, 18, Ui.WARN_LINE)
            setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12))
            isClickable = true
            isFocusable = true
            visibility = View.GONE
            setOnClickListener { startActivity(Intent(c, QueueActivity::class.java)) }
        }
        warnCard.addView(IconView(c, Icon.CLOCK, Ui.WARN_TX, 22, 2f))
        warnText = Ui.text(c, "", 14f, true, Ui.WARN_TX).apply { setPadding(Ui.dp(c, 12), 0, 0, 0) }
        warnCard.addView(warnText, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        col.addView(warnCard, Ui.lp(c, t = 12))

        // ---------- Aksi utama ----------
        fotoBtn = Ui.iconButton(c, Icon.CAMERA, L.t("Foto langsung"), Ui.Kind.PRIMARY, 72, 18f) { if (DevTiles.peerValid()) startCapture(true) else checkReach { startCapture(true) } }.apply {
            background = Ui.ripple(c, Ui.FILL, 18)
        }
        col.addView(fotoBtn, Ui.lp(c, t = 12))
        pickBtn = Ui.iconButton(c, Icon.IMAGE, L.t("Pilih file"), Ui.Kind.SOFT, 56, 17f) { if (DevTiles.peerValid()) pickForPeer() else checkReach { pickForPc() } }
        col.addView(pickBtn, Ui.lp(c, t = 10))

        // ---------- Baris ikon ----------
        toolsBox = FrameLayout(c)
        col.addView(toolsBox, Ui.lp(c, t = 12))

        // ---------- 4.3.3: Kirim ke (kotak perangkat) ----------
        col.addView(DevTiles.header(this) { tilesSig = ""; shownRoute = ""; shownSub = ""; refresh() }, Ui.lp(c, t = 16))
        tilesBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tilesBox, Ui.lp(c, t = 8))
        col.addView(Ui.hintRow(this, L.t("Ketuk kotak = jadi tujuan."), L.t("Kirim ke"),
            L.t("Ketuk kotak = jadi tujuan (belum mengirim). Tahan = ★ favorit, selalu tampil walau tidak terjangkau.\n\nLainnya… = semua perangkat, juga yang tidak terjangkau. Kiriman ke komputer yang tidak terjangkau masuk Antrean dan terkirim sendiri.")), Ui.lp(c, t = 4, b = 8))

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        }
        if (!Peer.hasLogin()) {
            Status.line = if (Net.needsRelink()) Net.RELINK else "Belum tersambung ke komputer. Sambungkan di tab Perangkat."
        } else if (Status.line.isEmpty()) {
            Conn.connect(this)
        }
        AutoSend.schedule(this)
        refresh()
    }

    /** 4.2.9 (papan 47): ↻ di kepala layar = cek ulang sambungan laptop + daftar folder. */
    private fun reloadAll() {
        shownRoute = ""; shownFolders = "-"
        DevTiles.scan(this, force = true) { tilesSig = ""; shownRoute = ""; shownSub = ""; refresh() }
        scr.spin(true)
        Beat.kick()
        Conn.connect(this)
        scr.root.postDelayed({ scr.spin(false); Ui.updated(this) }, 1500)
    }

    /** Baris ikon: Bagikan ke sekitar, Teks, Antrean (selalu, 4.3.8), Kompres foto (4.3.10). */
    private fun refreshTools(queued: Int) {
        val waiting = queued + Titip.all().size + Waiting.count()
        val key = "$waiting|${Prefs.photoMaxKb}|${Prefs.role}|${Share.active}"
        if (key == shownTools) return
        shownTools = key
        val items = ArrayList<Ui.Tool>()
        // 4.3.8 (papan 94): "Semua folder" (sama dengan tab File) diganti Antrean yang selalu tampil
        // 4.3.10 (papan 101): urutan Bagikan ke sekitar · Teks · Antrean · Kompres foto
        // 4.3: taruh file/teks untuk diambil sendiri oleh yang di sekitar (titik hijau = sedang dibagikan)
        items.add(Ui.Tool(L.t("Bagikan ke sekitar"), Icon.BROADCAST, on = if (Share.active) true else null) { startActivity(Intent(this, ShareNearActivity::class.java)) })
        items.add(Ui.Tool(L.t("Teks"), Icon.TEXT) { TextSheet.open(this) })
        // 4.3.8 (papan 94): "Semua folder" (sama dengan tab File) diganti Antrean yang selalu tampil
        items.add(Ui.Tool(L.t("Antrean"), Icon.QUEUE, badge = if (waiting > 0) waiting.toString() else null) { startActivity(Intent(this, QueueActivity::class.java)) })
        items.add(Ui.Tool(L.t("Kompres foto"), Icon.SHRINK, value = Ui.photoLabel(Prefs.photoMaxKb), dim = !Prefs.shrinkPhotos) {
            Ui.compressSheet(this) { shownTools = ""; refresh() }
        })
        toolsBox.removeAllViews()
        toolsBox.addView(Ui.tools(this, items), FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
    }

    private fun refreshFolders() {
        val key = Prefs.folders.joinToString("|")
        if (key == shownFolders) return
        shownFolders = key
        folderAdapter.clear()
        folderAdapter.addAll(Prefs.folders)
        updateHint()
    }

    /** 4.3.3: tujuan HP lain: pilih file lalu kirim (tidak terjangkau = titip). */
    private fun pickForPeer() {
        val id = DevTiles.peer
        val f = DevTiles.foundFor(id)
        if (f != null) PeerSendActivity.open(this, f)
        else if (Peer.linkById(id) != null) PeerSendActivity.openOffline(this, id, DevTiles.peerName(id))
        else { DevTiles.peer = ""; refresh() }
    }

    /** Kotak perangkat: dibangun ulang hanya bila isinya berubah. */
    private fun refreshTiles(force: Boolean = false) {
        val items = DevTiles.items()
        val sig = DevTiles.signature(items) + "|" + Ui.dark
        if (!force && sig == tilesSig) return
        tilesSig = sig
        tilesBox.removeAllViews()
        tilesBox.addView(DevTiles.grid(this, items, 3, qr = { goQr() }) { shownRoute = ""; shownSub = ""; shownFolders = "-"; tilesSig = ""; refresh() })
    }

    private fun pickForPc() {
        val folder = target() ?: return
        Prefs.lastFolder = folderEdit.text.toString().trim()
        startActivity(Intent(this, SendActivity::class.java)
            .putExtra("pick", true)
            .putExtra("direct", true)
            .putExtra("folder", folder))
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("capName", capName)
        out.putString("capFolder", capFolder)
        out.putInt("capCount", capCount)
        out.putParcelableArrayList("capUris", ArrayList(capUris))
    }

    /** Buka kamera; foto disimpan di cache aplikasi lalu masuk antrean folder terpilih. */
    private fun startCapture(first: Boolean) {
        if (first) {
            capUris.clear()
            if (DevTiles.peerValid()) capFolder = "\u0000peer"  // 4.3.3: ke HP lain, bukan antrean laptop
            else {
                val folder = target() ?: return
                Prefs.lastFolder = folderEdit.text.toString().trim()
                capFolder = folder
            }
            capCount = 0
        }
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
        capName = "IMG_${stamp}_${capCount + 1}.jpg"
        val uri = CaptureProvider.uriFor(capName)
        val i = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(android.provider.MediaStore.EXTRA_OUTPUT, uri)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = android.content.ClipData.newRawUri("foto", uri)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, 31)
        } catch (e: Exception) {
            Toast.makeText(this, L.t("Aplikasi kamera tidak ditemukan"), Toast.LENGTH_LONG).show()
            capName = ""
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 31 || capName.isEmpty()) return
        val f = java.io.File(CaptureProvider.dir(this), capName)
        val name = capName
        capName = ""
        if (resultCode == RESULT_OK && f.isFile && f.length() > 0 && capFolder == "\u0000peer") {
            capCount++
            capUris.add(CaptureProvider.uriFor(name))
            Toast.makeText(this, L.f("Foto ke-{} siap dikirim", capCount), Toast.LENGTH_SHORT).show()
            startCapture(false)
            return
        }
        if (capFolder == "\u0000peer") {  // kamera ditutup: kirim semua foto ke HP tujuan
            f.delete()
            val id = DevTiles.peer
            if (capUris.isNotEmpty() && id.isNotEmpty()) PeerSendActivity.sendNow(this, DevTiles.foundFor(id), id, DevTiles.peerName(id), ArrayList(capUris), Prefs.shrinkPhotos)
            capUris.clear(); capCount = 0; capFolder = ""
            return
        }
        if (resultCode == RESULT_OK && f.isFile && f.length() > 0) {
            capCount++
            val n = capCount
            val folder = capFolder
            val shrink = Prefs.shrinkPhotos
            val app = applicationContext
            Thread {
                val ok = Queue.addFile(f, name, folder, shrink, Queue.autoMode(folder)) != null
                runOnUiThread {
                    if (ok) {
                        Toast.makeText(app, L.f("Foto ke-{} masuk antrean {}", n, pathLabel(folder)), Toast.LENGTH_SHORT).show()
                        if (!UploadService.running) UploadService.start(this)
                    } else {
                        Toast.makeText(app, L.t("Foto gagal disimpan"), Toast.LENGTH_SHORT).show()
                    }
                }
            }.start()
            startCapture(false) // lanjut foto berikutnya; tekan kembali di kamera untuk selesai
        } else {
            f.delete()
            if (capCount > 0) {
                Toast.makeText(this, L.f("Selesai: {} foto masuk antrean {}", capCount, pathLabel(capFolder)), Toast.LENGTH_LONG).show()
            } else if (resultCode == RESULT_OK) {
                Toast.makeText(this, L.t("Kamera tidak menyimpan foto. Coba aplikasi kamera lain."), Toast.LENGTH_LONG).show()
            }
            capCount = 0
        }
    }

    private fun refresh() {
        Beat.tick()
        Waiting.refresh()  // 4.3.8: file yang menunggu untuk HP ini di komputer lain (paling sering tiap 20 detik)
        val line = Status.line
        val ok = Beat.alive()
        Ui.setChip(scr.chip, if (Host.server != null) L.t("Berbagi aktif") else "")
        // 4.3.8 (papan 89): di bawah judul selalu status HP ini; status tujuan ada di kartu tujuan
        val me = Ui.meLine()
        if (me.toString() != shownSub) {
            shownSub = me.toString()
            scr.subtitle.text = me
            scr.subtitle.visibility = View.VISIBLE
        }
        refreshRoute(ok, line)
        refreshFolders()
        refreshTiles()
        // Menunggu izin dari laptop: cek lagi tiap 4 detik sampai diizinkan atau ditolak
        val now0 = System.currentTimeMillis()
        if (line == Net.PENDING && !Conn.busy && now0 - pendingAt > 4000) {
            pendingAt = now0
            Conn.connect(this)
        }

        val n = Queue.all().size
        refreshTools(n)
        // Antrean hanya diberi kartu bila laptop tak terjangkau: foto tetap aman, terkirim sendiri nanti
        if (n > 0 && !ok && !UploadService.running) {
            warnText.text = L.f("{} file menunggu komputer. Terkirim sendiri begitu terjangkau.", n)
            warnCard.visibility = View.VISIBLE
        } else warnCard.visibility = View.GONE

        val sending = Xfer.active && Xfer.count > 0
        if (sending) {
            xferCard.visibility = View.VISIBLE
            val cur = Uploader.currentId
            val dest = Queue.all().firstOrNull { it.id == cur }?.folder
            xferTitle.text = L.f("Mengirim {} dari {}", Xfer.index, Xfer.count) + if (dest != null) L.f(" ke {}", Queue.label(dest)) else ""
            xferName.text = Xfer.name
            xferBar.fraction = Xfer.percent() / 100f
            val eta = Xfer.eta()
            xferSize.text = L.f("{} dari {}", Xfer.size(Xfer.sentTotal), Xfer.size(Xfer.totalBytes)) +
                (if (Xfer.speed > 0) " · ${Xfer.rate(Xfer.speed)}" else "") +
                (if (eta.isNotEmpty()) " · $eta" else "")
        } else {
            xferCard.visibility = View.GONE
        }
    }

    /** Pindah tujuan ke "HP tanpa aplikasi": berbagi dinyalakan, QR tampil di kartu tujuan. */
    private fun goQr() {
        // 4.2.1: layar tersendiri "Ke HP tanpa aplikasi" (pilih file dulu, lalu QR). Tujuan Kirim tetap laptop.
        Prefs.sendTo = "pc"
        shownRoute = ""; shownSub = ""
        startActivity(Intent(this, ShareActivity::class.java).putExtra("pick", true))
    }

    /** Laptop tujuan tidak terjangkau: beri tahu dulu, file tetap bisa masuk antrean. */
    private fun checkReach(go: () -> Unit) {
        if (!Peer.hasLogin() || Beat.alive() || Status.line == Net.PENDING || Conn.busy) { go(); return }
        val pc = Prefs.pcName.ifEmpty { L.t("Komputer") }
        val seen = Beat.lastSeen().removePrefix(" · ")
        AlertDialog.Builder(this)
            .setTitle(L.f("{} tidak terjangkau", pc))
            .setMessage((if (seen.isNotEmpty()) "${seen.replaceFirstChar { it.uppercase() }}. " else "") +
                L.f("File masuk antrean dan terkirim sendiri saat {} muncul lagi.", pc))
            .setPositiveButton(L.t("Masukkan antrean")) { _, _ -> go() }
            .setNegativeButton(L.t("Batal"), null).show()
    }

    private fun refreshRoute(ok: Boolean, line: String) {
        val c: Context = this
        val searching = !ok && (Conn.busy || line.startsWith("Mencari"))
        val addr = Net.current.ifEmpty { Prefs.server }.removePrefix("http://").removeSuffix(":8000")
        val state = when {
            searching -> "search"
            line == Net.PENDING -> "pending"
            ok && Net.viaRemote -> "net"
            ok -> "lan"
            !Peer.hasLogin() -> "nopin"
            else -> "fail"
        }
        val appV = Ui.appVersion(c)
        val pcV = Prefs.pcVersion
        val pc = Prefs.pcName.ifEmpty { if (addr.isEmpty()) "PC" else addr }
        val os = if (Prefs.pcOs.isNotEmpty()) " · ${Prefs.pcOs}" else ""
        val peer = if (DevTiles.peerValid()) DevTiles.peer else ""
        val key = "$state|$addr|$line|${Beat.lastSeen()}|$pcV|$pc|$os|${Prefs.role}|$peer|${if (peer.isEmpty()) "" else DevTiles.peerSub(peer)}"
        if (key == shownRoute) return
        shownRoute = key
        folderBlock.visibility = if (peer.isEmpty()) View.VISIBLE else View.GONE
        peerNote.visibility = if (peer.isEmpty()) View.GONE else View.VISIBLE
        if (peer.isNotEmpty()) {  // 4.3.3: tujuan HP lain
            val here = DevTiles.foundFor(peer) != null
            routeCap.text = L.t("Ke HP")
            routeIcon.removeAllViews()
            routeIcon.background = Ui.rounded(c, if (here) Ui.SOFT else Ui.FIELD, 12)
            routeIcon.addView(IconView(c, Icon.PHONE, if (here) Ui.ACCENT else Ui.HINT, 22, 2f), FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
            Ui.setDot(routeDot, if (here) Ui.OK else Ui.PENDING)
            routeTitle.text = DevTiles.peerName(peer)
            routeSub.text = DevTiles.peerSub(peer)
            routeSub.visibility = View.VISIBLE
            routeWarn.visibility = View.GONE
            destCard.contentDescription = L.f("Ke HP {}. {}", routeTitle.text, routeSub.text)
            return
        }
        routeCap.text = L.t("Ke komputer")
        data class R(val icon: Int, val fg: Int, val bg: Int, val dot: Int, val title: String, val sub: String)
        val r = when (state) {
            "search" -> R(Icon.LAPTOP, Ui.MUTED, Ui.FIELD, Ui.MUTED, pc, L.t("Mencari di Wi-Fi, lalu lewat internet..."))
            "pending" -> R(Icon.LAPTOP, Ui.WARN_TX, Ui.WARN_BG, Ui.PENDING, pc, L.t("Menunggu izin. Tekan Izinkan di komputer."))
            "lan" -> R(Icon.LAPTOP, Ui.ACCENT, Ui.SOFT, Ui.OK, "$pc$os", if (Prefs.role == "send") L.t("Hanya kirim") else "")
            "net" -> R(Icon.GLOBE, Ui.ACCENT, Ui.SOFT, Ui.OK, "$pc$os", L.t("Lewat internet (Tailscale), pakai kuota"))
            "nopin" -> R(Icon.LAPTOP, Ui.MUTED, Ui.FIELD, Ui.MUTED, L.t("Belum tersambung"), L.t("Ketuk Ganti, lalu pilih komputer"))
            else -> R(Icon.LAPTOP, Ui.WARN_TX, Ui.WARN_BG, Ui.PENDING, "$pc$os", L.f("Tidak terjangkau{}. Foto tetap masuk antrean.", Beat.lastSeen()))
        }
        routeIcon.removeAllViews()
        routeIcon.background = Ui.rounded(c, r.bg, 12)
        routeIcon.addView(IconView(c, r.icon, r.fg, 22, 2f), FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
        Ui.setDot(routeDot, r.dot)
        routeTitle.text = r.title
        routeSub.text = r.sub
        routeSub.visibility = if (r.sub.isEmpty()) View.GONE else View.VISIBLE
        routeBtn.text = if (state == "nopin") L.t("Pilih") else L.t("Ganti")
        destCard.contentDescription = L.f("Ke komputer {}. {}", r.title, r.sub)
        // Laptop lain ada di Wi-Fi ini (dari Conn): tawarkan, tidak pindah sendiri
        val other = line.substringAfter("terjangkau. ", "").takeIf { it.contains("ada di Wi-Fi ini") }
        when {
            other != null -> { routeWarn.text = L.f("{} ada di Wi-Fi ini: ketuk kotaknya di Kirim ke untuk mengirim ke sana.", other.substringBefore(" ada di Wi-Fi ini")); routeWarn.visibility = View.VISIBLE }
            // 4.3.8 (papan 89): versi beda cukup tanda kecil di sini; kartu Perbarui ada di tab Perangkat
            (state == "lan" || state == "net") && Ui.versionMismatch(appV, pcV) -> {
                routeWarn.visibility = View.GONE
                val t = android.text.SpannableStringBuilder(routeSub.text.ifEmpty { "" })
                if (t.isNotEmpty()) t.append(" · ")
                val st = t.length
                t.append(L.t("● perlu diperbarui"))
                t.setSpan(android.text.style.ForegroundColorSpan(Ui.WARN_TX), st, t.length, 0)
                routeSub.text = t
                routeSub.visibility = View.VISIBLE
            }
            else -> routeWarn.visibility = View.GONE
        }
    }

    override fun onResume() {
        RecvService.ensure(this)
        super.onResume()
        if (Ui.themeStale(this, builtDark)) { recreate(); return }
        shownTools = ""
        tilesSig = ""
        DevTiles.scan(this) { tilesSig = ""; shownRoute = ""; shownSub = ""; refresh() }
        Beat.kick()
        NetWatch.start(this)
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        NetWatch.stop(this)
        handler.removeCallbacks(ticker)
    }
}
