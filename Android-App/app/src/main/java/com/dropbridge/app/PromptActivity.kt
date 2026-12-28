package com.dropbridge.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast

/**
 * 4.2: lembar Terima/Tolak (ilustrasi "2 · Terima / Tolak") dan Sambung (kode 4 angka) saat perangkat lain
 * mengirim ke HP ini. Layar tembus pandang; bisa juga dibuka dari notifikasi.
 */
class PromptActivity : Activity() {
    companion object {
        @Volatile private var open = false
        fun show(a: Activity) {
            if (open) return
            a.startActivity(Intent(a, PromptActivity::class.java))
        }
    }

    private var shown = ""
    private var dlg: android.app.Dialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        Ui.applyTheme(this)
        open = true
        next()
    }

    override fun onDestroy() { open = false; dlg?.dismiss(); super.onDestroy() }

    private fun next() {
        val a = Recv.asks().firstOrNull { it.id != shown } ?: Recv.asks().firstOrNull()
        if (a == null) { finish(); return }
        shown = a.id
        val c: Context = this
        var answered = false
        val (d, box) = Ui.sheet(this, if (a.pair) L.t("Sambung") else L.t("Kiriman masuk")) { if (!answered) finish() }
        dlg = d
        val head = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val laptop = a.from.optString("kind") == "laptop"
        head.addView(android.widget.FrameLayout(c).apply {
            background = Ui.rounded(c, Ui.SOFT, 14)
            addView(IconView(c, if (laptop) Icon.LAPTOP else Icon.PHONE, Ui.ACCENT, 26, 2f),
                android.widget.FrameLayout.LayoutParams(Ui.dp(c, 26), Ui.dp(c, 26), Gravity.CENTER))
        }, LinearLayout.LayoutParams(Ui.dp(c, 52), Ui.dp(c, 52)).apply { rightMargin = Ui.dp(c, 12) })
        val tcol = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        tcol.addView(Ui.text(c, if (a.pair) L.f("{} ingin tersambung", a.fromName) else L.f("{} ingin mengirim", a.fromName), 18f, true))
        tcol.addView(Ui.text(c, when {
            a.pair -> L.f("Cocokkan kode dengan layar {}", a.fromName)
            a.count == 0 -> L.t("Teks · belum dikenal")
            else -> L.f("{} file · {} · belum dikenal", a.count, Xfer.size(a.total))
        }, 14f, false, Ui.MUTED))
        head.addView(tcol, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        box.addView(head, Ui.lp(c, t = 4, b = 14))

        if (a.pair) {
            val digits = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            a.code.forEach { ch ->
                digits.addView(Ui.mono(Ui.text(c, ch.toString(), 34f, true, Ui.DEEP)).apply {
                    gravity = Gravity.CENTER; background = Ui.rounded(c, Ui.SOFT, 14)
                }, Ui.lp(c, Ui.dp(c, 60), Ui.dp(c, 72), l = 5, r = 5))
            }
            digits.contentDescription = L.t("Kode sambung ") + a.code.toCharArray().joinToString(" ")
            box.addView(digits, Ui.lp(c, b = 12))
            box.addView(Ui.text(c, L.f("Setelah tersambung, kiriman dari {} langsung masuk tanpa pertanyaan ini. Bisa diputus di tab Perangkat.", a.fromName),
                13f, false, Ui.MUTED), Ui.lp(c, b = 14))
        } else if (a.count == 0) {
            box.addView(Ui.text(c, a.text.take(400), 15f).apply {
                background = Ui.rounded(c, Ui.FIELD, 14); setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12))
            }, Ui.lp(c, b = 14))
        } else {
            val list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; background = Ui.rounded(c, Ui.CARD, 14, Ui.LINE) }
            a.names.take(3).forEachIndexed { i, (n, s) ->
                if (i > 0) list.addView(View(c).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(Ui.MATCH, 1))
                list.addView(fileRow(c, n, Xfer.size(s), true))
            }
            if (a.count > 3) {
                list.addView(View(c).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(Ui.MATCH, 1))
                list.addView(fileRow(c, L.f("+ {} file lain", a.count - 3), "", false))
            }
            box.addView(list, Ui.lp(c, b = 12))
            box.addView(Ui.text(c, L.t("Disimpan ke Download › DropBridge (foto ke Galeri)"), 14f, false, Ui.MUTED), Ui.lp(c, b = 14))
        }

        val btns = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        fun go(accept: Boolean) {
            answered = true
            Thread { Recv.answer(a.id, accept) }.start()
            d.dismiss()
            if (accept && !a.pair && a.count == 0) copy(a.text)
            window.decorView.postDelayed({ if (Recv.asks().any { it.id != a.id }) next() else finish() }, 300)
        }
        btns.addView(Ui.button(c, L.t("Tolak"), Ui.Kind.OUTLINE, 52) { go(false) }.apply { setTextColor(Ui.DANGER) }, Ui.lp(c, 0, Ui.WRAP, r = 5, weight = 1f))
        btns.addView(Ui.button(c, if (a.pair) L.t("Sambung") else if (a.count == 0) L.t("Terima & salin") else L.t("Terima"), Ui.Kind.PRIMARY, 52) { go(true) },
            Ui.lp(c, 0, Ui.WRAP, l = 5, weight = 1f))
        box.addView(btns)
        box.addView(Ui.text(c, L.t("Dari perangkat Tepercaya, kiriman langsung diterima tanpa pertanyaan ini."), 12f, false, Ui.MUTED).apply {
            gravity = Gravity.CENTER
        }, Ui.lp(c, t = 12))
        d.show()
    }

    private fun copy(t: String) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("DropBridge", t))
        Toast.makeText(this, L.t("Teks disalin"), Toast.LENGTH_SHORT).show()
    }

    private fun fileRow(c: Context, name: String, size: String, bold: Boolean): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10))
        addView(Ui.text(c, name, 14f, bold, if (bold) Ui.INK else Ui.MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE },
            LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        if (size.isNotEmpty()) addView(Ui.text(c, size, 14f, false, Ui.MUTED), Ui.lp(c, Ui.WRAP, Ui.WRAP, l = 8))
    }
}

