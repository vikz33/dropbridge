package com.dropbridge.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * 4.3.3 (papan 67, 68): kotak perangkat untuk memilih tujuan kirim, dipakai tab Kirim dan layar "Kirim ke…"
 * dari menu Bagikan Android. Isinya: laptop dan HP tepercaya yang terjangkau atau ★ favorit, perangkat belum
 * dikenal di Wi-Fi ini, "HP tanpa aplikasi" (QR), dan "Lainnya…" (daftar lengkap, juga yang tidak terjangkau).
 * Ketuk kotak = jadi tujuan (belum mengirim). Tujuan HP diingat di Prefs "sendPeer" (kosong = laptop aktif).
 */
object DevTiles {
    class Item(val key: String, val kind: String, val name: String, val sub: String, val here: Boolean, val fav: Boolean,
               val unknown: Boolean = false, val pc: PcEntry? = null, val found: Net.Found? = null)

    @Volatile var found: List<Net.Found> = emptyList()
    @Volatile private var foundAt = 0L
    @Volatile private var scanning = false

    /** Tujuan HP yang dipilih (id), kosong = laptop aktif. */
    var peer: String
        get() = Prefs.get("sendPeer")
        set(v) = Prefs.put("sendPeer", v)

    fun isScanning(): Boolean = scanning

