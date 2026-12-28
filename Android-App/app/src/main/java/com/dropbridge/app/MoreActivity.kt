package com.dropbridge.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Pengaturan (ikon di kanan atas). Urutan sama dengan web dan laptop:
 * 4.2.12: Tampilan, Pengiriman, HP ini, Tentang (Keluar ada di Perangkat › ⋮ › Putus). Kecilkan foto ada di Home (ikon Foto kecil);
 * sambungan ke laptop (Ganti, PIN, alamat manual) ada di tab Ekosistem.
 */
class MoreActivity : Activity() {
    private var builtDark = false
    private lateinit var bgVal: TextView
    private lateinit var notifVal: TextView
    private lateinit var notifBtn: View
    private lateinit var tmpVal: TextView
    private lateinit var tmpBtn: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        val c: Context = this
        val s = Ui.screen(this, L.t("Pengaturan"), null, back = true)
        builtDark = Ui.dark
        val col = s.content
        // 4.3.8 (papan 92): nama perangkat (bisa diubah ✎) di atas, bukan nama pabrik di bawah judul
        val nameRow = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = Ui.ripple(c, Ui.CARD, 18, Ui.LINE); isClickable = true; isFocusable = true
            setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12))
        }
        nameRow.addView(FrameLayout(c).apply {
            background = Ui.rounded(c, Ui.FILL, 12)
            addView(IconView(c, Icon.PHONE, Ui.ON_FILL, 22, 2f), FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER))
        }, LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)).apply { rightMargin = Ui.dp(c, 12) })
        val nameCol = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val nameTx = Ui.text(c, Net.deviceName() + "  ✎", 17f, true)
        nameCol.addView(nameTx)
        nameCol.addView(Ui.text(c, L.t("Nama yang dilihat perangkat lain · ketuk untuk ganti"), 13f, false, Ui.MUTED))
        nameRow.addView(nameCol, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        nameRow.contentDescription = L.f("Nama HP ini: {}. Ketuk untuk mengganti", Net.deviceName())
        nameRow.setOnClickListener { Ui.askName(this) { nameTx.text = Net.deviceName() + "  ✎" } }
        col.addView(nameRow, Ui.lp(c))

        fun section(title: String, body: View, top: Int = 16) {
            col.addView(Ui.caption(c, title).apply { setPadding(Ui.dp(c, 6), 0, 0, Ui.dp(c, 6)) }, Ui.lp(c, t = top))
            col.addView(body, Ui.lp(c))
        }

        // ---------- Perangkat ini ----------
        // 4.2.3: nama HP diganti di tab Terima (satu tempat); di sini hanya Tampilan

        val lookRow = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 14))
        }
        lookRow.addView(Ui.text(c, L.t("Tema"), 15f, true))
        val seg = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(c, Ui.FIELD, 12)
            setPadding(Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4))
        }
        for ((key, label) in listOf("system" to L.t("Ikuti HP"), "light" to L.t("Terang"), "dark" to L.t("Gelap"))) {
            val on = Prefs.theme == key
            seg.addView(Ui.text(c, label, 13f, true, if (on) Ui.INK else Ui.MUTED).apply {
                gravity = Gravity.CENTER
                minimumHeight = Ui.dp(c, 38)
                isClickable = true
                isFocusable = true
                contentDescription = L.f("Tampilan {}", label) + if (on) L.t(", dipilih") else ""
                background = if (on) Ui.rounded(c, Ui.CARD, 9, Ui.LINE) else null
                setOnClickListener { if (!on) { Prefs.theme = key; recreate() } }
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }
        lookRow.addView(seg, Ui.lp(c, t = 10))
        // 4.2.15: bahasa tampilan HP
        lookRow.addView(Ui.text(c, L.t("Bahasa"), 15f, true), Ui.lp(c, t = 16))
        val langSeg = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(c, Ui.FIELD, 12)
            setPadding(Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4))
        }
        for ((key, label) in listOf("" to L.t("Ikuti HP"), "id" to "Indonesia", "en" to "English")) {
            val on = L.pref == key
            langSeg.addView(Ui.text(c, label, 13f, true, if (on) Ui.INK else Ui.MUTED).apply {
                gravity = Gravity.CENTER
                minimumHeight = Ui.dp(c, 38)
                isClickable = true
                isFocusable = true
                contentDescription = L.t("Bahasa") + " " + label + if (on) L.t(", dipilih") else ""
                background = if (on) Ui.rounded(c, Ui.CARD, 9, Ui.LINE) else null
                setOnClickListener { if (!on) { Prefs.put("lang", key); L.init(this@MoreActivity); RecvService.ensure(this@MoreActivity); recreate() } }
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }
        lookRow.addView(langSeg, Ui.lp(c, t = 10))
        section(L.t("Tampilan"), Ui.group(c, listOf(lookRow)), top = 4)

        // ---------- Pengiriman ----------
        val autoRow = Ui.settingRow(c, L.t("Kirim otomatis"), L.t("Antrean dikirim sendiri saat komputer kembali terjangkau"),
            Ui.switch(c, Prefs.autoSend, L.t("Kirim otomatis")) { on ->
                Prefs.autoSend = on
                if (on) AutoSend.schedule(this) else AutoSend.cancel(this)
            })
        val mobileRow = Ui.settingRow(c, L.t("Boleh pakai data seluler"), L.t("Mati: hanya kirim lewat Wi-Fi"),
            Ui.switch(c, Prefs.allowMobile, L.t("Boleh pakai data seluler")) { on ->
                Prefs.allowMobile = on
                AutoSend.cancel(this)
                AutoSend.schedule(this)
            })
        val folderRow = Ui.settingRow(c, L.t("Folder bawaan"), defaultFolderText(), IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) { askDefaultFolder() }
        val nameModeRow = Ui.settingRow(c, L.t("Nama file bawaan"), nameModeText() + L.t(". \"Sendiri\" dipilih per kiriman."), IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) { askNameMode() }
        // 4.3.10 (papan 103): Kompres foto, sama dengan alat di Kirim
        val cmpVal = Ui.text(c, "", 15f, true, Ui.ACCENT)
        lateinit var cmpRow: LinearLayout
        fun cmpShow() {
            cmpVal.text = Ui.photoLabel(Prefs.photoMaxKb) + " ›"
            ((cmpRow.getChildAt(0) as LinearLayout).getChildAt(1) as? TextView)?.text =
                if (Prefs.photoMaxKb > 0) L.f("Foto di atas {} dikecilkan · JPG, PNG, WebP, HEIC", Ui.photoLabel(Prefs.photoMaxKb) + if (Prefs.photoMaxKb < 1024) " KB" else "") else L.t("Mati: foto dikirim resolusi penuh")
        }
        cmpRow = Ui.settingRow(c, L.t("Kompres foto"), " ", cmpVal) { Ui.compressSheet(this) { cmpShow() } }
        cmpShow()
        section(L.t("Pengiriman"), Ui.group(c, listOf(folderRow, nameModeRow, cmpRow, autoRow, mobileRow)))

        // ---------- HP ini (4.2.12, papan 52) ----------
        bgVal = Ui.text(c, "", 13f, true, Ui.OK)
        val bgRow = Ui.settingRow(c, L.t("Jalan di latar belakang"), null, IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) { openBatterySettings() }
        (bgRow.getChildAt(0) as LinearLayout).addView(bgVal)
        notifVal = Ui.text(c, "", 13f, true, Ui.OK)
        notifBtn = Ui.button(c, L.t("Izinkan"), Ui.Kind.PRIMARY, 40) { askNotif() }.apply { textSize = 14f }
        val notifRow = Ui.settingRow(c, L.t("Notifikasi"), null, notifBtn)
        (notifRow.getChildAt(0) as LinearLayout).addView(notifVal)
        tmpVal = Ui.text(c, L.t("Menghitung…"), 13f, false, Ui.MUTED)
        tmpBtn = Ui.button(c, L.t("Bersihkan"), Ui.Kind.OUTLINE, 40) { askClean() }.apply { textSize = 14f; isEnabled = false }
        val tmpRow = Ui.settingRow(c, L.t("File sementara"), null, tmpBtn)
        (tmpRow.getChildAt(0) as LinearLayout).addView(tmpVal)
        val shareRow = Ui.settingRow(c, L.t("Bagikan aplikasi"), L.t("Teman scan QR, pasang tanpa internet"), IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) {
            startActivity(Intent(this, ShareAppActivity::class.java))
        }
        section(L.t("HP ini"), Ui.group(c, listOf(bgRow, notifRow, tmpRow, shareRow)))

        // ---------- Tentang: versi tiap bagian ----------
        val appV = Ui.appVersion(c)
        val pcV = Prefs.pcVersion
        val pcName = Prefs.pcName.ifEmpty { "laptop" }
        val bad = pcV.isNotEmpty() && Ui.versionMismatch(appV, pcV)
        val pill = Ui.text(c, when { pcV.isEmpty() -> ""; bad -> L.t("Versi beda"); appV != pcV -> L.t("✓ Cocok*"); else -> L.t("✓ Cocok") }, 12f, true, if (bad) Ui.WARN_TX else Ui.DEEP).apply {
            background = Ui.rounded(c, if (bad) Ui.WARN_BG else Ui.SOFT, 999)
            setPadding(Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 4))
            visibility = if (pcV.isEmpty()) View.GONE else View.VISIBLE
        }
        val verSub = L.f("Aplikasi {} · ", appV) + (if (pcV.isEmpty()) L.t("komputer: diketahui setelah tersambung") else "$pcName $pcV") +
            when { bad -> L.t("\nPerbarui yang lebih lama."); pcV.isNotEmpty() && appV != pcV -> L.t("\n*Beda perbaikan kecil. Sebaiknya samakan."); else -> "" }
        val rows = arrayListOf<View>(Ui.settingRow(c, L.t("Versi"), verSub, pill))
        AppUpdate.available(c).takeIf { it.isNotEmpty() }?.let { nv ->
            rows.add(LinearLayout(c).apply {
                setPadding(Ui.dp(c, 14), Ui.dp(c, 4), Ui.dp(c, 14), Ui.dp(c, 12))
                addView(Ui.button(c, L.f("Perbarui aplikasi ke {} (dari komputer)", nv), Ui.Kind.PRIMARY, 48) { AppUpdate.open(this@MoreActivity) }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            })
        }
        // 4.2.6: Salin info masalah (papan 37)
        rows.add(Ui.settingRow(c, L.t("Salin info masalah"), L.t("Versi, status, kejadian terakhir. Tanpa isi file atau PIN."),
            IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText(L.t("Info masalah DropBridge"), Diag.text(this)))
            android.widget.Toast.makeText(this, L.t("Info masalah tersalin. Tempel di WhatsApp atau email."), android.widget.Toast.LENGTH_LONG).show()
        })
        section(L.t("Tentang"), Ui.group(c, rows))
    }

    private fun defaultFolderText(): String = when (Prefs.defaultFolderMode) {
        "last" -> L.t("Terakhir dipakai")
        "fixed" -> if (Prefs.fixedFolder.isEmpty()) L.t("Tanpa folder") else pathLabel(Prefs.fixedFolder)
        else -> L.t("Tanpa folder")
    }

    /** Folder yang terpilih saat layar Kirim dibuka: Tanpa folder (bawaan), terakhir dipakai, atau folder tertentu. */
    private fun askDefaultFolder() {
        val items = arrayOf(L.t("Tanpa folder (bawaan)"), L.t("Terakhir dipakai"), L.t("Folder tertentu…"))
        val cur = when (Prefs.defaultFolderMode) { "last" -> 1; "fixed" -> 2; else -> 0 }
        AlertDialog.Builder(this).setTitle(L.t("Folder bawaan"))
            .setSingleChoiceItems(items, cur) { d, which ->
                d.dismiss()
                when (which) {
                    0 -> { Prefs.defaultFolderMode = "root"; recreate() }
                    1 -> { Prefs.defaultFolderMode = "last"; recreate() }
                    else -> FolderPicker.open(this, Prefs.fixedFolder.ifEmpty { FolderPicker.ROOT }) { p ->
                        if (FolderPicker.isRoot(p)) {
                            Prefs.defaultFolderMode = "root"
                        } else {
                            Prefs.fixedFolder = p
                            Prefs.defaultFolderMode = "fixed"
                        }
                        recreate()
                    }
                }
            }
            .setNegativeButton(L.t("Batal"), null).show()
    }

    private fun nameModeText(): String = when {
        Prefs.nameMode != "otomatis" -> L.t("Asli (nama dari HP)")
        Prefs.namePattern == "folder" -> L.t("Otomatis · Nama folder 01")
        Prefs.namePattern == "tanggal" -> L.t("Otomatis · Tanggal 01")
        else -> L.t("Otomatis · Foto 01")
    }

    private fun askNameMode() {
        val items = arrayOf(L.t("Asli (nama dari HP)"), L.t("Otomatis · Foto 01"), L.t("Otomatis · Nama folder 01"), L.t("Otomatis · Tanggal 01"))
        val cur = when {
            Prefs.nameMode != "otomatis" -> 0
            Prefs.namePattern == "folder" -> 2
            Prefs.namePattern == "tanggal" -> 3
            else -> 1
        }
        AlertDialog.Builder(this).setTitle(L.t("Nama file bawaan"))
            .setSingleChoiceItems(items, cur) { d, which ->
                d.dismiss()
                if (which == 0) {
                    Prefs.nameMode = "asli"
                } else {
                    Prefs.nameMode = "otomatis"
                    Prefs.namePattern = when (which) { 2 -> "folder"; 3 -> "tanggal"; else -> "foto" }
                }
                recreate()
            }
            .setNegativeButton(L.t("Batal"), null).show()
    }

    override fun onResume() {
        super.onResume()
        if (Ui.themeStale(this, builtDark)) { recreate(); return }
        val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        val ok = android.os.Build.VERSION.SDK_INT < 23 || pm.isIgnoringBatteryOptimizations(packageName)
        val asked = Prefs.get("bgAsked") == "1"
        // Sebagian HP (Honor/Huawei/Xiaomi/Oppo) menyimpan izin ini di menu buatan pabrik yang tidak bisa dibaca aplikasi.
        bgVal.text = when {
            ok -> L.t("Sudah diizinkan")
            asked -> L.t("Sudah kamu atur. HP ini tidak bisa dicek aplikasi; abaikan bila sudah diizinkan.")
            else -> L.t("Belum diizinkan · disarankan agar kirim otomatis tidak dimatikan")
        }
        bgVal.setTextColor(if (ok) Ui.OK else if (asked) Ui.MUTED else Ui.WARN_TX)
        val nOn = notifOn()
        notifVal.text = if (nOn) L.t("Sudah diizinkan") else L.t("Belum diizinkan · kabar file masuk tidak muncul")
        notifVal.setTextColor(if (nOn) Ui.OK else Ui.WARN_TX)
        notifBtn.visibility = if (nOn) View.GONE else View.VISIBLE
        countTmp()
    }

    // ---------- 4.2.12: Notifikasi ----------
    private fun notifOn(): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        return if (android.os.Build.VERSION.SDK_INT >= 24) (getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).areNotificationsEnabled() else true
    }

    private fun askNotif() {
        // Android 13+: tanya langsung sekali; bila sudah pernah ditolak, buka pengaturan notifikasi aplikasi
        if (android.os.Build.VERSION.SDK_INT >= 33 && Prefs.get("notifAsked") != "1" &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Prefs.put("notifAsked", "1")
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 31)
            return
        }
        try {
            val i = if (android.os.Build.VERSION.SDK_INT >= 26) Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                else Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))
            startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(this, L.t("Buka Pengaturan > Aplikasi > DropBridge > Notifikasi, lalu izinkan"), Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 31) onResume()
    }

    // ---------- 4.2.12: File sementara ----------
    private fun countTmp() {
        Thread {
            val n = try { Cleanup.size(applicationContext) } catch (e: Exception) { 0L }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                tmpVal.text = if (n == 0L) L.t("Kosong · tidak ada yang perlu dibersihkan") else L.f("{} · salinan titipan & kiriman terputus. Antrean tidak ikut terhapus.", Cleanup.human(n))
                tmpBtn.isEnabled = n > 0
                tmpBtn.alpha = if (n > 0) 1f else 0.5f
            }
        }.start()
    }

    private fun askClean() {
        AlertDialog.Builder(this).setTitle(L.t("Bersihkan file sementara?"))
            .setMessage(L.t("Yang dihapus: salinan sementara dan sisa kiriman yang terputus. Antrean yang belum terkirim, titipan yang masih menunggu, dan foto di Galeri tidak disentuh."))
            .setPositiveButton(L.t("Bersihkan")) { _, _ ->
                Thread {
                    val freed = try { Cleanup.clean(applicationContext) } catch (e: Exception) { 0L }
                    runOnUiThread {
                        Toast.makeText(this, L.f("{} dibersihkan", Cleanup.human(freed)), Toast.LENGTH_SHORT).show()
                        countTmp()
                    }
                }.start()
            }
            .setNegativeButton(L.t("Batal"), null).show()
    }

    private fun openBatterySettings() {
        Prefs.put("bgAsked", "1")
        try {
            // Dialog resmi "Izinkan": ini yang membuat izin terbaca oleh aplikasi
            startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$packageName")))
        } catch (e0: Exception) {
          try {
            startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
          } catch (e: Exception) {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
            } catch (e2: Exception) {
                Toast.makeText(this, L.t("Buka Pengaturan > Baterai > DropBridge, lalu izinkan jalan di latar belakang"), Toast.LENGTH_LONG).show()
            }
          }
        }
    }
}
