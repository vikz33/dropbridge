package com.dropbridge.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Halaman Antrean: semua file yang menunggu PC, dikelompokkan per folder tujuan. */
class QueueActivity : Activity() {

    private var builtDark = false

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var scr: Screen
    private lateinit var statusView: TextView
    private lateinit var list: LinearLayout
    private lateinit var emptyView: TextView
    private lateinit var clearBtn: View
    private lateinit var pauseBtn: android.widget.Button
    private lateinit var routeBtn: android.widget.Button
    private var shown = "-"
    private lateinit var countView: TextView
    private lateinit var toggleAll: TextView
    private lateinit var heads: LinearLayout
    /** Folder yang dibuka. Sebelum pengguna menyentuh apa pun: satu folder = terbuka, dua atau lebih = tertutup. */
    private val openSet = HashSet<String>()
    private var touched = false
    private val bars = HashMap<String, android.widget.ProgressBar>()

    private val ticker = object : Runnable {
        override fun run() {
            Waiting.refresh()  // paling sering tiap 20 detik; refresh() di bawah membaca hasilnya
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        Queue.init(this)
        val c: Context = this
        scr = Ui.screen(this, L.t("Antrean"), null, back = true)
        builtDark = Ui.dark
        val col = scr.content

        val top = Ui.card(c)
        topCard = top
        statusView = Ui.text(c, "", 14f, false, Ui.INK)
        top.addView(statusView)
        top.addView(Ui.button(c, L.t("Kirim sekarang"), Ui.Kind.PRIMARY, 48) {
            if (Queue.all().isEmpty()) Status.line = "Antrean kosong."
            else if (Prefs.paused) Uploader.resume(this)
            else UploadService.start(this)
            refresh()
        }, Ui.lp(c, t = 12))
        val ctl = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        pauseBtn = Ui.button(c, L.t("Jeda"), Ui.Kind.OUTLINE, 44) {
            if (Prefs.paused) Uploader.resume(this) else Uploader.pause(this)
            refresh()
        }
        routeBtn = Ui.button(c, L.t("Cari jalur terbaik"), Ui.Kind.OUTLINE, 44) {
            Uploader.bestRoute(this)
            Toast.makeText(this, L.t("Mencari jalur terbaik. Antrean tidak berubah."), Toast.LENGTH_SHORT).show()
            refresh()
        }
        ctl.addView(pauseBtn, Ui.lp(c, 0, Ui.WRAP, r = 6, weight = 1f))
        ctl.addView(routeBtn, Ui.lp(c, 0, Ui.WRAP, l = 6, weight = 1f))
        top.addView(ctl, Ui.lp(c, t = 8))
        col.addView(top, Ui.lp(c))

        heads = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        countView = Ui.caption(c, "")
        heads.addView(countView, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        toggleAll = Ui.text(c, L.t("Buka semua"), 14f, true, Ui.ACCENT).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            minimumHeight = Ui.dp(c, 44)
            isClickable = true
            isFocusable = true
            setOnClickListener { toggleEverything() }
        }
        heads.addView(toggleAll)
        col.addView(heads, Ui.lp(c, t = 12))

        list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list, Ui.lp(c))
        emptyView = Ui.text(c, L.t("Antrean kosong. Semua file sudah terkirim."), 14f, false, Ui.MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(c, 24), 0, Ui.dp(c, 24))
        }
        col.addView(emptyView, Ui.lp(c))
        // 4.3.8 (papan 95): titipan ke HP lain + yang menunggu untuk HP ini di komputer lain
        others = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(others, Ui.lp(c))
        Waiting.refresh(force = true) { runOnUiThread { othersSig = "-"; refresh() } }

