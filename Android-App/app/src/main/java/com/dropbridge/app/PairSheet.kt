package com.dropbridge.app

import android.app.Activity
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Sambung ke laptop dengan kode 4 angka yang sama di dua layar (protokol 4, ilustrasi "3 · Sambung").
 * Laptop 3.x (belum kenal kode) → langsung minta PIN seperti dulu.
 */
object PairSheet {
    fun open(act: Activity, f: Net.Found, done: () -> Unit) {
        val c: Context = act
        val name = f.host.ifEmpty { f.base.removePrefix("http://") }
        var pairing: Peer.Pairing? = null
        var waiting = false
        var closed = false
        val (d, box) = Ui.sheet(act, "Sambung ke $name") { closed = true }
        val help = Ui.text(c, "Menghubungi $name…", 14f, false, Ui.MUTED)
        box.addView(help, Ui.lp(c, t = 4))
        val digits = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; visibility = View.INVISIBLE }
        val cells = (0 until 4).map {
            Ui.mono(Ui.text(c, "", 34f, true, Ui.DEEP)).apply {
                gravity = Gravity.CENTER
                background = Ui.rounded(c, Ui.SOFT, 14)
            }.also { t -> digits.addView(t, Ui.lp(c, Ui.dp(c, 60), Ui.dp(c, 72), l = 5, r = 5)) }
        }
        box.addView(digits, Ui.lp(c, t = 16, b = 12))
        val state = Ui.text(c, "", 14f, true, Ui.MUTED).apply { gravity = Gravity.CENTER }
        box.addView(state, Ui.lp(c, b = 8))
        val phone = f.kind == "phone"
        box.addView(Ui.text(c, if (phone) "Setelah tersambung, kiriman antara HP ini dan $name langsung diterima tanpa ditanya. Bisa diputus kapan saja di tab Perangkat."
            else "Setelah tersambung, kiriman ke $name langsung diterima dan kamu bisa melihat isi foldernya " +
            "(sesuai hak yang dipilih di laptop). Bisa diputus kapan saja di tab Perangkat.", 12f, false, Ui.MUTED), Ui.lp(c, b = 12))
        val btns = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        val pinBtn = Ui.button(c, "Pakai PIN", Ui.Kind.OUTLINE, 52) { d.dismiss(); PcPicker.askPin(act, f, done) }
        val ok = Ui.button(c, "Kode cocok", Ui.Kind.PRIMARY, 52) {}.apply { isEnabled = false; alpha = 0.5f }
        if (!phone) btns.addView(pinBtn, Ui.lp(c, 0, Ui.WRAP, r = 5, weight = 1f))
        btns.addView(ok, Ui.lp(c, 0, Ui.WRAP, l = 5, weight = 1f))
        box.addView(btns)

        fun error(msg: String) {
            state.text = msg
            state.setTextColor(Ui.DANGER)
            ok.isEnabled = false; ok.alpha = 0.5f
        }

        ok.setOnClickListener {
            val p = pairing ?: return@setOnClickListener
            if (waiting) return@setOnClickListener
            waiting = true
            ok.isEnabled = false; ok.alpha = 0.5f
            state.setTextColor(Ui.MUTED)
            state.text = "Menunggu $name menekan Sambung…"
            Thread {
                val end = System.currentTimeMillis() + 130_000
                try {
                    while (!closed && System.currentTimeMillis() < end) {
                        if (Peer.pairConfirm(p)) {
                            if (phone) Recv.putMate(p.laptopId, p.name.ifEmpty { name }, "phone", "android", f.base.removePrefix("http://"))
                            else Pcs.startPaired(f.base, p.pcId.ifEmpty { f.id }, p.name.ifEmpty { name }, f.os, f.version)
                            act.runOnUiThread {
                                android.widget.Toast.makeText(act, "Tersambung dengan ${p.name}", android.widget.Toast.LENGTH_SHORT).show()
                                if (d.isShowing) d.dismiss()
                                done()
                            }
                            return@Thread
                        }
                    }
                    if (!closed) act.runOnUiThread { error("Waktu sambung habis. Tutup lalu coba lagi.") }
                } catch (e: Exception) {
                    act.runOnUiThread { error(e.message ?: "Gagal menyambung.") }
                } finally { waiting = false }
            }.start()
        }
        d.show()

        Thread {
            try {
                val p = Peer.pairStart(f.base)
                act.runOnUiThread {
                    if (closed) return@runOnUiThread
                    pairing = p
                    help.text = "Pastikan kode yang sama tampil di ${p.name}, lalu tekan Kode cocok. Di ${p.name} tekan Sambung." +
                        if (phone) " (Di HP itu muncul notifikasi Sambung.)" else ""
                    p.code.forEachIndexed { i, ch -> cells[i].text = ch.toString() }
                    digits.visibility = View.VISIBLE
                    digits.contentDescription = "Kode sambung " + p.code.toCharArray().joinToString(" ")
                    ok.isEnabled = true; ok.alpha = 1f
                }
            } catch (e: NetError) {
                act.runOnUiThread {
                    if (e.code == 404 && !phone) { d.dismiss(); PcPicker.askPin(act, f, done) }  // laptop 3.x: PIN seperti dulu
                    else { help.text = ""; error(e.message ?: "Gagal menghubungi $name.") }
                }
            } catch (e: Exception) {
                act.runOnUiThread { help.text = ""; error("$name tidak terjangkau. Pastikan satu Wi-Fi.") }
            }
        }.start()
    }
}

/** Satu baris perangkat di daftar berkelompok (ilustrasi "B · Daftar"). */
object DevRow {
    fun make(c: Context, icon: Int, on: Boolean, title: String, sub: String, chip: String?, action: View?, click: (() -> Unit)?): LinearLayout {
        val r = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(c, 68)
            setPadding(Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8))
            if (click != null) {
                isClickable = true; isFocusable = true
                background = Ui.ripple(c, Ui.CARD, 0)
                setOnClickListener { click() }
            }
            contentDescription = "$title. $sub" + (chip?.let { ". $it" } ?: "")
        }
        val ic = android.widget.FrameLayout(c).apply { background = Ui.rounded(c, if (on) Ui.SOFT else Ui.FIELD, 12) }
        ic.addView(IconView(c, icon, if (on) Ui.ACCENT else Ui.HINT, 22, 2f), android.widget.FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
        ic.addView(View(c).apply { background = Ui.rounded(c, if (on) Ui.OK else Ui.LINE2, 99, Ui.CARD) },
            android.widget.FrameLayout.LayoutParams(Ui.dp(c, 12), Ui.dp(c, 12), Gravity.END or Gravity.BOTTOM))
        r.addView(ic, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)).apply { rightMargin = Ui.dp(c, 12) })
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(Ui.text(c, title, 16f, true, if (on) Ui.INK else Ui.MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        col.addView(Ui.text(c, sub, 13f, false, Ui.MUTED).apply { maxLines = 2 })
        r.addView(col, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        if (chip != null) r.addView(Ui.pill(c, chip, Ui.AMBER_BG, Ui.AMBER_TX), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.dp(c, 8) })
        if (action != null) r.addView(action, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.dp(c, 8) })
        return r
    }

    fun line(c: Context): View = View(c).apply { setBackgroundColor(Ui.LINE) }

    fun empty(c: Context, t: String): TextView = Ui.text(c, t, 13f, false, Ui.MUTED).apply { setPadding(Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14)) }
}
