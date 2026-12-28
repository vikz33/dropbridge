package com.dropbridge.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Pembaruan aplikasi HP dari laptop yang tersambung (4.1.1). APK ikut di installer laptop, jadi HP tidak perlu
 * internet. Android tidak mengizinkan pasang diam-diam: tetap satu ketukan "Update" di layar Android.
 */
object AppUpdate {
    private const val FILE = "DropBridge-update.apk"

    /** Dari /api/info laptop: versi APK yang dibawa laptop itu. */
    fun learn(info: org.json.JSONObject) {
        val a = info.optJSONObject("android") ?: return
        Prefs.put("apkVersion", if (a.optBoolean("available")) a.optString("version", "") else "")
        Prefs.put("apkSize", a.optLong("size", 0).toString())
    }

    private fun key(v: String) = v.split('.').map { it.toIntOrNull() ?: 0 }

    private fun newerThan(a: String, b: String): Boolean {
        val x = key(a); val y = key(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }
            if (p != q) return p > q
        }
        return false
    }

    /** Versi di laptop lebih baru dari aplikasi ini? Kosong = tidak. */
    fun available(c: Context): String {
        val v = Prefs.get("apkVersion")
        val mine = Ui.appVersion(c)
        return if (v.isNotEmpty() && mine != "?" && newerThan(v, mine)) v else ""
    }

    /** Kartu di tab Kirim: tampil bila ada versi baru dan belum ditekan "Nanti" untuk versi itu. */
    fun card(a: Activity, onHide: () -> Unit): LinearLayout {
        val c: Context = a
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(c, Ui.CARD, 18, Ui.ACCENT)
            setPadding(Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14))
            visibility = View.GONE
        }
        val top = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(FrameLayout(c).apply {
            background = Ui.rounded(c, Ui.SOFT, 12)
            addView(IconView(c, Icon.DOWN, Ui.ACCENT, 22, 2f), FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
        }, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)).apply { rightMargin = Ui.dp(c, 12) })
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val title = Ui.text(c, "", 16f, true)
        val sub = Ui.text(c, "", 13f, false, Ui.MUTED)
        col.addView(title); col.addView(sub)
        top.addView(col, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        card.addView(top)
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Ui.button(c, L.t("Nanti"), Ui.Kind.OUTLINE, 44) {
            Prefs.put("apkSkip", available(c)); card.visibility = View.GONE; onHide()
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { rightMargin = Ui.dp(c, 5) })
        row.addView(Ui.button(c, L.t("Perbarui"), Ui.Kind.PRIMARY, 44) { open(a) },
            LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { leftMargin = Ui.dp(c, 5) })
        card.addView(row, Ui.lp(c, t = 12))
        card.tag = Pair(title, sub)
        return card
    }

    /** Dipanggil dari refresh() tab Kirim. */
    fun bind(card: LinearLayout) {
        val c = card.context
        val v = available(c)
        val show = v.isNotEmpty() && Prefs.get("apkSkip") != v
        card.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        @Suppress("UNCHECKED_CAST")
        val tv = card.tag as Pair<android.widget.TextView, android.widget.TextView>
        val (title, sub) = tv
        title.text = L.f("Versi baru {} tersedia", v)
        val size = Prefs.get("apkSize").toLongOrNull() ?: 0
        sub.text = listOf(L.f("Dari {}", Prefs.pcName.ifEmpty { "laptop" }), if (size > 0) Xfer.size(size) else "", L.t("tanpa internet"))
            .filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private fun canInstall(a: Activity) = Build.VERSION.SDK_INT < 26 || a.packageManager.canRequestPackageInstalls()

    /** Lembar Perbarui: izin (sekali), unduh dari laptop, lalu layar pasang Android. */
    fun open(a: Activity) {
        val v = available(a)
        if (v.isEmpty()) { Toast.makeText(a, L.t("Aplikasi sudah versi terbaru dari komputer ini"), Toast.LENGTH_SHORT).show(); return }
        val c: Context = a
        if (!canInstall(a)) {
            val (d, box) = Ui.sheet(a, L.t("Satu izin dulu"))
            box.addView(Ui.text(c, L.t("Supaya bisa memperbarui diri, DropBridge perlu izin \"Instal aplikasi tak dikenal\". Nyalakan sekali, lalu tekan Kembali dan ketuk Perbarui lagi."), 15f, false, Ui.MUTED), Ui.lp(c, t = 4))
            box.addView(Ui.button(c, L.t("Buka pengaturan"), Ui.Kind.PRIMARY, 52) {
                d.dismiss()
                try {
                    a.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${a.packageName}")))
                } catch (x: Exception) {
                    Toast.makeText(a, L.t("Buka Setelan › Aplikasi › DropBridge › Instal aplikasi tak dikenal"), Toast.LENGTH_LONG).show()
                }
            }, Ui.lp(c, t = 14))
            box.addView(Ui.button(c, L.t("Batal"), Ui.Kind.OUTLINE, 52) { d.dismiss() }, Ui.lp(c, t = 10))
            d.show()
            return
        }
        var cancelled = false
        val (d, box) = Ui.sheet(a, L.t("Perbarui DropBridge")) { cancelled = true }
        box.addView(Ui.mono(Ui.text(c, "${Ui.appVersion(c)}  →  $v", 16f, true, Ui.DEEP)), Ui.lp(c, t = 2))
        val msg = Ui.text(c, L.f("Mengunduh dari {}…", Prefs.pcName.ifEmpty { "laptop" }), 14f, true)
        box.addView(msg, Ui.lp(c, t = 14))
        val bar = ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = 0 }
        box.addView(bar, Ui.lp(c, t = 6))
        box.addView(Ui.text(c, L.t("Antrean foto tetap aman. Setelah dipasang, aplikasi lanjut mengirim sendiri."), 13f, false, Ui.DEEP).apply {
            background = Ui.rounded(c, Ui.SOFT, 12)
            setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10))
        }, Ui.lp(c, t = 14))
        box.addView(Ui.button(c, L.t("Batal"), Ui.Kind.OUTLINE, 52) { cancelled = true; d.dismiss() }, Ui.lp(c, t = 14))
        d.show()
        Thread {
            val out = File(CaptureProvider.dir(a.applicationContext), FILE)
            val err = try {
                val base = Net.ensureServer() ?: throw Exception(L.t("komputer tidak terjangkau"))
                val conn = URL("$base/api/app/android").openConnection() as HttpURLConnection
                conn.connectTimeout = 8000; conn.readTimeout = 30000
                if (conn.responseCode != 200) throw Exception(L.f("komputer belum punya APK ({})", conn.responseCode))
                val total = conn.contentLengthLong
                var done = 0L
                conn.inputStream.use { inp ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(65536)
                        while (true) {
                            if (cancelled) throw Exception("dibatalkan")
                            val n = inp.read(buf); if (n < 0) break
                            o.write(buf, 0, n); done += n
                            if (total > 0) { val p = (done * 100 / total).toInt(); a.runOnUiThread { bar.progress = p } }
                        }
                    }
                }
                if (total > 0 && done != total) throw Exception(L.t("unduhan terputus"))
                null
            } catch (e: Exception) { L.tn(e.message) ?: L.t("gagal") }
            a.runOnUiThread {
                if (cancelled) { out.delete(); return@runOnUiThread }
                if (err != null) {
                    out.delete()
                    msg.text = L.f("Gagal mengunduh: {}", err)
                    msg.setTextColor(Ui.WARN_TX)
                    return@runOnUiThread
                }
                d.dismiss()
                val i = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(CaptureProvider.uriFor(FILE), "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try { a.startActivity(i) } catch (x: Exception) {
                    Toast.makeText(a, L.f("Tidak bisa membuka pemasang: {}", x.message), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
}