/** 4.2: "File yang masuk" (ilustrasi "12"): dikelompokkan per kiriman, ketuk untuk membuka. */
class ReceivedActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        build()
    }

    private fun build() {
        val c: Context = this
        val s = Ui.screen(this, L.t("File yang masuk"), L.t("Dari komputer dan HP lain"), back = true)
        val col = s.content
        col.addView(Ui.text(c, L.t("Foto tersimpan di Galeri (Pictures › DropBridge), file lain di Download › DropBridge."), 14f, false, Ui.MUTED), Ui.lp(c, b = 12))
        val log = Recv.log()
        if (log.isEmpty()) {
            col.addView(Ui.text(c, L.t("Belum ada kiriman yang masuk ke HP ini."), 14f, false, Ui.MUTED).apply {
                gravity = Gravity.CENTER; setPadding(0, Ui.dp(c, 24), 0, Ui.dp(c, 24))
            })
            return
        }
        val fmt = java.text.SimpleDateFormat("d MMM · HH.mm", L.locale())
        // kelompok: kiriman yang sama (batch), atau teks per pengirim
        val groups = LinkedHashMap<String, MutableList<Recv.Got>>()
        for (g in log) groups.getOrPut(if (g.batch.isNotEmpty()) g.batch else "t${g.ts}") { ArrayList() }.add(g)
        for ((_, items) in groups.entries.take(60)) {
            val first = items.first()
            val rows = ArrayList<View>()
            val photos = items.count { FileSaver.mimeOf(it.name).startsWith("image/") }
            rows.add(Ui.text(c, L.f("Dari {} · {}", first.from, fmt.format(java.util.Date(first.ts))) +
                (if (items.size > 1) " · ${items.size} ${if (photos == items.size) "foto" else "file"}" else ""), 13f, true, Ui.DEEP).apply {
                setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10)); background = Ui.rounded(c, Ui.SOFT, 0)
            })
            for (g in items) {
                val isText = g.text.isNotEmpty()
                rows.add(Ui.settingRow(c, if (isText) g.text.take(80) else g.name, if (isText) L.t("Teks · ketuk untuk menyalin") else Xfer.size(g.size)) {
                    if (isText) {
                        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("DropBridge", g.text))
                        Toast.makeText(this, L.t("Teks disalin"), Toast.LENGTH_SHORT).show()
                    } else openFile(g)
                })
            }
            col.addView(Ui.group(c, rows), Ui.lp(c, b = 12))
        }
        col.addView(Ui.button(c, L.t("Bersihkan daftar (file tetap ada)"), Ui.Kind.OUTLINE, 44) { Recv.clearLog(); recreate() }, Ui.lp(c, t = 4))
    }

    private fun openFile(g: Recv.Got) {
        val u = recvUri(g)
        if (u == null) { Toast.makeText(this, L.t("Buka aplikasi File, folder Download › DropBridge"), Toast.LENGTH_LONG).show(); return }
        try {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, FileSaver.mimeOf(g.name)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, L.f("Tidak ada aplikasi untuk membuka {}", g.name), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, L.t("File sudah dihapus atau dipindah."), Toast.LENGTH_SHORT).show()
        }
    }
}
