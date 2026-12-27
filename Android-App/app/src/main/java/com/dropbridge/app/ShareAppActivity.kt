package com.dropbridge.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * 4.2.12 Pengaturan › HP ini › Bagikan aplikasi (papan 53): QR untuk mengunduh APK langsung dari HP ini,
 * tanpa internet. Teman beda Wi-Fi: HP ini membuat Wi-Fi sendiri (QR Wi-Fi dulu, lalu QR unduh).
 * Berbagi berhenti saat layar ini ditutup. Bagian "Yang mengunduh" menunjukkan kemajuan tiap HP.
 */
class ShareAppActivity : Activity() {
    private var builtDark = false
    private val handler = Handler(Looper.getMainLooper())
    private var srv: AppShare? = null
    private var startedHotspot = false
    private var wifiStep = false
    private var shownKey = ""
    private var listSig = "?"

    private lateinit var qr: QrView
    private lateinit var qrTitle: TextView
    private lateinit var qrSub: TextView
    private lateinit var net: TextView
    private lateinit var nextBtn: View
    private lateinit var dlCap: View
    private lateinit var dlBox: LinearLayout
    private lateinit var wifiRow: View

    private val ticker = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 700) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        val c: Context = this
        val s = Ui.screen(this, L.t("Bagikan aplikasi"), null, back = true)
        builtDark = Ui.dark
        val col = s.content
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val share = AppShare(applicationContext)
        if (share.start()) srv = share

        // Kartu QR
        val card = Ui.card(c, pad = 18).apply { gravity = Gravity.CENTER_HORIZONTAL }
        qr = QrView(c, 220)
        card.addView(qr, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        qrTitle = Ui.text(c, "", 17f, true).apply { gravity = Gravity.CENTER }
        card.addView(qrTitle, Ui.lp(c, t = 12))
        qrSub = Ui.text(c, "", 13f, false, Ui.MUTED).apply { gravity = Gravity.CENTER }
        card.addView(qrSub, Ui.lp(c, t = 4))
        net = Ui.text(c, "", 12f, true, Ui.OK).apply { gravity = Gravity.CENTER }
        card.addView(net, Ui.lp(c, t = 6))
        nextBtn = Ui.button(c, L.t("Teman sudah masuk Wi-Fi → QR unduh"), Ui.Kind.SOFT, 44) { wifiStep = false; shownKey = ""; refresh() }.apply { textSize = 14f }
        card.addView(nextBtn, Ui.lp(c, t = 12))
        col.addView(card, Ui.lp(c, t = 4))

        // Yang mengunduh
        dlCap = Ui.caption(c, L.t("YANG MENGUNDUH")).apply { setPadding(Ui.dp(c, 6), 0, 0, Ui.dp(c, 6)) }
        col.addView(dlCap, Ui.lp(c, t = 16))
        dlBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; background = Ui.rounded(c, Ui.CARD, 18, Ui.LINE) }
        col.addView(dlBox, Ui.lp(c))

        // Langkah teman
        col.addView(Ui.caption(c, L.t("DI HP TEMAN")).apply { setPadding(Ui.dp(c, 6), 0, 0, Ui.dp(c, 6)) }, Ui.lp(c, t = 16))
        col.addView(Ui.group(c, listOf(
            Ui.settingRow(c, L.t("1. Scan QR"), L.t("Pakai kamera HP teman, lalu buka tautannya")),
            Ui.settingRow(c, L.t("2. Unduh"), L.f("Tekan Unduh aplikasi ({} MB)", mb())),
            Ui.settingRow(c, L.t("3. Pasang"), L.t("Izinkan \"Instal aplikasi tak dikenal\" sekali saja")),
        )), Ui.lp(c))

        // Beda Wi-Fi
        wifiRow = Ui.settingRow(c, L.t("Teman beda Wi-Fi / tidak ada Wi-Fi?"), L.t("Buat Wi-Fi dari HP ini (2 QR)"),
            IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) { makeWifi() }
        col.addView(Ui.group(c, listOf(wifiRow)), Ui.lp(c, t = 12))
        col.addView(Ui.text(c, L.t("Berbagi berhenti saat layar ini ditutup."), 12f, false, Ui.MUTED).apply { gravity = Gravity.CENTER }, Ui.lp(c, t = 12, b = 8))
        refresh()
    }

    private fun mb(): String = String.format(java.util.Locale.US, "%.1f", java.io.File(applicationInfo.sourceDir).length() / 1048576.0).removeSuffix(".0")

    private fun makeWifi() {
        if (Hotspot.active) { wifiStep = true; shownKey = ""; refresh(); return }
        if (!Hotspot.supported()) {
            AlertDialog.Builder(this).setTitle(L.t("Buat Wi-Fi")).setMessage(L.t("HP ini (Android lama) tidak bisa membuat Wi-Fi sendiri. Nyalakan hotspot biasa dari Pengaturan HP, lalu teman menyambung ke situ dan scan QR lagi."))
                .setPositiveButton(L.t("Oke"), null).show()
            return
        }
        val need = Hotspot.permissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) { requestPermissions(need.toTypedArray(), 23); return }
        startHotspot()
    }

    private fun startHotspot() {
        startedHotspot = true
        wifiStep = true
        shownKey = ""
        Hotspot.start(this) { runOnUiThread { shownKey = ""; refresh() } }
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 23) return
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) startHotspot()
        else android.widget.Toast.makeText(this, L.t("Izin ditolak, jadi HP ini tidak bisa membuat Wi-Fi sendiri."), android.widget.Toast.LENGTH_LONG).show()
    }

    private fun refresh() {
        val s = srv
        val ips = Net.lanIps().ifEmpty { listOfNotNull(Net.tailscaleIp()) }
        val ip = ips.firstOrNull()
        val showWifi = wifiStep && (Hotspot.active || Hotspot.starting)
        nextBtn.visibility = if (showWifi && Hotspot.active) View.VISIBLE else View.GONE
        wifiRow.visibility = if (showWifi) View.GONE else View.VISIBLE
        val link = if (s != null && ip != null) "http://$ip:${s.port}/" else ""
        val key = "$showWifi|${Hotspot.active}|${Hotspot.ssid}|$link|${Hotspot.error}"
        if (key != shownKey) {
            shownKey = key
            when {
                s == null -> { qr.matrix = null; qrTitle.text = L.t("Tidak bisa mulai berbagi"); qrSub.text = L.t("Tutup layar ini lalu coba lagi.") }
                showWifi && Hotspot.active -> {
                    qr.matrix = QrCode.encode(Hotspot.wifiQr())
                    qrTitle.text = L.t("1 · Masuk Wi-Fi HP ini")
                    qrSub.text = L.t("Scan dengan kamera HP teman, ketuk Sambungkan. Tanpa kuota internet.")
                }
                showWifi -> { qr.matrix = null; qrTitle.text = L.t("Membuat Wi-Fi…"); qrSub.text = "" }
                link.isEmpty() -> {
                    qr.matrix = null
                    qrTitle.text = L.t("Belum ada jaringan")
                    qrSub.text = L.t("Sambungkan Wi-Fi, atau ketuk \"Buat Wi-Fi dari HP ini\" di bawah.") + if (Hotspot.error.isNotEmpty()) "\n${Hotspot.error}" else ""
                }
                else -> {
                    qr.matrix = QrCode.encode(link)
                    qrTitle.text = (if (wifiStep) "2 · " else "") + L.t("Scan dengan kamera HP teman")
                    qrSub.text = L.f("DropBridge {} · {} MB · langsung dari HP ini, tanpa internet\n{}:{}", Ui.appVersion(this), mb(), ip, s.port)
                }
            }
        }
        net.text = when {
            showWifi && Hotspot.active -> "● Wi-Fi: ${Hotspot.ssid}"
            Hotspot.active -> L.f("● Wi-Fi HP ini: {}", Hotspot.ssid)
            ip == null -> ""
            Net.isTailscale(ip) -> L.t("● Lewat Tailscale: HP teman perlu Tailscale juga")
            else -> L.t("● Teman harus satu Wi-Fi dengan HP ini")
        }
        fillDownloads(s?.list().orEmpty())
    }

    private fun fillDownloads(list: List<AppShare.Dl>) {
        val sig = list.joinToString { "${it.name}|${it.sent * 50 / maxOf(1, it.total)}|${it.done}" }
        if (sig == listSig) return
        listSig = sig
        dlCap.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        dlBox.visibility = dlCap.visibility
        dlBox.removeAllViews()
        val c: Context = this
        list.forEachIndexed { i, d ->
            val pct = (d.sent * 100 / maxOf(1, d.total)).toInt()
            val right: View = if (d.done) Ui.text(c, L.t("✓ Selesai"), 13f, true, Ui.OK)
                else Ui.text(c, "$pct%", 13f, true)
            val row = Ui.settingRow(c, d.name, if (d.done) L.t("Selesai diunduh. Tinggal dipasang.") else L.t("Mengunduh…"), right)
            if (!d.done) {
                val bar = ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = pct }
                (row.getChildAt(0) as LinearLayout).addView(bar, Ui.lp(c, t = 4))
            }
            dlBox.addView(row)
            if (i < list.size - 1) dlBox.addView(View(c).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(Ui.MATCH, 1))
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

    override fun onDestroy() {
        super.onDestroy()
        srv?.stop()
        srv = null
        if (startedHotspot && Host.server == null) Hotspot.stop()
    }
}
