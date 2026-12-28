package com.dropbridge.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Lembar "Kirim ke PC mana?": PC tersimpan (hijau = ada di Wi-Fi ini), PC baru yang ditemukan,
 * Cari ulang, dan isi alamat manual. Pilihan diingat; HP tidak pindah PC sendiri.
 */
object PcPicker {
    /** onQr != null: tampilkan juga bagian "HP tanpa aplikasi" (Kirim › Ganti). */
    /** onPeer != null (4.3.5, kotak "Lainnya…"): ketuk HP = jadikan tujuan saja, tidak langsung membuka pemilih file. */
    fun open(act: Activity, onQr: (() -> Unit)? = null, onPeer: ((Net.Found?, String) -> Unit)? = null, onChanged: () -> Unit) {
        val c: Context = act
        val d = android.app.Dialog(act)
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            val r = Ui.dp(c, 24).toFloat()
            background = android.graphics.drawable.GradientDrawable().apply { setColor(Ui.CARD); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
            setPadding(Ui.dp(c, 16), Ui.dp(c, 10), Ui.dp(c, 16), Ui.dp(c, 20))
        }
        box.addView(View(c).apply { background = Ui.rounded(c, Ui.LINE, 4) }, LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = Ui.dp(c, 8) })
        val head = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(Ui.text(c, if (onQr != null) L.t("Kirim ke mana?") else L.t("Kirim ke komputer mana?"), 18f, true), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        head.addView(Ui.text(c, L.t("Tutup"), 14f, true, Ui.ACCENT).apply {
            minimumHeight = Ui.dp(c, 44); gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 4), 0)
            isClickable = true; isFocusable = true; setOnClickListener { d.dismiss() }
        })
        box.addView(head)
        // 4.2.13 (papan 56): ★ Favorit & tepercaya · Di sekitar · HP tanpa aplikasi
        val full = onQr != null
        fun capView(t: String, top: Int) = Ui.caption(c, t).apply { setPadding(Ui.dp(c, 6), Ui.dp(c, top), 0, Ui.dp(c, 4)) }
        val list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val nearCap = capView(L.t("Di sekitar"), 12).apply { visibility = View.GONE }
        val nearList = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val nearHint = Ui.text(c, L.t("HP: penerima ditanya Terima/Tolak dulu. Komputer: sambung sekali dengan kode 4 angka."), 12f, false, Ui.MUTED).apply {
            setPadding(Ui.dp(c, 6), Ui.dp(c, 2), Ui.dp(c, 6), 0); visibility = View.GONE
        }
        val scrollBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        if (full) scrollBox.addView(capView(L.t("★ Favorit & tepercaya"), 4))
        scrollBox.addView(list)
        scrollBox.addView(nearCap)
        scrollBox.addView(nearList)
        scrollBox.addView(nearHint)
        if (onQr != null) {
            scrollBox.addView(capView(L.t("HP tanpa aplikasi"), 12))
            val sel = false
            val q = LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = Ui.dp(c, 64)
                isClickable = true
                isFocusable = true
                setPadding(Ui.dp(c, 8), 0, Ui.dp(c, 8), 0)
                background = Ui.ripple(c, Ui.CARD, 14, Ui.ACCENT)
                contentDescription = L.t("HP lain tanpa aplikasi. Teman cukup scan QR dengan kamera")
                setOnClickListener { d.dismiss(); onQr() }
            }
            q.addView(FrameLayout(c).apply {
                background = Ui.rounded(c, Ui.ACCENT, 12)
                addView(IconView(c, Icon.QR, android.graphics.Color.WHITE, 20, 2f), FrameLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20), Gravity.CENTER))
            }, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)).apply { rightMargin = Ui.dp(c, 12) })
            val qc = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
            qc.addView(Ui.text(c, L.t("HP lain tanpa aplikasi"), 16f, true))
            qc.addView(Ui.text(c, L.t("Teman cukup scan QR dengan kamera. Tanpa internet, tanpa pasang apa pun. iPhone juga bisa."), 12f, false, Ui.MUTED))
            q.addView(qc, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            q.addView(if (sel) IconView(c, Icon.CHECK, Ui.ACCENT, 22, 2.6f) else IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f))
            scrollBox.addView(q)
        }
        box.addView(android.widget.ScrollView(c).apply { addView(scrollBox) }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        val note = Ui.text(c, "", 12f, false, Ui.MUTED).apply { setPadding(Ui.dp(c, 4), Ui.dp(c, 6), Ui.dp(c, 4), 0) }
        box.addView(note)
        val btns = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        val again = Ui.button(c, L.t("Cari ulang"), Ui.Kind.OUTLINE, 50) {}
        val manual = Ui.button(c, L.t("Isi manual"), Ui.Kind.OUTLINE, 50) {
            d.dismiss(); Ui.goTab(act, Ui.TAB_HOST)  // alamat manual ada di tab Perangkat
        }
        btns.addView(again, Ui.lp(c, 0, Ui.WRAP, r = 5, weight = 1f))
        btns.addView(manual, Ui.lp(c, 0, Ui.WRAP, l = 5, weight = 1f))
        box.addView(btns, Ui.lp(c, t = 10))
        box.addView(Ui.text(c, L.t("Pilihan diingat. Kalau komputer terpilih mati, file menunggu di antrean (tidak dikirim ke komputer lain)."), 12f, false, Ui.MUTED).apply {
            setPadding(Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 4), 0)
        })

        var found: List<Net.Found> = emptyList()
        var searching = false

        fun row(name: String, os: String, line: String, on: Boolean, selected: Boolean, click: () -> Unit, long: (() -> Unit)? = null): View {
            val r = LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = Ui.dp(c, 64)
                isClickable = true
                isFocusable = true
                setPadding(Ui.dp(c, 8), 0, Ui.dp(c, 8), 0)
                background = if (selected) Ui.ripple(c, Ui.TINT, 14) else Ui.ripple(c, Ui.CARD, 14)
                contentDescription = "$name, $os. $line" + if (selected) L.t(". Dipilih") else ""
                setOnClickListener { click() }
                if (long != null) setOnLongClickListener { long(); true }
            }
            val ic = FrameLayout(c).apply { background = Ui.rounded(c, if (on) Ui.SOFT2 else Ui.FIELD, 12) }
            ic.addView(IconView(c, Icon.PC, if (on) Ui.ACCENT else Ui.HINT, 22, 2f), FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
            ic.addView(View(c).apply { background = Ui.rounded(c, if (on) Ui.OK else Ui.LINE2, 99, Ui.CARD) },
                FrameLayout.LayoutParams(Ui.dp(c, 12), Ui.dp(c, 12), Gravity.END or Gravity.BOTTOM))
            r.addView(ic, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)).apply { rightMargin = Ui.dp(c, 12) })
            val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
            val t = android.text.SpannableStringBuilder(name)
            if (os.isNotEmpty()) {
                val st = t.length
                t.append("  · $os")
                t.setSpan(android.text.style.ForegroundColorSpan(Ui.MUTED), st, t.length, 0)
                t.setSpan(android.text.style.RelativeSizeSpan(0.8f), st, t.length, 0)
            }
            col.addView(Ui.text(c, "", 16f, true, if (on) Ui.INK else Ui.MUTED).apply { text = t; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            col.addView(Ui.text(c, line, 12f, false, Ui.MUTED))
            r.addView(col, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            if (selected) r.addView(IconView(c, Icon.CHECK, Ui.ACCENT, 22, 2.6f))
            return r
        }

        var nearAll = false
        val hereTs = HashMap<String, Net.Found>()  // HP tepercaya yang terjangkau di luar siaran UDP (alamat terakhir / Tailscale)

        fun favMenu(title: String, key: String, forget: (() -> Unit)?, after: () -> Unit) {
            val fav = Fav.has(key)
            val opts = ArrayList<Pair<String, () -> Unit>>()
            opts.add((if (fav) L.t("☆ Hapus dari favorit") else L.t("★ Jadikan favorit")) to { Fav.set(key, !fav); after() })
            if (forget != null) opts.add("Lupakan" to forget)
            AlertDialog.Builder(act).setTitle(title).setItems(opts.map { it.first }.toTypedArray()) { _, w -> opts[w].second() }.show()
        }

        fun render() {
            list.removeAllViews()
            nearList.removeAllViews()
            var hidden = 0
            val saved = Pcs.all().let { all -> if (Pcs.active().server.isNotEmpty() && all.none { Pcs.isActive(it) }) listOf(Pcs.active()) + all else all }
            for (e in saved) {
                val f = found.firstOrNull { (e.id.isNotEmpty() && it.id == e.id) || it.base == e.server }
                val active = Pcs.isActive(e)
                val sel = active && (onQr == null || Prefs.sendTo != "qr")
                val here = f != null || (active && Beat.alive())
                val fav = Fav.laptop(e)
                if (full && !here && !fav && !searching) { hidden++; continue }
                val line = when {
                    here -> (if (f == null && Net.viaRemote) L.t("Lewat internet (Tailscale)") else L.t("Wi-Fi ini")) + (if (sel) L.t(" · dipilih") else "")
                    searching -> L.t("Mencari…")
                    e.remote.isNotEmpty() -> L.t("Tidak di Wi-Fi ini · bisa lewat Tailscale")
                    full -> L.t("Tidak terjangkau · masuk antrean, terkirim saat terjangkau") + (if (sel) L.t(" · dipilih") else "")
                    else -> L.t("Mati atau di jaringan lain")
                }
                list.addView(row((if (fav) "★ " else "") + e.label, e.os, line, here, sel, click = {
                    if (onQr != null) Prefs.sendTo = "pc"
                    if (!active) Pcs.switchTo(if (f != null) e.copy(server = f.base) else e)
                    if (!sel) onChanged()
                    d.dismiss()
                }, long = {
                    val forget = {
                        AlertDialog.Builder(act).setTitle(L.f("Lupakan {}?", e.label))
                            .setMessage(L.t("Sambungannya dihapus dari HP ini. Untuk memakai lagi, sambungkan dengan kode 4 angka."))
                            .setPositiveButton(L.t("Lupakan")) { _, _ -> if (!sel) { Pcs.forget(e); render() } }
                            .setNegativeButton(L.t("Batal"), null).show()
                        Unit
                    }
                    if (full && !active) favMenu(e.label, Fav.key(e), forget) { render() } else forget()
                }), Ui.lp(c, b = 4))
            }
            val mates = if (full) Recv.mates().filter { it.kind != "laptop" } else emptyList()
            for (m in mates) {
                val f = found.firstOrNull { it.kind == "phone" && it.id == m.id } ?: hereTs[m.id]
                val fav = Fav.has(m.id)
                if (f == null && !fav && !searching) { hidden++; continue }
                val nt = Titip.count(m.id)
                val sub = when {
                    f != null -> L.t("Tepercaya · ") + (if (m.ts.isNotEmpty() && f.base.endsWith(m.ts)) "Tailscale" else L.t("Wi-Fi ini")) + (Recv.untilText(m.id)?.let { " · $it" } ?: L.t(" · kirim langsung"))
                    searching -> L.t("Mencari…")
                    nt > 0 -> L.f("Tidak terjangkau · ⏳ {} file titip, terkirim saat terjangkau", nt)
                    else -> L.t("Tidak terjangkau · masuk antrean, terkirim saat terjangkau")
                }
                list.addView(DevRow.make(c, Icon.PHONE, f != null, (if (fav) "★ " else "") + m.name, sub, if (f == null && nt > 0) L.f("{} antre", nt) else null, null) {
                    d.dismiss()
                    if (onPeer != null) onPeer(f, m.id)
                    else if (f != null) PeerSendActivity.open(act, f) else PeerSendActivity.openOffline(act, m.id, m.name)
                }.apply { setOnLongClickListener { favMenu(m.name, m.id, null) { render() }; true } })
            }
            if (list.childCount == 0) {
                list.addView(Ui.text(c, when {
                    searching -> L.t("Mencari di Wi-Fi ini…")
                    full -> L.t("Tidak ada perangkat tepercaya yang terjangkau. Tahan baris perangkat untuk menjadikannya ★ favorit.")
                    else -> L.t("Belum ada komputer. Pastikan DropBridge jalan di komputer dan HP satu Wi-Fi.")
                }, 14f, false, Ui.MUTED).apply {
                    gravity = Gravity.CENTER; setPadding(0, Ui.dp(c, 18), 0, Ui.dp(c, 18))
                }, Ui.lp(c))
            }
            // Di sekitar: belum tepercaya + terjangkau (laptop = sambung, HP = kirim sekali, ditanya dulu)
            val known = saved.map { it.id }.filter { it.isNotEmpty() }.toSet() + mates.map { it.id } + Recv.mates().map { it.id }
            val near = found.filter { (it.id.isEmpty() || it.id !in known) && saved.none { s -> s.server == it.base && s.id.isEmpty() } && it.id != Peer.myId }
                .filter { full || it.kind != "phone" }
            val shown = if (nearAll || near.size <= 4) near else near.take(3)
            for (f in shown) {
                val phone = f.kind == "phone"
                val name = f.host.ifEmpty { f.base.removePrefix("http://") }
                val sub = (if (phone) "Android" else f.os.ifEmpty { L.t("Komputer") }) + L.t(" · Wi-Fi ini") + if (!phone) L.t(" · belum tersambung") else ""
                nearList.addView(DevRow.make(c, if (phone) Icon.PHONE else Icon.LAPTOP, true, name, sub, if (phone) L.t("Ditanya dulu") else L.t("Sambung"), null) {
                    if (phone) { d.dismiss(); if (onPeer != null) onPeer(f, f.id) else PeerSendActivity.open(act, f) }
                    else PairSheet.open(act, f) { if (onQr != null) Prefs.sendTo = "pc"; d.dismiss(); onChanged() }
                })
            }
            if (shown.size < near.size) nearList.addView(Ui.text(c, L.f("+{} lainnya", near.size - shown.size), 14f, true, Ui.ACCENT).apply {
                minimumHeight = Ui.dp(c, 44); gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), 0)
                isClickable = true; isFocusable = true; setOnClickListener { nearAll = true; render() }
            })
            val anyNear = near.isNotEmpty()
            nearCap.visibility = if (anyNear && full) View.VISIBLE else View.GONE
            nearHint.visibility = if (anyNear && full) View.VISIBLE else View.GONE
            nearList.visibility = if (anyNear) View.VISIBLE else View.GONE
            note.text = when {
                searching -> L.t("Mencari di Wi-Fi ini…")
                full && hidden > 0 -> L.f("{} perangkat tidak terjangkau · lihat di Perangkat", hidden)
                full -> L.t("Tahan baris perangkat tepercaya untuk ★ favorit.")
                else -> L.t("Tahan lama sebuah komputer untuk melupakannya.")
            }
            note.setTextColor(if (full && hidden > 0 && !searching) Ui.ACCENT else Ui.MUTED)
            again.isEnabled = !searching
            again.alpha = if (searching) 0.5f else 1f
        }
        if (full) note.setOnClickListener { if (note.text.contains(L.t("lihat di Perangkat"))) { d.dismiss(); Ui.goTab(act, Ui.TAB_HOST) } }

        fun search() {
            searching = true
            render()
            Thread {
                val r = try { Net.discoverAll(3, phones = full) } catch (e: Exception) { emptyList() }
                Pcs.learnNames(r)
                // HP tepercaya yang tidak menjawab siaran: coba alamat terakhir + Tailscale (bersamaan)
                val extra = java.util.concurrent.ConcurrentHashMap<String, Net.Found>()
                if (full) {
                    val ts = Recv.mates().filter { it.kind != "laptop" && r.none { f -> f.id == it.id } }.flatMap { m ->
                        listOf(m.addr, m.ts).filter { it.isNotEmpty() }.map { a ->
                            Thread {
                                val base = "http://$a"
                                val j = Peer.info(base)
                                if (j != null && j.optString("id") == m.id) extra.putIfAbsent(m.id, Net.Found(base, m.id, m.name, "Android", j.optString("app"), "phone"))
                            }.apply { start() }
                        }
                    }
                    ts.forEach { it.join(5000) }
                }
                act.runOnUiThread { found = r; hereTs.clear(); hereTs.putAll(extra); searching = false; if (d.isShowing) render() }
            }.start()
        }
        again.setOnClickListener { search() }

        d.setContentView(box)
        d.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
        }
        d.show()
        search()
    }
}