    /** 4.3.5 (papan 81): judul KIRIM KE + "Mencari perangkat…" + tombol ↻ cari ulang. [done] = hasil baru. */
    fun header(a: Activity, done: () -> Unit): LinearLayout {
        val c: Context = a
        val h = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(c, 4), 0, 0, 0) }
        h.addView(Ui.caption(c, L.t("Kirim ke")), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        val st = Ui.text(c, "", 12f, false, Ui.MUTED)
        h.addView(st, Ui.lp(c, Ui.WRAP, Ui.WRAP, r = 8))
        // 4.3.8 (papan 83): satu ikon ↻ yang sama dengan tombol di kepala layar, sasaran 44 px
        val btn = FrameLayout(c).apply {
            background = Ui.ripple(c, Ui.CARD, 12, Ui.LINE)
            isClickable = true; isFocusable = true; contentDescription = L.t("Cari ulang perangkat")
            addView(IconView(c, Icon.REFRESH, Ui.INK, 20, 2f), FrameLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20), Gravity.CENTER))
        }
        h.addView(btn, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)))
        val hd = android.os.Handler(android.os.Looper.getMainLooper())
        fun watch() {
            if (scanning) { st.text = L.t("Mencari perangkat…"); hd.postDelayed({ watch() }, 400) } else st.text = ""
        }
        btn.setOnClickListener { scan(a, force = true) { done() }; watch() }
        hd.postDelayed({ watch() }, 100)
        return h
    }

    /** Cari perangkat di Wi-Fi (latar). [done] dipanggil di utas UI bila ada hasil baru. */
    fun scan(a: Activity, force: Boolean = false, done: () -> Unit) {
        if (scanning || (!force && System.currentTimeMillis() - foundAt < 20_000)) return
        scanning = true
        Thread {
            val r = try { Net.discoverAll(2, phones = true) } catch (e: Exception) { emptyList() }
            // 4.3.9: pasangan yang tidak menjawab siaran ditanya langsung: alamat Wi-Fi terakhir, lalu Tailscale.
            // Siaran UDP mudah hilang (router, HP layar mati) sehingga perangkat tampak muncul-hilang.
            val extra = java.util.Collections.synchronizedList(ArrayList<Net.Found>())
            val asks = Recv.mates().filter { m -> r.none { it.id == m.id } && nearFresh(m.id) == null && (m.addr.isNotEmpty() || (m.kind != "laptop" && m.ts.isNotEmpty())) }.map { m ->
                Thread {
                    for (addr in listOf(m.addr, if (m.kind == "laptop") "" else m.ts).filter { it.isNotEmpty() }) {
                        val base = "http://" + addr.removePrefix("http://")
                        val j = Peer.info(base) ?: continue
                        if (j.optString("id") != m.id) continue
                        val kind = j.optString("kind").ifEmpty { m.kind }
                        extra.add(Net.Found(base, m.id, j.optString("name").ifEmpty { m.name }, if (kind == "phone") "Android" else j.optString("os").ifEmpty { m.os }, j.optString("app"), kind))
                        break
                    }
                }.apply { start() }
            }
            asks.forEach { it.join(5000) }
            Pcs.learnNames(r)
            found = r + extra.toList(); foundAt = System.currentTimeMillis(); scanning = false
            a.runOnUiThread { done() }
        }.start()
    }

    /** Laptop tersimpan yang sedang mengirim "hello": id siaran = id perangkat (bukan pc_id), jadi cocokkan juga alamat atau nama. */
    private fun nearLaptop(e: PcEntry): Recv.Near? = Recv.near.values.firstOrNull { n ->
        n.kind != "phone" && System.currentTimeMillis() - n.ts < 95_000 &&
            (n.id == e.id || (n.addr.isNotEmpty() && e.server.removePrefix("http://").removePrefix("https://").trimEnd('/') == n.addr) || (e.name.isNotEmpty() && n.name == e.name))
    }

    private fun nearFresh(id: String): Recv.Near? = Recv.near[id]?.takeIf { System.currentTimeMillis() - it.ts < 95_000 }

    /** Alamat perangkat yang terjangkau sekarang (pencarian terakhir atau siaran "hello"), null = tidak terjangkau. */
    fun foundFor(id: String): Net.Found? {
        if (id.isEmpty()) return null
        found.firstOrNull { it.id == id }?.let { return it }
        return nearFresh(id)?.let { Net.Found("http://" + it.addr, it.id, it.name, if (it.kind == "phone") "Android" else it.os, it.app, it.kind) }
    }

    /** Nama tujuan HP (tepercaya atau yang baru terlihat). */
    fun peerName(id: String): String = Recv.mates().firstOrNull { it.id == id }?.name ?: foundFor(id)?.host ?: L.t("HP")

    /** Tujuan HP masih berlaku? (tepercaya, atau belum dikenal tapi masih terlihat). Bila tidak, kembali ke laptop. */
    fun peerValid(): Boolean {
        val p = peer
        if (p.isEmpty()) return false
        if (Recv.mates().any { it.id == p } || foundFor(p) != null) return true
        peer = ""
        return false
    }

    fun peerSub(id: String): String {
        val f = foundFor(id)
        val nt = Titip.count(id)
        return when {
            f != null -> (if (Net.isTailscale(f.base.removePrefix("http://").substringBefore(':'))) "Tailscale" else L.t("Wi-Fi ini")) + " · " + (Recv.untilText(id) ?: L.t("siap"))
            nt > 0 -> L.f("Tidak terjangkau · ⏳ {} titip", nt)
            else -> L.t("Tidak terjangkau · bisa dititipi")
        }
    }

    /** 4.3.10 (papan 98): komputer yang terjangkau dan boleh dilihat isinya. base = null untuk komputer aktif (pakai Net.ensureServer). */
    class Viewable(val pc: PcEntry, val base: String?, val sub: String)
    fun viewablePcs(): List<Viewable> {
        val out = ArrayList<Viewable>()
        val saved = Pcs.all().let { all -> if (Pcs.active().server.isNotEmpty() && all.none { Pcs.isActive(it) }) listOf(Pcs.active()) + all else all }
        for (e in saved) {
            val active = Pcs.isActive(e)
            val f = found.firstOrNull { (e.id.isNotEmpty() && it.id == e.id) || it.base == e.server }
                ?: nearLaptop(e)?.let { Net.Found("http://" + it.addr, it.id, it.name, it.os, it.app, "laptop") }
            if (active) {
                if (Prefs.role != "send" && (f != null || Beat.alive())) out.add(Viewable(e, null, (if (Net.viaRemote) "Tailscale" else L.t("Wi-Fi ini")) + osPart(e.os)))
                continue
            }
            val l = Peer.link(e.id) ?: continue
            if (f == null || !l.can("view")) continue  // tidak terjangkau / tanpa hak Lihat isi: tidak ditampilkan
            out.add(Viewable(e, f.base, (if (Net.isTailscale(f.base.removePrefix("http://").substringBefore(':'))) "Tailscale" else L.t("Wi-Fi ini")) + osPart(e.os.ifEmpty { f.os })))
        }
        return out
    }
    private fun osPart(os: String) = when { os.contains("win", true) -> " · Windows"; os.contains("lin", true) -> " · Linux"; os.contains("mac", true) -> " · macOS"; else -> "" }

    fun items(): List<Item> {
        val out = ArrayList<Item>()
        val p = peer
        val saved = Pcs.all().let { all -> if (Pcs.active().server.isNotEmpty() && all.none { Pcs.isActive(it) }) listOf(Pcs.active()) + all else all }
        for (e in saved) {
            val f = found.firstOrNull { (e.id.isNotEmpty() && it.id == e.id) || it.base == e.server }
                ?: nearLaptop(e)?.let { Net.Found("http://" + it.addr, it.id, it.name, it.os, it.app, "laptop") }
            val active = Pcs.isActive(e)
            val here = f != null || (active && Beat.alive())
            val fav = Fav.has(Fav.key(e))
            if (!here && !fav && !(active && p.isEmpty())) continue
            val sub = when {
                active && Beat.alive() && Net.viaRemote -> L.t("Tailscale · siap")
                here -> L.t("Wi-Fi ini · siap")
                else -> L.t("Tidak terjangkau · antre")
            }
            out.add(Item("pc:" + Fav.key(e), "laptop", e.label, sub, here, fav, pc = e, found = f))
        }
        val mates = Recv.mates().filter { it.kind != "laptop" }
        for (m in mates) {
            val f = foundFor(m.id)
            val fav = Fav.has(m.id)
            if (f == null && !fav && m.id != p) continue
            out.add(Item("peer:" + m.id, "phone", m.name, peerSub(m.id), f != null, fav, found = f))
        }
        // Belum dikenal di Wi-Fi ini: HP = kirim sekali (ditanya dulu), laptop = sambung dulu
        val known = saved.mapNotNull { it.id.takeIf { s -> s.isNotEmpty() } }.toSet() + Recv.mates().map { it.id }
        val seen = HashSet<String>()
        val unk = found.filter { it.id.isNotEmpty() && it.id !in known && it.id != Peer.myId && saved.none { s -> s.server == it.base } } +
            Recv.near.values.filter { n -> n.id !in known && System.currentTimeMillis() - n.ts < 95_000 && saved.none { nearLaptop(it) === n } }
                .map { Net.Found("http://" + it.addr, it.id, it.name, if (it.kind == "phone") "Android" else it.os, it.app, it.kind) }
        for (f in unk) {
            if (!seen.add(f.id)) continue
            val phone = f.kind == "phone"
            out.add(Item((if (phone) "peer:" else "new:") + f.id, if (phone) "phone" else "laptop", f.host.ifEmpty { f.base.removePrefix("http://") },
                if (phone) L.t("Belum dikenal · ditanya dulu") else L.t("Belum dikenal · sambung dulu"), true, false, unknown = true, found = f))
        }
        out.add(Item("qr", "qr", L.t("HP tanpa aplikasi"), L.t("Teman scan QR"), true, false))
        out.add(Item("more", "more", L.t("Lainnya…"), L.t("Semua, juga yang tidak terjangkau"), true, false))
        return out
    }

    /** Kunci tujuan sekarang, untuk menandai kotak yang dipilih. */
    fun selectedKey(): String = if (peerValid()) "peer:" + peer else "pc:" + Fav.key(Pcs.active())

    /** Tanda tangan isi (agar tidak dibangun ulang tiap detik). */
    fun signature(items: List<Item>): String = selectedKey() + "|" + items.joinToString("|") { it.key + it.sub + it.fav }

    /**
     * Jalankan ketukan kotak. [changed] = tujuan berubah (gambar ulang), [qr] = buka "HP tanpa aplikasi".
     */
    fun tap(a: Activity, it: Item, qr: () -> Unit, changed: () -> Unit) {
        when {
            it.kind == "qr" -> qr()
            it.kind == "more" -> PcPicker.open(a, onQr = qr, onPeer = { f, id ->
                // 4.3.5: HP dari daftar Lainnya jadi tujuan (sama seperti kotak); HP yang baru ditemukan diingat supaya tetap terjangkau
                if (f != null && found.none { x -> x.id == f.id }) found = found + f
                peer = id; changed()
            }) { peer = ""; Conn.connect(a); changed() }
            it.key.startsWith("new:") && it.found != null -> PairSheet.open(a, it.found) { peer = ""; changed() }
            it.kind == "phone" -> { peer = it.key.removePrefix("peer:"); changed() }
            it.pc != null -> {
                peer = ""
                if (!Pcs.isActive(it.pc)) { Pcs.switchTo(if (it.found != null) it.pc.copy(server = it.found.base) else it.pc); Conn.connect(a) }
                changed()
            }
        }
    }

    private fun favMenu(a: Activity, it: Item, after: () -> Unit) {
        val key = if (it.pc != null) Fav.key(it.pc) else it.key.removePrefix("peer:")
        if (it.unknown || key.isEmpty()) return
        val fav = Fav.has(key)
        AlertDialog.Builder(a).setTitle(it.name)
            .setItems(arrayOf(if (fav) L.t("☆ Hapus dari favorit") else L.t("★ Jadikan favorit"))) { _, _ -> Fav.set(key, !fav); after() }.show()
    }

    /** Kisi kotak, [cols] kolom. */
    fun grid(a: Activity, items: List<Item>, cols: Int, qr: () -> Unit, changed: () -> Unit): LinearLayout {
        val c: Context = a
        val sel = selectedKey()
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        var row: LinearLayout? = null
        val gap = Ui.dp(c, 8)
        items.forEachIndexed { i, it ->
            if (i % cols == 0) {
                row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
                box.addView(row, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { if (i > 0) topMargin = gap })
            }
            row!!.addView(tile(a, it, it.key == sel, qr, changed), LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { if (i % cols != cols - 1) rightMargin = gap })
        }
        val rest = (cols - items.size % cols) % cols
        repeat(rest) { k -> row?.addView(View(c), LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { if (k < rest - 1) rightMargin = gap }) }
        return box
    }

    private fun tile(a: Activity, it: Item, sel: Boolean, qr: () -> Unit, changed: () -> Unit): View {
        val c: Context = a
        val f = FrameLayout(c).apply {
            isClickable = true; isFocusable = true
            background = when {
                sel -> Ui.ripple(c, Ui.TINT, 16)
                it.kind == "more" -> Ui.ripple(c, Ui.CARD, 16, Ui.LINE2)
                else -> Ui.ripple(c, Ui.CARD, 16, Ui.LINE)
            }
            contentDescription = it.name + ". " + it.sub + if (sel) L.t(". Dipilih") else ""
            setOnClickListener { _ -> tap(a, it, qr, changed) }
            setOnLongClickListener { _ -> favMenu(a, it, changed); true }
        }
        if (sel) f.foreground = Ui.rounded(c, Color.TRANSPARENT, 16, Ui.ACCENT).apply { setStroke(Ui.dp(c, 2), Ui.ACCENT) }
        val col = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 10))
        }
        val icon = when (it.kind) { "laptop" -> Icon.LAPTOP; "phone" -> Icon.PHONE; "qr" -> Icon.QR; else -> Icon.DOTS }
        val (bg, fg) = when {
            it.unknown -> Ui.AMBER_BG to Ui.AMBER_TX
            it.kind == "qr" || it.kind == "more" -> Ui.FIELD to Ui.INK
            it.here -> Ui.SOFT to Ui.ACCENT
            else -> Ui.FIELD to Ui.HINT
        }
        val ic = FrameLayout(c).apply { background = Ui.rounded(c, bg, 12) }
        ic.addView(IconView(c, icon, fg, 22, 2f), FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
        if (it.kind == "laptop" || it.kind == "phone") ic.addView(View(c).apply { background = Ui.rounded(c, if (it.here) Ui.OK else Ui.LINE2, 99, Ui.CARD) },
            FrameLayout.LayoutParams(Ui.dp(c, 12), Ui.dp(c, 12), Gravity.END or Gravity.BOTTOM))
        col.addView(ic, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)))
        // 4.3.8 (papan 83): nama panjang patah di tanda - atau _ (bukan di tengah kata), maks 2 baris lalu "…"; tahan = nama lengkap
        col.addView(Ui.text(c, (if (it.fav) "★ " else "") + it.name.replace("-", "-\u200B").replace("_", "_\u200B"), 13f, true, if (it.here) Ui.INK else Ui.MUTED).apply {
            gravity = Gravity.CENTER; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
            if (android.os.Build.VERSION.SDK_INT >= 23) { hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE; breakStrategy = android.text.Layout.BREAK_STRATEGY_SIMPLE }
        }, Ui.lp(c, t = 6))
        col.addView(Ui.text(c, it.sub, 12f, false, Ui.MUTED).apply { gravity = Gravity.CENTER; maxLines = 2 }, Ui.lp(c, t = 2))
        f.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        if (sel) f.addView(IconView(c, Icon.CHECK, Color.WHITE, 12, 3f).apply {
            background = Ui.rounded(c, Ui.ACCENT, 99); setPadding(Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3))
        }, FrameLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20), Gravity.TOP or Gravity.END).apply { setMargins(0, Ui.dp(c, 6), Ui.dp(c, 6), 0) })
        return f
    }
}
