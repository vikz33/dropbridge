package com.dropbridge.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.json.JSONObject

/**
 * 4.3.3 (papan 69–72): Kotak masuk di tab Terima, berupa kotak per perangkat (sama dengan Kirim).
 * Satu kotak = satu pengirim yang punya sesuatu untuk HP ini: sedang membagikan (Recv.shares) dan/atau
 * kiriman langsung yang sudah masuk (Recv.log, dikelompokkan menurut nama pengirim). Lencana "● N" = baru
 * sejak lembar pengirim itu terakhir dibuka (Prefs "recvSeenBy").
 */
object Inbox {
    class Sender(val key: String, val name: String, val kind: String, val near: Recv.Near?, val got: List<Recv.Got>, val fresh: Int) {
        /** 4.3.4: file yang dibagikan dan sudah diunduh HP ini. */
        val files: Int get() = near?.share?.optInt("n") ?: 0
        val gotFiles: Int get() = near?.share?.let { minOf(ShareGet.count(it.optString("sid")), files) } ?: 0
        /** Bisa dibersihkan dari tampilan: tidak ada file dibagikan yang belum diunduh. */
        val canClear: Boolean get() = near == null || gotFiles >= files
        /** Sudah dilihat (pudar ✓): tidak ada yang baru. */
        val seen: Boolean get() = fresh == 0
    }

    private const val DAY = 24 * 3600_000L
    private fun js(k: String): JSONObject = try { JSONObject(Prefs.get(k).ifEmpty { "{}" }) } catch (e: Exception) { JSONObject() }
    private fun seenAt(key: String): Long = js("recvSeenBy").optLong(key, 0L)

    fun markSeen(key: String) {
        val j = js("recvSeenBy"); j.put(key, System.currentTimeMillis())
        Prefs.put("recvSeenBy", j.toString())
    }

    /** 4.3.4: hilangkan kotak dari tampilan (file tidak dihapus; riwayat tetap di Semua). */
    fun clear(s: Sender) {
        if (!s.canClear) return
        val c = js("recvClearBy"); c.put(s.key, System.currentTimeMillis()); Prefs.put("recvClearBy", c.toString())
        s.near?.share?.optString("sid")?.let { sid -> val d = js("recvClearSid"); d.put(s.key, sid); Prefs.put("recvClearSid", d.toString()) }
    }

    private fun kindOf(name: String, web: Boolean): String {
        if (web) return "web"
        Recv.near.values.firstOrNull { it.name == name }?.let { return if (it.kind == "phone") "phone" else "laptop" }
        Recv.mates().firstOrNull { it.name == name }?.let { return if (it.kind == "laptop") "laptop" else "phone" }
        if (Pcs.all().any { it.label == name } || Pcs.active().label == name) return "laptop"
        return "phone"
    }

    fun senders(): List<Sender> {
        val clearBy = js("recvClearBy"); val clearSid = js("recvClearSid")
        val now = System.currentTimeMillis()
        val shares = Recv.shares().filter { clearSid.optString(it.name) != it.share?.optString("sid") }
        val byName = LinkedHashMap<String, MutableList<Recv.Got>>()
        for (g in Recv.log()) {
            val k = g.from.ifEmpty { L.t("Perangkat") }
            if (g.ts > clearBy.optLong(k, 0L)) byName.getOrPut(k) { ArrayList() }.add(g)
        }
        // unduhan sendiri dari "Dibagikan sekarang" bukan kiriman baru
        fun fresh(k: String, got: List<Recv.Got>): Int { val s0 = seenAt(k); return got.count { it.ts > s0 && !it.batch.startsWith("bagi-") } }
        val out = ArrayList<Sender>()
        val used = HashSet<String>()
        for (n in shares) {
            val got = byName[n.name] ?: emptyList()
            used.add(n.name)
            out.add(Sender(n.name, n.name, if (n.kind == "phone") "phone" else "laptop", n, got, fresh(n.name, got)))
        }
        for ((name, got) in byName) {
            if (name in used) continue
            val f = fresh(name, got)
            val seen = seenAt(name)
            // sudah dilihat lebih dari 24 jam lalu dan tidak ada yang baru: hilang sendiri
            if (f == 0 && seen > 0 && now - seen > DAY) continue
            out.add(Sender(name, name, kindOf(name, got.first().batch.startsWith("web-")), null, got, f))
        }
        return out.sortedWith(compareByDescending<Sender> { it.near != null }.thenByDescending { it.fresh > 0 }.thenByDescending { it.got.firstOrNull()?.ts ?: 0L }).take(12)
    }

