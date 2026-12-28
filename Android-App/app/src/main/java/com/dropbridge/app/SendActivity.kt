package com.dropbridge.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Layar yang muncul dari menu Bagikan: pilih folder tujuan di PC lalu kirim. */
class SendActivity : Activity() {

    private var uris: List<Uri> = emptyList()
    private var sharedText: String = ""
    private lateinit var info: TextView
    private lateinit var info2: TextView
    private lateinit var chips: LinearLayout
    private lateinit var chipScroll: android.widget.HorizontalScrollView
    private lateinit var folderHint: TextView
    private lateinit var hint: TextView
    private lateinit var shrinkSwitch: android.widget.Switch
    private lateinit var folderEdit: AutoCompleteTextView
    private lateinit var sendBtn: Button
    private lateinit var folderAdapter: ArrayAdapter<String>
    private var known: List<String> = emptyList()

    // Kartu Nama file: "asli" | "otomatis" | "sendiri" (sendiri hanya berlaku untuk kiriman ini)
    private var nameMode = Prefs.nameMode
    private var customBase = ""
    private val perFile = HashMap<Int, String>()      // nomor file -> nama tanpa ekstensi (Ubah satu per satu)
    private val nameCache = HashMap<Int, String>()
    private lateinit var nameCard: LinearLayout
    // 4.3.3 (papan 68): dari menu Bagikan, tujuan dipilih dengan kotak perangkat (laptop, HP lain, tanpa aplikasi)
    private var fromShare = false
    private lateinit var fcard: LinearLayout
    private lateinit var tgtCap: TextView
    private lateinit var tgtName: TextView
    private lateinit var tgtSub: TextView
    private lateinit var tgtIcon: android.widget.FrameLayout
    private lateinit var peerNote: TextView
    private var tilesBox: LinearLayout? = null
    private var tilesSig = ""
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { renderTarget(); ui.postDelayed(this, 2000) } }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    @Suppress("DEPRECATION")
    private fun streamOf(i: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streamsOf(i: Intent): List<Uri> {
        val l: ArrayList<Uri>? =
            if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
        // 4.3.5: Galeri dengan banyak foto bisa mengirim daftar EXTRA_STREAM yang tidak lengkap; ClipData berisi semuanya.
        // Gabungkan keduanya (tanpa dobel) supaya 58 foto terbaca 58.
        val out = LinkedHashSet<Uri>()
        l?.let { out.addAll(it) }
        i.clipData?.let { cd -> for (k in 0 until cd.itemCount) cd.getItemAt(k).uri?.let { out.add(it) } }
        return out.toList()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyTheme(this)
        Prefs.init(this)
        Queue.init(this)

        val i = intent
        if (i.action == Intent.ACTION_SEND) {
            val u = streamOf(i)
            val clip = i.clipData?.let { cd -> (0 until cd.itemCount).mapNotNull { cd.getItemAt(it).uri } } ?: emptyList()
            if (u != null || clip.isNotEmpty()) uris = (listOfNotNull(u) + clip).distinct()
            else sharedText = i.getStringExtra(Intent.EXTRA_TEXT) ?: ""
        } else if (i.action == Intent.ACTION_SEND_MULTIPLE) {
            uris = streamsOf(i)
        }

        known = Prefs.folders

        val c: android.content.Context = this
        sendBtn = Ui.button(c, L.t("Kirim"), Ui.Kind.PRIMARY, 56) { send() }
        val bar = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(Ui.button(c, L.t("Batal"), Ui.Kind.OUTLINE, 56) { finish() }, Ui.lp(c, 0, Ui.WRAP, r = 6, weight = 1f))
        bar.addView(sendBtn, Ui.lp(c, 0, Ui.WRAP, l = 6, weight = 2f))
        fromShare = uris.isNotEmpty()
        val s = Ui.screen(this, if (fromShare) L.t("Kirim ke…") else L.t("Kirim ke komputer"), null, back = true, bottom = bar)
        val col = s.content


        val summary = Ui.card(c, Ui.CARD, 14)
        val srow = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val ic = android.widget.FrameLayout(c).apply {
            background = Ui.rounded(c, Ui.SOFT, 14)
            addView(IconView(c, Icon.IMAGE, Ui.DEEP, 24, 1.8f), android.widget.FrameLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24), android.view.Gravity.CENTER))
        }
        srow.addView(ic, LinearLayout.LayoutParams(Ui.dp(c, 52), Ui.dp(c, 52)).apply { rightMargin = Ui.dp(c, 12) })
        val scol = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        info = Ui.text(c, "", 16f, true)
        info2 = Ui.text(c, "", 13f, false, Ui.MUTED)
        scol.addView(info)
        scol.addView(info2)
        srow.addView(scol, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        summary.addView(srow)
        col.addView(summary, Ui.lp(c))

        // Kartu tujuan (4.3.3) + kotak perangkat
        val tcard = Ui.card(c, pad = 14)
        val trow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        tgtIcon = android.widget.FrameLayout(c)
        trow.addView(tgtIcon, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)).apply { rightMargin = Ui.dp(c, 12) })
        val tcol = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        tgtCap = Ui.caption(c, "")
        tgtName = Ui.text(c, "", 16f, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        tgtSub = Ui.text(c, "", 12f, false, Ui.MUTED)
        tcol.addView(tgtCap); tcol.addView(tgtName); tcol.addView(tgtSub)
        trow.addView(tcol, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        tcard.addView(trow)
        peerNote = Ui.text(c, L.t("Masuk Galeri (foto) dan Download › DropBridge di HP itu. Folder dan Nama file hanya untuk komputer."), 12f, false, Ui.MUTED).apply { visibility = View.GONE }
        tcard.addView(peerNote, Ui.lp(c, t = 10))
        if (fromShare) {
            col.addView(tcard, Ui.lp(c, t = 12))
            col.addView(DevTiles.header(this) { tilesSig = ""; renderTarget() }, Ui.lp(c, t = 14))
            tilesBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
            col.addView(tilesBox, Ui.lp(c, t = 8))
        }

        // Folder tujuan: sama seperti tab Kirim (ikon folder = panel Pilih folder dengan subfolder)
        fcard = Ui.card(c, pad = 14)
        val fhead = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        fhead.addView(Ui.text(c, L.t("Folder tujuan di komputer"), 13f, true, Ui.MUTED), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        folderHint = Ui.text(c, "", 12f, true, Ui.ACCENT)
        fhead.addView(folderHint)
        fcard.addView(fhead)
        folderAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, ArrayList(known))
        folderEdit = AutoCompleteTextView(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setAdapter(folderAdapter)
            threshold = 1
            setText(Prefs.startFolder())
            setSelection(text.length)
            setDropDownBackgroundDrawable(Ui.rounded(c, Ui.CARD, 12, Ui.LINE))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { updateHint() }
            })
        }
        Ui.styleInput(c, folderEdit, L.t("Ketik atau pilih folder"))
        folderEdit.textSize = 18f
        folderEdit.setTypeface(folderEdit.typeface, android.graphics.Typeface.BOLD)
        folderEdit.minimumHeight = Ui.dp(c, 54)
        folderEdit.background = Ui.rounded(c, Ui.CARD, 14).also { it.setStroke(Ui.dp(c, 2), Ui.ACCENT) }
        val frow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        frow.addView(android.widget.FrameLayout(c).apply {
            isClickable = true
            isFocusable = true
            contentDescription = L.t("Pilih folder")
            background = Ui.ripple(c, Ui.SOFT2, 14)
            setOnClickListener { openPicker() }
            addView(IconView(c, Icon.FOLDER, Ui.ACCENT, 24, 2f), android.widget.FrameLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24), android.view.Gravity.CENTER))
        }, LinearLayout.LayoutParams(Ui.dp(c, 54), Ui.dp(c, 54)).apply { rightMargin = Ui.dp(c, 8) })
        frow.addView(folderEdit, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        fcard.addView(frow, Ui.lp(c, t = 8))
        hint = Ui.text(c, "", 13f, true, Ui.AMBER_TX).apply {
            setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10))
            background = Ui.rounded(c, Ui.AMBER_BG, 12)
            visibility = View.GONE
        }
        fcard.addView(hint, Ui.lp(c, t = 8))
        chips = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        chipScroll = android.widget.HorizontalScrollView(c).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }
        fcard.addView(chipScroll, Ui.lp(c, t = 10))
        col.addView(fcard, Ui.lp(c, t = 12))

        val shrinkCard = Ui.card(c, Ui.CARD, 14)
        val shrinkRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        val shrinkTexts = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        shrinkTexts.addView(Ui.text(c, L.f("Kompres foto (maks {})", Ui.photoLabel(if (Prefs.photoMaxKb > 0) Prefs.photoMaxKb else 500).let { if (it.endsWith("MB")) it else "$it KB" }), 16f, true, Ui.INK))
        shrinkTexts.addView(Ui.text(c, L.t("Matikan untuk kirim resolusi penuh, mis. foto liburan."), 13f, false, Ui.MUTED))
        shrinkRow.addView(shrinkTexts, LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        shrinkSwitch = android.widget.Switch(c).apply {
            isChecked = Prefs.shrinkPhotos
            setOnCheckedChangeListener { _, on -> Prefs.shrinkPhotos = on }
        }
        shrinkRow.addView(shrinkSwitch)
        shrinkCard.addView(shrinkRow)
        col.addView(shrinkCard, Ui.lp(c, t = 12))

        nameCard = Ui.card(c, Ui.CARD, 14)
        col.addView(nameCard, Ui.lp(c, t = 12))

        updateInfo()
        refreshChips()
        updateHint()
        loadFolders()

        if (uris.isEmpty() && sharedText.isEmpty() && i.getBooleanExtra("pick", false) && savedInstanceState == null) pick()
        if (fromShare) { renderTarget(); DevTiles.scan(this) { tilesSig = ""; renderTarget() } }
    }

    private fun pick() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(i, 7)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 7) return
        val list = ArrayList<Uri>()
        if (resultCode == RESULT_OK && data != null) {
            val clip = data.clipData
            if (clip != null) {
                for (k in 0 until clip.itemCount) list.add(clip.getItemAt(k).uri)
            } else {
                val d = data.data
                if (d != null) list.add(d)
            }
        }
        if (list.isEmpty()) {
            finish()
            return
        }
        uris = list
        if (intent.getBooleanExtra("direct", false)) {
            // Dari tab Kirim: folder sudah dipilih di sana, langsung masuk antrean.
            queueAndFinish(intent.getStringExtra("folder") ?: Prefs.lastFolder)
            return
        }
        updateInfo()
    }

    /** Teruskan file ke mode host. Disalin dulu, karena izin baca dari aplikasi lain bisa berakhir. */
    override fun onResume() { super.onResume(); if (fromShare) ui.post(tick) }
    override fun onPause() { super.onPause(); ui.removeCallbacks(tick) }

    /** 4.3.3: kartu tujuan + kotak perangkat; Folder dan Nama file hanya untuk laptop. */
    private fun renderTarget() {
        if (!fromShare) return
        val c: android.content.Context = this
        val peer = if (DevTiles.peerValid()) DevTiles.peer else ""
        val here: Boolean
        if (peer.isNotEmpty()) {
            here = DevTiles.foundFor(peer) != null
            tgtCap.text = L.t("Ke HP"); tgtName.text = DevTiles.peerName(peer); tgtSub.text = DevTiles.peerSub(peer)
        } else {
            val a = Pcs.active()
            here = Beat.alive()
            tgtCap.text = L.t("Ke komputer")
            tgtName.text = if (a.server.isEmpty()) L.t("Belum ada komputer") else a.label + if (a.os.isNotEmpty()) " · ${a.os}" else ""
            tgtSub.text = if (a.server.isEmpty()) L.t("Pilih tujuan di bawah") else if (here) L.t("Wi-Fi ini · siap") else L.t("Tidak terjangkau · antre")
        }
        tgtIcon.removeAllViews()
        tgtIcon.background = Ui.rounded(c, if (here) Ui.SOFT else Ui.FIELD, 12)
        tgtIcon.addView(IconView(c, if (peer.isNotEmpty()) Icon.PHONE else Icon.LAPTOP, if (here) Ui.ACCENT else Ui.HINT, 22, 2f),
            android.widget.FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), android.view.Gravity.CENTER))
        peerNote.visibility = if (peer.isEmpty()) View.GONE else View.VISIBLE
        fcard.visibility = if (peer.isEmpty()) View.VISIBLE else View.GONE
        nameCard.visibility = if (peer.isEmpty()) View.VISIBLE else View.GONE
        val name = tgtName.text.toString().substringBefore(" · ")
        info2.text = L.f("Siap dikirim ke {}", name)
        sendBtn.text = L.f("Kirim {} file ke {}", uris.size, name)
        val items = DevTiles.items()
        val sig = DevTiles.signature(items) + Ui.dark
        if (sig != tilesSig) {
            tilesSig = sig
            tilesBox?.removeAllViews()
            tilesBox?.addView(DevTiles.grid(this, items, 3, qr = { toOtherPhone() }) { tilesSig = ""; renderTarget() })
        }
    }

    private fun toOtherPhone() {
        sendBtn.isEnabled = false
        info2.text = L.t("Menyiapkan file untuk HP lain...")
        val list = uris
        val app = applicationContext
        Thread {
            val copied = ArrayList<String>()
            for (u in list) HostFiles.copyIn(app, u)?.let { copied.add(it) }
            runOnUiThread {
                if (copied.isEmpty()) {
                    Toast.makeText(this, L.t("File tidak bisa dibaca"), Toast.LENGTH_LONG).show()
                    sendBtn.isEnabled = true
                    return@runOnUiThread
                }
                startActivity(Intent(this, ShareActivity::class.java)
                    .putStringArrayListExtra("files", copied)
                    .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
                finish()
            }
        }.start()
    }

    private fun updateInfo() {
        when {
            uris.isNotEmpty() -> {
                info.text = L.f("{} file dipilih", uris.size)
                info2.text = L.t("Siap dikirim ke komputer")
                sendBtn.text = L.f("Kirim {} file", uris.size)
                sendBtn.isEnabled = true
                renderName()
            }
            sharedText.isNotEmpty() -> {
                info.text = L.t("Teks dibagikan")
                info2.text = sharedText.take(120)
                sendBtn.text = L.t("Kirim teks ke komputer")
                sendBtn.isEnabled = true
            }
            else -> {
                info.text = L.t("Belum ada file")
                info2.text = L.t("Pilih file dulu")
                sendBtn.text = L.t("Kirim")
                sendBtn.isEnabled = false
            }
        }
    }

    private fun refreshChips() {
        chips.removeAllViews()
        val c: android.content.Context = this
        val list = known.take(6)
        chipScroll.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        if (list.isNotEmpty()) chips.addView(Ui.text(c, L.t("Terakhir:"), 13f, false, Ui.MUTED), Ui.lp(c, Ui.WRAP, Ui.WRAP, r = 8))
        for (n in list) {
            chips.addView(Ui.text(c, pathLabel(n), 14f, true, Ui.DEEP).apply {
                background = Ui.rounded(c, Ui.SOFT, 999)
                setPadding(Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 14), Ui.dp(c, 8))
                isClickable = true
                setOnClickListener { setTarget(n) }
            }, Ui.lp(c, Ui.WRAP, Ui.WRAP, r = 8))
        }
    }

    private fun setTarget(p: String) {
        folderEdit.setText(p)
        folderEdit.setSelection(p.length)
        folderEdit.dismissDropDown()
    }

    /** Jalur folder dari ketikan: "A / B" → "A/B" (bagian kosong dibuang). */
    private fun cleanPath(t: String): String =
        t.split('/', '\\').map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }.joinToString("/")

    private fun openPicker() {
        FolderPicker.open(this, cleanPath(folderEdit.text.toString())) { p -> setTarget(p); loadFolders() }
    }

    private fun withinOneEdit(x: String, y: String): Boolean {
        val a = x.lowercase()
        val b = y.lowercase()
        if (a == b || Math.abs(a.length - b.length) > 1) return false
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        if (a.length == b.length) return a.substring(i + 1) == b.substring(i + 1)
        val s = if (a.length < b.length) a else b
        val l = if (a.length < b.length) b else a
        return s.substring(i) == l.substring(i + 1)
    }

    private fun updateHint() {
        val rawFolder = folderEdit.text.toString()
        val isRoot = FolderPicker.isRoot(rawFolder)
        val t = cleanPath(rawFolder)
        val exists = t.isNotEmpty() && known.any { it.equals(t, ignoreCase = true) }
        val depth = if (t.isEmpty()) 0 else t.count { it == '/' } + 1
        folderHint.text = when {
            isRoot -> L.t("Langsung di penyimpanan")
            t.isEmpty() -> ""
            depth > MAX_DEPTH -> L.f("Maks. {} tingkat", MAX_DEPTH)
            exists -> L.t("Sudah ada di komputer")
            t.contains('/') -> L.t("Subfolder baru")
            else -> L.t("Folder baru")
        }
        folderHint.setTextColor(if (depth > MAX_DEPTH) Ui.DANGER else if (exists || isRoot) Ui.ACCENT else Ui.MUTED)
        // Peringatan salah ketik: nama hampir sama dengan folder yang sudah ada
        val similar = if (!exists && !isRoot && t.length >= 4) known.filter { withinOneEdit(it, t) }.take(3) else emptyList()
        hint.text = L.f("Mirip dengan: {}. Salah ketik?", similar.joinToString(", ") { pathLabel(it) })
        hint.visibility = if (similar.isEmpty()) View.GONE else View.VISIBLE
        if (nameMode == "otomatis") renderName()
    }

    // ---------- Nama file ----------

    private fun folderNow(): String =
        if (FolderPicker.isRoot(folderEdit.text.toString())) "" else cleanPath(folderEdit.text.toString())

    /** Pola yang berlaku: "Nama folder 01" tidak bisa dipakai bila tujuannya Tanpa folder. */
    private fun effectivePattern(folder: String): String = when (Prefs.namePattern) {
        "folder" -> if (folder.isEmpty()) "foto" else "folder"
        "tanggal" -> "tanggal"
        else -> "foto"
    }

    private fun origName(i: Int): String = nameCache.getOrPut(i) { Queue.nameOf(this, uris[i]) }

    private fun chooseNameMode(key: String) {
        nameMode = key
        if (key != "sendiri") Prefs.nameMode = key
        renderName()
    }

    private fun renderName() {
        if (!::nameCard.isInitialized) return
        nameCard.visibility = if (uris.isEmpty()) View.GONE else View.VISIBLE
        if (uris.isEmpty()) return
        val c: android.content.Context = this
        nameCard.removeAllViews()
        nameCard.addView(Ui.text(c, L.t("Nama file"), 16f, true, Ui.INK))
        val seg = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(c, Ui.FIELD, 12)
            setPadding(Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4))
        }
        for ((key, label) in listOf("asli" to L.t("Asli"), "otomatis" to L.t("Otomatis"), "sendiri" to L.t("Sendiri"))) {
            val on = nameMode == key
            seg.addView(Ui.text(c, label, 14f, true, if (on) Ui.INK else Ui.MUTED).apply {
                gravity = android.view.Gravity.CENTER
                minimumHeight = Ui.dp(c, 44)
                isClickable = true
                isFocusable = true
                contentDescription = L.f("Nama file {}", label) + if (on) L.t(", dipilih") else ""
                background = if (on) Ui.rounded(c, Ui.CARD, 9, Ui.LINE) else null
                setOnClickListener { if (!on) chooseNameMode(key) }
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }
        nameCard.addView(seg, Ui.lp(c, t = 10))

        val folder = folderNow()
        var previewBox: TextView? = null
        var note = ""
        when (nameMode) {
            "otomatis" -> {
                val eff = effectivePattern(folder)
                val chipRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
                for ((key, label) in listOf("folder" to L.t("Nama folder 01"), "foto" to L.t("Foto 01"), "tanggal" to L.t("Tanggal 01"))) {
                    val off = key == "folder" && folder.isEmpty()
                    val on = !off && eff == key
                    chipRow.addView(Ui.text(c, label, 14f, true, if (on) Ui.DEEP else Ui.MUTED).apply {
                        background = if (on) Ui.rounded(c, Ui.SOFT, 999, Ui.ACCENT) else Ui.rounded(c, Ui.FIELD, 999)
                        setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10))
                        alpha = if (off) 0.5f else 1f
                        isClickable = !off
                        isFocusable = !off
                        contentDescription = label + if (off) L.t(", aktif bila memilih folder") else if (on) L.t(", dipilih") else ""
                        setOnClickListener { Prefs.namePattern = key; renderName() }
                    }, Ui.lp(c, Ui.WRAP, Ui.WRAP, r = 8))
                }
                nameCard.addView(android.widget.HorizontalScrollView(c).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(chipRow)
                }, Ui.lp(c, t = 10))
                if (folder.isEmpty()) nameCard.addView(Ui.text(c, L.t("\"Nama folder 01\" aktif bila memilih folder."), 12f, false, Ui.MUTED), Ui.lp(c, t = 6))
                note = L.t("Nomor diberikan komputer saat file sampai, dan lanjut dari nomor terakhir di folder.")
            }
            "sendiri" -> {
                nameCard.addView(Ui.caption(c, L.t("Nama dasar")), Ui.lp(c, t = 12))
                nameCard.addView(Ui.input(c, L.t("Mis. Lembar muat"), InputType.TYPE_CLASS_TEXT, customBase).apply {
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                        override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                        override fun afterTextChanged(e: Editable?) {
                            customBase = e?.toString() ?: ""
                            previewBox?.text = previewText()
                        }
                    })
                }, Ui.lp(c, t = 6))
                note = L.t("Kosong = nama asli. Nomor diberikan komputer saat file sampai.")
            }
            else -> note = L.t("Nama tetap seperti di HP. Pilihan bawaan.")
        }

        val pv = Ui.mono(Ui.text(c, previewText(), 13f, false, Ui.INK)).apply {
            background = Ui.rounded(c, Ui.FIELD, 12)
            setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10))
        }
        previewBox = pv
        nameCard.addView(Ui.caption(c, L.t("Hasilnya di komputer")), Ui.lp(c, t = 12))
        nameCard.addView(pv, Ui.lp(c, t = 6))
        nameCard.addView(Ui.text(c, note, 12f, false, Ui.MUTED), Ui.lp(c, t = 6))
        if (nameMode == "sendiri") {
            nameCard.addView(Ui.text(c, L.t("Ubah satu per satu ›"), 14f, true, Ui.ACCENT).apply {
                minimumHeight = Ui.dp(c, 44)
                gravity = android.view.Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                setOnClickListener { editEach() }
            }, Ui.lp(c, t = 4))
        }
    }

    /** Contoh nama hasil untuk 3 file pertama. */
    private fun previewText(): String {
        val n = uris.size
        val lines = ArrayList<String>()
        val folder = folderNow()
        for (i in 0 until minOf(3, n)) {
            val orig = origName(i)
            val ext = Queue.ext(orig)
            lines.add(
                when (nameMode) {
                    "otomatis" -> {
                        val base = when (effectivePattern(folder)) {
                            "folder" -> folder.substringAfterLast('/').trim().ifEmpty { L.t("Foto") }
                            "tanggal" -> java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                            else -> L.t("Foto")
                        }
                        base + " " + String.format(java.util.Locale.US, "%02d", i + 1) + ext
                    }
                    "sendiri" -> {
                        val per = perFile[i]
                        if (per != null) per + ext
                        else if (customBase.isBlank()) orig
                        else customBase.trim() + " " + String.format(java.util.Locale.US, "%02d", i + 1) + ext
                    }
                    else -> orig
                }
            )
        }
        if (n > 3) lines.add(L.f("… dan {} file lain", n - 3))
        return lines.joinToString("\n")
    }

    /** Dialog nama tiap file (hanya bagian depan; ekstensi tidak bisa terhapus). */
    private fun editEach() {
        val c: android.content.Context = this
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(c, 20), Ui.dp(c, 8), Ui.dp(c, 20), 0)
        }
        val edits = ArrayList<android.widget.EditText>()
        for (i in uris.indices) {
            val orig = origName(i)
            val ext = Queue.ext(orig)
            val stem = if (ext.isEmpty()) orig else orig.removeSuffix(ext)
            val e = Ui.input(c, L.t("Nama file"), InputType.TYPE_CLASS_TEXT, perFile[i] ?: stem)
            edits.add(e)
            val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
            row.addView(e, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            row.addView(Ui.text(c, ext, 14f, false, Ui.MUTED), Ui.lp(c, Ui.WRAP, Ui.WRAP, l = 8))
            box.addView(row, Ui.lp(c, t = 8))
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(L.t("Ubah nama satu per satu"))
            .setView(android.widget.ScrollView(c).apply { addView(box) })
            .setPositiveButton(L.t("Simpan")) { _, _ ->
                perFile.clear()
                for (i in edits.indices) {
                    val orig = origName(i)
                    val ext = Queue.ext(orig)
                    val stem = if (ext.isEmpty()) orig else orig.removeSuffix(ext)
                    val t = edits[i].text.toString().trim()
                    if (t.isNotEmpty() && t != stem) perFile[i] = t
                }
                renderName()
            }
            .setNegativeButton(L.t("Batal"), null)
            .show()
    }

    private fun loadFolders() {
        Thread {
            try {
                val base = Net.ensureServer() ?: return@Thread
                val token = Net.ensureToken(base)
                val names = Net.folders(base, token)
                runOnUiThread {
                    known = names
                    folderAdapter.clear()
                    folderAdapter.addAll(names)
                    folderAdapter.notifyDataSetChanged()
                    refreshChips()
                    updateHint()
                }
            } catch (e: Exception) {
                // PC tidak terjangkau: pakai daftar tersimpan, file tetap bisa masuk antrean.
            }
        }.start()
    }

    private fun send() {
        if (uris.isEmpty() && sharedText.isNotEmpty()) {
            sendBtn.isEnabled = false
            val text = sharedText
            Thread {
                var msg: String
                try {
                    val base = Net.ensureServer()
                    if (base == null) {
                        msg = L.t("Komputer tidak ditemukan.")
                    } else {
                        Net.sendText(base, Net.ensureToken(base), text)
                        msg = L.t("Teks terkirim ke komputer.")
                    }
                } catch (e: Exception) {
                    msg = L.f("Gagal: {}", L.tn(e.message))
                }
                runOnUiThread {
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                    finish()
                }
            }.start()
            return
        }

        if (uris.isEmpty()) return
        if (fromShare && DevTiles.peerValid()) {  // 4.3.3: ke HP lain
            val id = DevTiles.peer
            PeerSendActivity.sendNow(this, DevTiles.foundFor(id), id, DevTiles.peerName(id), uris, shrinkSwitch.isChecked)
            finish()
            return
        }
        if (FolderPicker.isRoot(folderEdit.text.toString())) { queueAndFinish(""); return }  // dipilih "Tanpa folder"
        val folder = cleanPath(folderEdit.text.toString())
        if (folder.count { it == '/' } + 1 > MAX_DEPTH) {
            Toast.makeText(this, L.f("Folder maksimal {} tingkat", MAX_DEPTH), Toast.LENGTH_SHORT).show()
            return
        }
        if (folder.isEmpty()) {
            android.app.AlertDialog.Builder(this)
                .setTitle(L.t("Folder tujuan belum diisi"))
                .setMessage(L.t("Kirim file ini ke \"Tanpa folder\" (langsung di folder penyimpanan komputer), atau isi nama folder dulu?"))
                .setPositiveButton(L.t("Kirim tanpa folder")) { _, _ -> queueAndFinish("") }
                .setNegativeButton(L.t("Isi folder dulu")) { _, _ -> folderEdit.requestFocus() }
                .show()
            return
        }
        queueAndFinish(folder)
    }

    private fun queueAndFinish(folder: String, only: List<Int>? = null, already: Int = 0) {
        sendBtn.isEnabled = false
        info2.text = L.t("Foto disalin dan dikecilkan dulu. Jangan tutup layar ini sampai selesai; lalu pengiriman jalan di latar.")
        val list = uris
        val todo = only ?: list.indices.toList()
        sendBtn.text = L.f("Menyiapkan {}/{}…", 0, todo.size)
        val app = applicationContext
        val shrink = shrinkSwitch.isChecked
        val label = if (folder.isEmpty()) L.t("Tanpa folder") else pathLabel(folder)
        val mode = nameMode
        val auto = if (mode == "otomatis") effectivePattern(folder) else ""
        val base = customBase.trim()
        val per = HashMap(perFile)
        Thread {
            val why = HashMap<Int, String>()
            val added = ArrayList<Item>()
            fun addOne(i: Int): Boolean {
                val u = list[i]
                val w: (String) -> Unit = { why[i] = it }
                // 4.3.7: salin dulu tanpa mengecilkan (cepat), kecilkan sesudah semua aman
                val got = when (mode) {
                    "otomatis" -> Queue.add(app, u, folder, false, auto, why = w)
                    "sendiri" -> when {
                        per.containsKey(i) -> Queue.add(app, u, folder, false, rename = per[i], why = w)
                        base.isNotEmpty() -> Queue.add(app, u, folder, false, "custom", base, why = w)
                        else -> Queue.add(app, u, folder, false, why = w)
                    }
                    else -> Queue.add(app, u, folder, false, why = w)
                }
                if (got != null) { why.remove(i); added.add(got) }
                return got != null
            }
            var n = 0
            val failed = ArrayList<Int>()
            for ((k, i) in todo.withIndex()) {
                runOnUiThread { sendBtn.text = L.f("Menyiapkan {}/{}…", k + 1, todo.size) }  // 4.3.5 (papan 81)
                if (addOne(i)) n++ else failed.add(i)
            }
            // 4.3.6: yang gagal dicoba sekali lagi selagi izin dari Galeri masih berlaku (file yang sudah dihapus Galeri tidak dicoba)
            if (failed.any { why[it]?.startsWith("FileNotFound") != true }) {
                Thread.sleep(600)
                val again = ArrayList(failed); failed.clear()
                for ((k, i) in again.withIndex()) {
                    runOnUiThread { sendBtn.text = L.f("Mencoba lagi {}/{}…", k + 1, again.size) }
                    if (why[i]?.startsWith("FileNotFound") == true) { failed.add(i); continue }
                    if (addOne(i)) n++ else failed.add(i)
                }
            }
            if (shrink) for ((k, it) in added.withIndex()) {
                runOnUiThread { sendBtn.text = L.f("Mengecilkan foto {}/{}…", k + 1, added.size) }
                Queue.shrinkItem(it)
            }
            if (folder.isNotEmpty()) Prefs.lastFolder = folder
            val total = already + n
            val all = already + todo.size
            if (failed.isNotEmpty()) {
                val kinds = failed.mapNotNull { why[it] }.groupingBy { it.substringBefore(':') }.eachCount()
                    .entries.joinToString(", ") { "${it.key} ×${it.value}" }
                val ex = failed.firstOrNull()?.let { why[it] } ?: ""
                Diag.note("Antrean: $total dari $all file masuk, ${failed.size} gagal dibaca ($kinds). Contoh: ${Queue.nameOf(app, list[failed[0]])} — $ex")
            }
            runOnUiThread {
                if (n > 0) UploadService.start(app)
                if (failed.isEmpty()) {
                    Toast.makeText(this, if (total > 0) L.f("{} file masuk antrean, dikirim ke {}", total, label) else L.t("File tidak bisa dibaca"), Toast.LENGTH_LONG).show()
                    finish()
                } else showFailed(folder, failed, total, all, label, failed.firstNotNullOfOrNull { why[it] } ?: "")
            }
        }.start()
    }

    /** 4.3.6: sebagian file gagal disalin ke antrean — jangan diam-diam; tawarkan coba lagi. */
    private fun showFailed(folder: String, failed: List<Int>, ok: Int, all: Int, label: String, reason: String) {
        val c: android.content.Context = this
        val (d, box) = Ui.sheet(this, L.f("{} dari {} file masuk antrean", ok, all))
        val r = when {
            reason.startsWith("FileNotFound") -> L.t("Galeri sudah menghapus file sementaranya sebelum sempat disalin. Bagikan lagi dari Galeri; bila terulang, matikan pilihan seperti \"Hapus info lokasi\" di menu Bagikan.")
            reason.startsWith("SecurityException") -> L.t("Galeri tidak memberi izin baca untuk file ini. Coba bagikan lagi dari Galeri dalam jumlah lebih sedikit.")
            reason.contains("ENOSPC", true) || reason.contains("No space", true) -> L.t("Ruang penyimpanan HP penuh. Kosongkan sedikit ruang, lalu coba lagi.")
            reason.startsWith("OutOfMemoryError") -> L.t("Memori HP penuh saat menyalin. Tutup aplikasi lain, lalu coba lagi.")
            else -> ""
        }
        box.addView(Ui.text(c, (L.f("{} file gagal dibaca.", failed.size) + " " + r).trim(), 14f, false, Ui.INK), Ui.lp(c, b = 6))
        if (ok > 0) box.addView(Ui.text(c, L.f("{} file sudah masuk antrean dan dikirim ke {}.", ok, label), 13f, false, Ui.MUTED), Ui.lp(c, b = 6))
        box.addView(Ui.text(c, L.t("Rincian tersimpan di Pengaturan › Salin info masalah."), 12f, false, Ui.MUTED), Ui.lp(c, b = 14))
        var retry = false
        if (!reason.startsWith("FileNotFound")) box.addView(Ui.button(c, L.f("Coba lagi yang gagal ({})", failed.size), Ui.Kind.PRIMARY, 52) { retry = true; d.dismiss() }, Ui.lp(c, b = 8))
        box.addView(Ui.button(c, L.t("Tutup"), Ui.Kind.OUTLINE, 52) { d.dismiss() })
        d.setOnDismissListener { if (retry) queueAndFinish(folder, failed, ok) else finish() }
        d.show()
    }
}