        clearBtn = Ui.button(c, L.t("Kosongkan semua antrean"), Ui.Kind.DANGER, 48) {
            AlertDialog.Builder(this)
                .setMessage(L.t("Hapus semua file di antrean? File yang belum terkirim tidak akan dikirim."))
                .setPositiveButton(L.t("Hapus")) { _, _ ->
                    val keep = Uploader.currentId
                    Queue.removeAll(Queue.all().map { it.id }.filter { it != keep })
                    shown = "-"
                    refresh()
                }
                .setNegativeButton(L.t("Batal"), null)
                .show()
        }
        col.addView(clearBtn, Ui.lp(c, t = 16))
        refresh()
    }

    private fun movable(ids: List<String>): List<String> = ids.filter { it != Uploader.currentId }

    /** Folder yang sedang terbuka sekarang. */
    private fun effectiveOpen(folders: List<String>): Set<String> =
        if (touched) openSet.filter { it in folders }.toSet() else if (folders.size == 1) folders.toSet() else emptySet()

    private fun toggleFolder(folder: String, folders: List<String>) {
        val now = effectiveOpen(folders).toMutableSet()
        if (!now.add(folder)) now.remove(folder)
        openSet.clear(); openSet.addAll(now); touched = true
        shown = "-"
        refresh()
    }

    private fun toggleEverything() {
        val folders = Queue.groups().map { it.first }
        val now = effectiveOpen(folders)
        openSet.clear()
        if (now.size < folders.size) openSet.addAll(folders)
        touched = true
        shown = "-"
        refresh()
    }

    /** Dialog pilih folder baru untuk file di antrean. */
    private fun askFolder(title: String, current: String, ids: List<String>) {
        val ok = movable(ids)
        if (ok.isEmpty()) {
            Toast.makeText(this, L.t("File ini sedang dikirim, tunggu sebentar."), Toast.LENGTH_SHORT).show()
            return
        }
        val c: Context = this
        val box = AutoCompleteTextView(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setAdapter(ArrayAdapter(c, android.R.layout.simple_dropdown_item_1line, ArrayList(Prefs.folders)))
            threshold = 1
            setText(current)
            setSelection(current.length)
        }
        Ui.styleInput(c, box, L.t("Nama folder, kosongkan = Tanpa folder"))
        val wrap = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(c, 20), Ui.dp(c, 8), Ui.dp(c, 20), 0)
            addView(box, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton(L.t("Pindahkan")) { _, _ ->
                val f = box.text.toString().trim()
                Queue.setFolder(ok, f)
                shown = "-"
                refresh()
                Toast.makeText(this, L.f("{} file akan dikirim ke {}", ok.size, Queue.label(f)), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(L.t("Batal"), null)
            .show()
    }

    private fun askRemove(msg: String, ids: List<String>) {
        val ok = movable(ids)
        if (ok.isEmpty()) {
            Toast.makeText(this, L.t("File ini sedang dikirim, tunggu sebentar."), Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setMessage(msg)
            .setPositiveButton(L.t("Hapus")) { _, _ ->
                Queue.removeAll(ok)
                shown = "-"
                refresh()
            }
            .setNegativeButton(L.t("Batal"), null)
            .show()
    }

    private fun smallBtn(c: Context, label: String, color: Int, onClick: () -> Unit): TextView =
        Ui.text(c, label, 14f, true, color).apply {
            gravity = Gravity.CENTER
            minimumHeight = Ui.dp(c, 44)
            setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), 0)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private var others: LinearLayout? = null
    private var topCard: View? = null
    private var othersSig = "-"

    private fun fmtSize(n: Long): String = when {
        n >= 1_048_576 -> String.format(L.locale(), "%.1f MB", n / 1_048_576.0)
        n >= 1024 -> "${n / 1024} KB"
        else -> "$n B"
    }

    /** 4.3.8: bagian "Titip ke HP" dan "Menunggu untuk HP ini". */
    private fun renderOthers() {
        val box = others ?: return
        val titip = Titip.all().groupBy { it.peer }
        val wait = Waiting.list
        val sig = titip.entries.joinToString("|") { it.key + ":" + it.value.size } + "#" + wait.joinToString("|") { it.id + ":" + it.items.joinToString(",") { i -> i.name + i.status } }
        if (sig == othersSig) return
        othersSig = sig
        box.removeAllViews()
        val c: Context = this
        if (titip.isNotEmpty()) {
            box.addView(Ui.caption(c, L.t("DARI HP INI · TITIP KE HP")), Ui.lp(c, t = 16))
            for ((peer, items) in titip) {
                val name = DevTiles.peerName(peer)
                val card = Ui.card(c)
                card.addView(Ui.text(c, name, 15f, true))
                card.addView(Ui.text(c, L.f("{} file menunggu · terkirim sendiri saat {} terjangkau", items.size, name), 13f, false, Ui.MUTED), Ui.lp(c, t = 2))
                card.addView(Ui.button(c, L.t("Lihat titipan"), Ui.Kind.OUTLINE, 44) {
                    Titip.sheet(this, peer, name) { othersSig = "-"; shown = "-"; refresh() }
                }, Ui.lp(c, t = 10))
                box.addView(card, Ui.lp(c, t = 6))
            }
        }
        if (wait.isNotEmpty()) {
            box.addView(Ui.caption(c, L.t("MENUNGGU UNTUK HP INI")), Ui.lp(c, t = 16))
            for (f in wait) {
                val card = Ui.card(c)
                card.addView(Ui.text(c, L.f("Dari {}", f.name), 15f, true))
                card.addView(Ui.text(c, L.f("{} file belum sampai ke HP ini", f.items.size), 13f, false, Ui.MUTED), Ui.lp(c, t = 2))
                for (it in f.items.take(5)) {
                    val st = when (it.status) {
                        "sending" -> L.t("sedang dikirim")
                        "asking" -> L.t("menunggu jawaban")
                        "offline" -> L.t("HP tidak terjangkau")
                        else -> L.t("menunggu")
                    }
                    card.addView(Ui.text(c, "• " + it.name + "  ·  " + fmtSize(it.size) + "  ·  " + st, 13f, false, Ui.INK).apply {
                        maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                    }, Ui.lp(c, t = 4))
                }
                if (f.items.size > 5) card.addView(Ui.text(c, L.f("dan {} file lagi", f.items.size - 5), 13f, false, Ui.MUTED), Ui.lp(c, t = 4))
                card.addView(Ui.button(c, L.t("Terima sekarang"), Ui.Kind.PRIMARY, 44) {
                    RecvService.ensure(this)
                    Waiting.kick(f) { ok ->
                        runOnUiThread {
                            Toast.makeText(this, if (ok) L.f("{} mulai mengirim ke HP ini.", f.name) else L.f("{} tidak bisa dihubungi.", f.name), Toast.LENGTH_SHORT).show()
                        }
                        Thread.sleep(3000)
                        Waiting.refresh(force = true) { runOnUiThread { othersSig = "-"; refresh() } }
                    }
                }, Ui.lp(c, t = 10))
                box.addView(card, Ui.lp(c, t = 6))
            }
        }
    }

    private fun refresh() {
        renderOthers()
        val groups = Queue.groups()
        val cur = Uploader.currentId
        val total = groups.sumOf { it.second.size }
        pauseBtn.text = if (Prefs.paused) L.t("Lanjut") else L.t("Jeda")
        val ctlOn = total > 0
        pauseBtn.visibility = if (ctlOn) View.VISIBLE else View.GONE
        routeBtn.visibility = if (ctlOn) View.VISIBLE else View.GONE
        val route = when {
            Net.current.isEmpty() -> ""
            Net.viaRemote -> L.t("\nJalur: Tailscale (lewat internet, bisa lebih lambat)")
            else -> L.t("\nJalur: jaringan lokal")
        }
        statusView.text = when {
            total == 0 -> L.t("Tidak ada file dari HP ini yang menunggu komputer.")
            Prefs.paused -> L.f("Dijeda. {} file menunggu. Ketuk Lanjut untuk mengirim.{}", total, route)
            UploadService.running || cur.isNotEmpty() -> L.f("{} file di antrean · {}{}", total, L.t(Status.line), route)
            Prefs.autoSend -> L.f("{} file menunggu komputer. Terkirim sendiri begitu komputer terjangkau.", total)
            else -> L.f("{} file menunggu komputer. Ketuk Kirim sekarang saat komputer terjangkau.", total)
        }
        emptyView.visibility = if (total == 0 && Titip.all().isEmpty() && Waiting.list.isEmpty()) View.VISIBLE else View.GONE
        topCard?.visibility = if (total == 0) View.GONE else View.VISIBLE  // 4.3.8: kosong = cukup satu kalimat, tanpa tombol
        clearBtn.visibility = if (total == 0) View.GONE else View.VISIBLE

        val folders = groups.map { it.first }
        val opened = effectiveOpen(folders)
        countView.text = L.f("{} FOLDER · {} FILE", groups.size, total)
        heads.visibility = if (total == 0) View.GONE else View.VISIBLE
        toggleAll.visibility = if (groups.size < 2) View.GONE else View.VISIBLE
        toggleAll.text = if (opened.size >= groups.size) L.t("Ciutkan semua") else L.t("Buka semua")
        for ((_, bar) in bars) bar.progress = Xfer.percent()

        val sig = groups.joinToString("|") { g -> g.first + ":" + g.second.joinToString(",") { it.id } } + "#" + cur + "#" + opened.sorted().joinToString(",")
        if (sig == shown) return
        shown = sig
        list.removeAllViews()
        bars.clear()
        val c: Context = this
        for ((folder, items) in groups) {
            val isOpen = folder in opened
            val sending = items.any { it.id == cur }
            val card = Ui.card(c)
            val head = LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = Ui.dp(c, 52)
                isClickable = true
                isFocusable = true
                contentDescription = L.f("{}, {} file, ", Queue.label(folder), items.size) + if (isOpen) L.t("terbuka. Ketuk untuk menutup.") else L.t("tertutup. Ketuk untuk membuka.")
                setOnClickListener { toggleFolder(folder, folders) }
            }
            head.addView(IconView(c, Icon.FOLDER, Ui.ACCENT, 24, 2f))
            val ht = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 8), 0) }
            ht.addView(Ui.text(c, Queue.label(folder), 17f, true))
            ht.addView(Ui.text(c, L.f("{} file · {}", items.size, Xfer.size(items.sumOf { it.size })), 13f, false, Ui.MUTED))
            if (sending && !isOpen) {
                val bar = android.widget.ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = Xfer.percent()
                    progressTintList = android.content.res.ColorStateList.valueOf(Ui.ACCENT)
                }
                bars[folder] = bar
                ht.addView(bar, Ui.lp(c, h = Ui.dp(c, 8), t = 6))
            }
            head.addView(ht, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            head.addView(Ui.text(c, if (sending) L.t("Mengirim") else L.t("Menunggu"), 12f, true, if (sending) Ui.DEEP else Ui.MUTED).apply {
                background = Ui.rounded(c, if (sending) Ui.SOFT else Ui.FIELD, 999)
                setPadding(Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 4))
            }, Ui.lp(c, Ui.WRAP, Ui.WRAP, r = 6))
            head.addView(IconView(c, Icon.CHEVRON, Ui.MUTED, 20, 2.2f).apply { rotation = if (isOpen) 90f else 0f })
            card.addView(head)

            if (isOpen) {
                val acts = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
                acts.addView(Ui.button(c, L.t("Ganti folder"), Ui.Kind.OUTLINE, 42) {
                    askFolder(L.f("Pindahkan {} file dari {} ke", items.size, Queue.label(folder)), folder, items.map { it.id })
                }, Ui.lp(c, 0, Ui.WRAP, r = 6, weight = 1f))
                acts.addView(Ui.button(c, L.t("Hapus folder ini"), Ui.Kind.OUTLINE, 42) {
                    askRemove(L.f("Hapus {} file tujuan {} dari antrean?", items.size, Queue.label(folder)), items.map { it.id })
                }, Ui.lp(c, 0, Ui.WRAP, l = 6, weight = 1f))
                card.addView(acts, Ui.lp(c, t = 12))

                for (it in items) {
                    card.addView(View(c).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1)).apply { topMargin = Ui.dp(c, 10) })
                    val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                    val rt = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
                    rt.addView(Ui.text(c, Queue.shown(it), 14f, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
                    rt.addView(Ui.text(c, Xfer.size(it.size) + if (it.id == cur) L.t(" · sedang dikirim") else "", 12f, false, if (it.id == cur) Ui.ACCENT else Ui.MUTED))
                    row.addView(rt, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                    if (it.id != cur) {
                        val item = it
                        row.addView(smallBtn(c, L.t("Pindah"), Ui.ACCENT) { askFolder(L.f("Pindahkan {} ke", Queue.shown(item)), item.folder, listOf(item.id)) })
                        row.addView(smallBtn(c, L.t("Hapus"), Ui.DANGER) { askRemove(L.f("Hapus {} dari antrean?", Queue.shown(item)), listOf(item.id)) })
                    }
                    card.addView(row, Ui.lp(c, t = 6))
                }
            }
            list.addView(card, Ui.lp(c, t = 12))
        }
    }

    override fun onResume() {
        super.onResume()
        if (Ui.themeStale(this, builtDark)) { recreate(); return }
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }
}