    fun signature(l: List<Sender>): String = l.joinToString("|") {
        it.key + it.fresh + it.got.size + (it.near?.let { n -> "s" + ((n.shareLeft ?: -60) + 59) / 60 + n.needCode + "g" + it.gotFiles } ?: "")
    }

    private fun when_(ts: Long): String {
        val d = java.util.Calendar.getInstance().apply { timeInMillis = ts }
        val now = java.util.Calendar.getInstance()
        return when {
            d.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR) && d.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR) ->
                java.text.SimpleDateFormat("HH.mm", L.locale()).format(java.util.Date(ts))
            now.timeInMillis - ts < 2 * 86_400_000L && now.get(java.util.Calendar.DAY_OF_YEAR) - d.get(java.util.Calendar.DAY_OF_YEAR) == 1 -> L.t("kemarin")
            else -> java.text.SimpleDateFormat("d MMM", L.locale()).format(java.util.Date(ts))
        }
    }

    /** Kelompok kiriman (satu batch = satu kiriman). */
    fun batches(got: List<Recv.Got>): List<List<Recv.Got>> {
        val g = LinkedHashMap<String, MutableList<Recv.Got>>()
        for (x in got) g.getOrPut(if (x.batch.isNotEmpty()) x.batch else "t${x.ts}") { ArrayList() }.add(x)
        return g.values.toList()
    }

    fun what(items: List<Recv.Got>): String {
        val first = items.first()
        if (first.text.isNotEmpty()) return L.t("Teks")
        val photos = items.count { FileSaver.mimeOf(it.name).startsWith("image/") }
        return when {
            items.size == 1 -> first.name
            photos == items.size -> L.f("{} foto", items.size)
            else -> L.f("{} file", items.size)
        }
    }

    private fun tileSub(s: Sender): String {
        val n = s.near
        if (n != null) return if (n.needCode) "🔒 " + L.t("perlu kode") else L.t("Membagikan") + " · " +
            (if (s.gotFiles > 0) L.f("{} dari {} ✓", s.gotFiles, s.files) else ShareUi.leftText(n.shareLeft))
        val b = batches(s.got).first()
        return if (s.seen) what(b) + " · " + L.t("✓ dilihat") else what(b) + " · " + when_(b.first().ts)
    }

    fun grid(a: Activity, list: List<Sender>, cols: Int, open: (Sender) -> Unit): LinearLayout {
        val c: Context = a
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        var row: LinearLayout? = null
        val gap = Ui.dp(c, 8)
        list.forEachIndexed { i, s ->
            if (i % cols == 0) {
                row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
                box.addView(row, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { if (i > 0) topMargin = gap })
            }
            row!!.addView(tile(c, s) { open(s) }, LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { if (i % cols != cols - 1) rightMargin = gap })
        }
        val rest = (cols - list.size % cols) % cols
        repeat(rest) { k -> row?.addView(View(c), LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { if (k < rest - 1) rightMargin = gap }) }
        return box
    }

    private fun tile(c: Context, s: Sender, click: () -> Unit): View {
        val sharing = s.near != null
        val f = FrameLayout(c).apply {
            isClickable = true; isFocusable = true
            background = if (sharing) Ui.ripple(c, Ui.TINT, 16, Ui.ACCENT) else Ui.ripple(c, Ui.CARD, 16, Ui.LINE)
            contentDescription = s.name + ". " + tileSub(s) + if (s.fresh > 0) L.f(". {} baru", s.fresh) else ""
            setOnClickListener { click() }
        }
        val col = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 10))
        }
        val code = s.near?.needCode == true
        val icon = when (s.kind) { "laptop" -> Icon.LAPTOP; "web" -> Icon.GLOBE; else -> Icon.PHONE }
        val (bg, fg) = when { code -> Ui.AMBER_BG to Ui.AMBER_TX; s.kind == "web" -> Ui.FIELD to Ui.INK; else -> Ui.SOFT to Ui.ACCENT }
        val ic = FrameLayout(c).apply { background = Ui.rounded(c, bg, 12) }
        ic.addView(IconView(c, icon, fg, 22, 2f), FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
        if (sharing) ic.addView(View(c).apply { background = Ui.rounded(c, Ui.OK, 99, Ui.CARD) }, FrameLayout.LayoutParams(Ui.dp(c, 12), Ui.dp(c, 12), Gravity.END or Gravity.BOTTOM))
        col.addView(ic, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)))
        col.addView(Ui.text(c, s.name, 13f, true).apply { gravity = Gravity.CENTER; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }, Ui.lp(c, t = 6))
        col.addView(Ui.text(c, tileSub(s), 11f, false, if (sharing) Ui.DEEP else Ui.MUTED).apply { gravity = Gravity.CENTER; maxLines = 2 }, Ui.lp(c, t = 2))
        f.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        // 4.3.4 (papan 74): yang sudah dilihat pudar + ✓
        val faded = s.seen && !sharing
        if (faded) col.alpha = 0.55f
        val badge = when { code -> L.t("Kode"); s.fresh > 0 -> "● ${s.fresh}"; faded -> "✓"; else -> null }
        if (badge != null) f.addView(Ui.text(c, badge, 10f, true, if (faded) Ui.OK else Color.WHITE).apply {
            background = Ui.rounded(c, if (code) Ui.AMBER_TX else if (faded) Ui.SOFT else Ui.ACCENT, 99); setPadding(Ui.dp(c, 6), Ui.dp(c, 1), Ui.dp(c, 6), Ui.dp(c, 2))
        }, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.TOP or Gravity.END).apply { setMargins(0, Ui.dp(c, 6), Ui.dp(c, 6), 0) })
        return f
    }

    /** Lembar daftar satu pengirim (papan 72): Dibagikan sekarang + Sudah masuk. */
    fun sheet(a: Activity, s: Sender, openOne: (Recv.Got) -> Unit, after: () -> Unit) {
        val c: Context = a
        markSeen(s.key)
        val d = android.app.Dialog(a)
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            val r = Ui.dp(c, 24).toFloat()
            background = android.graphics.drawable.GradientDrawable().apply { setColor(Ui.GROUND); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
            setPadding(Ui.dp(c, 16), Ui.dp(c, 10), Ui.dp(c, 16), Ui.dp(c, 20))
        }
        box.addView(View(c).apply { background = Ui.rounded(c, Ui.LINE, 4) }, LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = Ui.dp(c, 10) })
        val head = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val ic = FrameLayout(c).apply { background = Ui.rounded(c, Ui.SOFT, 12) }
        ic.addView(IconView(c, when (s.kind) { "laptop" -> Icon.LAPTOP; "web" -> Icon.GLOBE; else -> Icon.PHONE }, Ui.ACCENT, 22, 2f), FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
        head.addView(ic, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)).apply { rightMargin = Ui.dp(c, 12) })
        val hc = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        hc.addView(Ui.text(c, s.name, 17f, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        hc.addView(Ui.text(c, when {
            s.kind == "web" -> L.t("Browser tamu")
            s.near?.trusted == true || Recv.mates().any { it.name == s.name } -> L.t("Tepercaya")
            else -> L.t("Belum dikenal")
        } + if (s.near != null) L.t(" · Wi-Fi ini") else "", 12f, false, Ui.MUTED))
        head.addView(hc, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        head.addView(Ui.text(c, L.t("Tutup"), 14f, true, Ui.ACCENT).apply {
            minimumHeight = Ui.dp(c, 44); gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 4), 0)
            isClickable = true; isFocusable = true; setOnClickListener { d.dismiss() }
        })
        box.addView(head)
        val list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val n = s.near
        if (n != null) {
            val sh = n.share!!
            list.addView(Ui.caption(c, L.t("Dibagikan sekarang")).apply { setPadding(Ui.dp(c, 6), Ui.dp(c, 14), 0, Ui.dp(c, 6)) })
            val sub = ShareUi.what(sh.optInt("n"), sh.optInt("tx")) + (if (sh.optLong("total") > 0) " · " + Xfer.size(sh.optLong("total")) else "") + " · " + ShareUi.leftText(n.shareLeft) +
                (if (s.files > 0 && s.gotFiles > 0) " · " + (if (s.canClear) L.t("✓ Sudah diunduh semua") else L.f("✓ {} dari {} sudah diunduh", s.gotFiles, s.files)) else "")
            val go = { d.dismiss(); a.startActivity(Intent(a, ShareViewActivity::class.java).putExtra("id", n.id)) }
            list.addView(ShareUi.group(c, listOf(DevRow.make(c, Icon.BROADCAST, true, if (n.needCode) L.t("Perlu kode") else L.t("Lihat dan unduh"), sub, null,
                ShareUi.mini(c, if (n.needCode) L.t("Kode") else if (s.canClear && s.files > 0) L.t("Lihat") else L.t("Unduh"), !n.needCode && !s.canClear) { go() }) { go() })))
        }
        list.addView(Ui.caption(c, L.t("Sudah masuk")).apply { setPadding(Ui.dp(c, 6), Ui.dp(c, 14), 0, Ui.dp(c, 6)) })
        val bs = batches(s.got)
        if (bs.isEmpty()) list.addView(ShareUi.group(c, listOf(DevRow.empty(c, L.t("Belum ada kiriman langsung dari perangkat ini.")))))
        else {
            val rows = bs.take(30).map { items ->
                val first = items.first()
                val photos = items.count { FileSaver.mimeOf(it.name).startsWith("image/") }
                val isText = first.text.isNotEmpty()
                val where = if (isText) "\"" + first.text.take(40) + "\" · " + L.t("ketuk = salin")
                    else (if (photos == items.size) L.t("Galeri › DropBridge") else "Download › DropBridge") + " · " + when_(first.ts)
                DevRow.make(c, if (isText) Icon.TEXT else if (photos == items.size) Icon.IMAGE else Icon.FILE, true, what(items), where, null,
                    Ui.text(c, if (isText) "" else L.t("✓ Tersimpan"), 12f, true, Ui.OK)) {
                    if (items.size == 1 || isText) openOne(first) else { d.dismiss(); a.startActivity(Intent(a, ReceivedActivity::class.java)) }
                }
            }
            val g = Ui.group(c, emptyList())
            rows.forEachIndexed { i, v -> if (i > 0) g.addView(DevRow.line(c), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(c, 1))); g.addView(v) }
            list.addView(g)
        }
        // 4.3.4 (papan 75–76): Bersihkan dari tampilan, hanya bila semua yang dibagikan sudah diunduh
        val clr = Ui.button(c, L.t("Bersihkan dari tampilan"), Ui.Kind.OUTLINE, 48) { clear(s); d.dismiss() }
        if (!s.canClear) { clr.isEnabled = false; clr.alpha = 0.45f }
        list.addView(clr, Ui.lp(c, t = 14))
        list.addView(ShareUi.note(c, if (!s.canClear) L.f("Unduh dulu yang dibagikan ({} dari {} sudah diunduh).", s.gotFiles, s.files)
            else L.t("Kotak ini hilang dari Kotak masuk. File tidak dihapus; riwayatnya di Semua. Tanda baru hilang setelah lembar ini dibuka; yang sudah dilihat hilang sendiri setelah 24 jam.")).apply { setPadding(Ui.dp(c, 6), Ui.dp(c, 8), Ui.dp(c, 6), 0) })
        box.addView(android.widget.ScrollView(c).apply { addView(list) }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        d.setContentView(box)
        d.setOnDismissListener { after() }
        d.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
        }
        d.show()
        after()
    }
}
