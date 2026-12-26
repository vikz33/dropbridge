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
        val s = Ui.screen(this, "Pengaturan", Net.deviceName(), back = true)
        builtDark = Ui.dark
        val col = s.content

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
        lookRow.addView(Ui.text(c, "Tema", 15f, true))
        val seg = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(c, Ui.FIELD, 12)
            setPadding(Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4))
        }
        for ((key, label) in listOf("system" to "Ikuti HP", "light" to "Terang", "dark" to "Gelap")) {
            val on = Prefs.theme == key
            seg.addView(Ui.text(c, label, 13f, true, if (on) Ui.INK else Ui.MUTED).apply {
                gravity = Gravity.CENTER
                minimumHeight = Ui.dp(c, 38)
                isClickable = true
                isFocusable = true
                contentDescription = "Tampilan $label" + if (on) ", dipilih" else ""
                background = if (on) Ui.rounded(c, Ui.CARD, 9, Ui.LINE) else null
                setOnClickListener { if (!on) { Prefs.theme = key; recreate() } }
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }
        lookRow.addView(seg, Ui.lp(c, t = 10))
        section("Tampilan", Ui.group(c, listOf(lookRow)), top = 4)

        // ---------- Pengiriman ----------
        val autoRow = Ui.settingRow(c, "Kirim otomatis", "Antrean dikirim sendiri saat laptop kembali terjangkau",
            Ui.switch(c, Prefs.autoSend, "Kirim otomatis") { on ->
                Prefs.autoSend = on
                if (on) AutoSend.schedule(this) else AutoSend.cancel(this)
            })
        val mobileRow = Ui.settingRow(c, "Boleh pakai data seluler", "Mati: hanya kirim lewat Wi-Fi",
            Ui.switch(c, Prefs.allowMobile, "Boleh pakai data seluler") { on ->
                Prefs.allowMobile = on
                AutoSend.cancel(this)
                AutoSend.schedule(this)
            })
        val folderRow = Ui.settingRow(c, "Folder bawaan", defaultFolderText(), IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) { askDefaultFolder() }
        val nameModeRow = Ui.settingRow(c, "Nama file bawaan", nameModeText() + ". \"Sendiri\" dipilih per kiriman.", IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) { askNameMode() }
        section("Pengiriman", Ui.group(c, listOf(folderRow, nameModeRow, autoRow, mobileRow)))

        // ---------- HP ini (4.2.12, papan 52) ----------
        bgVal = Ui.text(c, "", 13f, true, Ui.OK)
        val bgRow = Ui.settingRow(c, "Jalan di latar belakang", null, IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) { openBatterySettings() }
        (bgRow.getChildAt(0) as LinearLayout).addView(bgVal)
        notifVal = Ui.text(c, "", 13f, true, Ui.OK)
        notifBtn = Ui.button(c, "Izinkan", Ui.Kind.PRIMARY, 40) { askNotif() }.apply { textSize = 14f }
        val notifRow = Ui.settingRow(c, "Notifikasi", null, notifBtn)
        (notifRow.getChildAt(0) as LinearLayout).addView(notifVal)
        tmpVal = Ui.text(c, "Menghitung…", 13f, false, Ui.MUTED)
        tmpBtn = Ui.button(c, "Bersihkan", Ui.Kind.OUTLINE, 40) { askClean() }.apply { textSize = 14f; isEnabled = false }
        val tmpRow = Ui.settingRow(c, "File sementara", null, tmpBtn)
        (tmpRow.getChildAt(0) as LinearLayout).addView(tmpVal)
        val shareRow = Ui.settingRow(c, "Bagikan aplikasi", "Teman scan QR, pasang tanpa internet", IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) {
            startActivity(Intent(this, ShareAppActivity::class.java))
        }
        section("HP ini", Ui.group(c, listOf(bgRow, notifRow, tmpRow, shareRow)))

        // ---------- Tentang: versi tiap bagian ----------
        val appV = Ui.appVersion(c)
        val pcV = Prefs.pcVersion
        val pcName = Prefs.pcName.ifEmpty { "laptop" }
        val bad = pcV.isNotEmpty() && Ui.versionMismatch(appV, pcV)
        val pill = Ui.text(c, when { pcV.isEmpty() -> ""; bad -> "Versi beda"; appV != pcV -> "✓ Cocok*"; else -> "✓ Cocok" }, 12f, true, if (bad) Ui.WARN_TX else Ui.DEEP).apply {
            background = Ui.rounded(c, if (bad) Ui.WARN_BG else Ui.SOFT, 999)
            setPadding(Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 4))
            visibility = if (pcV.isEmpty()) View.GONE else View.VISIBLE
        }
        val verSub = "Aplikasi $appV · " + (if (pcV.isEmpty()) "laptop: diketahui setelah tersambung" else "$pcName $pcV") +
            when { bad -> "\nPerbarui yang lebih lama."; pcV.isNotEmpty() && appV != pcV -> "\n*Beda perbaikan kecil. Sebaiknya samakan."; else -> "" }
        val rows = arrayListOf<View>(Ui.settingRow(c, "Versi", verSub, pill))
        AppUpdate.available(c).takeIf { it.isNotEmpty() }?.let { nv ->
            rows.add(LinearLayout(c).apply {
                setPadding(Ui.dp(c, 14), Ui.dp(c, 4), Ui.dp(c, 14), Ui.dp(c, 12))
                addView(Ui.button(c, "Perbarui aplikasi ke $nv (dari laptop)", Ui.Kind.PRIMARY, 48) { AppUpdate.open(this@MoreActivity) }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            })
        }
        // 4.2.6: Salin info masalah (papan 37)
        rows.add(Ui.settingRow(c, "Salin info masalah", "Versi, status, kejadian terakhir. Tanpa isi file atau PIN.",
            IconView(c, Icon.CHEVRON, Ui.MUTED, 18, 2.2f)) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Info masalah DropBridge", Diag.text(this)))
            android.widget.Toast.makeText(this, "Info masalah tersalin. Tempel di WhatsApp atau email.", android.widget.Toast.LENGTH_LONG).show()
        })
        section("Tentang", Ui.group(c, rows))
    }

    private fun defaultFolderText(): String = when (Prefs.defaultFolderMode) {
        "last" -> "Terakhir dipakai"
        "fixed" -> if (Prefs.fixedFolder.isEmpty()) "Tanpa folder" else pathLabel(Prefs.fixedFolder)
        else -> "Tanpa folder"
    }

    /** Folder yang terpilih saat layar Kirim dibuka: Tanpa folder (bawaan), terakhir dipakai, atau folder tertentu. */
    private fun askDefaultFolder() {
        val items = arrayOf("Tanpa folder (bawaan)", "Terakhir dipakai", "Folder tertentu…")
        val cur = when (Prefs.defaultFolderMode) { "last" -> 1; "fixed" -> 2; else -> 0 }
        AlertDialog.Builder(this).setTitle("Folder bawaan")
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
            .setNegativeButton("Batal", null).show()
    }

    private fun nameModeText(): String = when {
        Prefs.nameMode != "otomatis" -> "Asli (nama dari HP)"
        Prefs.namePattern == "folder" -> "Otomatis · Nama folder 01"
        Prefs.namePattern == "tanggal" -> "Otomatis · Tanggal 01"
        else -> "Otomatis · Foto 01"
    }

    private fun askNameMode() {
        val items = arrayOf("Asli (nama dari HP)", "Otomatis · Foto 01", "Otomatis · Nama folder 01", "Otomatis · Tanggal 01")
        val cur = when {
            Prefs.nameMode != "otomatis" -> 0
            Prefs.namePattern == "folder" -> 2
            Prefs.namePattern == "tanggal" -> 3
            else -> 1
        }
        AlertDialog.Builder(this).setTitle("Nama file bawaan")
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
            .setNegativeButton("Batal", null).show()
    }

    override fun onResume() {
        super.onResume()
        if (Ui.themeStale(this, builtDark)) { recreate(); return }
        val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        val ok = android.os.Build.VERSION.SDK_INT < 23 || pm.isIgnoringBatteryOptimizations(packageName)
        val asked = Prefs.get("bgAsked") == "1"
        // Sebagian HP (Honor/Huawei/Xiaomi/Oppo) menyimpan izin ini di menu buatan pabrik yang tidak bisa dibaca aplikasi.
        bgVal.text = when {
            ok -> "Sudah diizinkan"
            asked -> "Sudah kamu atur. HP ini tidak bisa dicek aplikasi; abaikan bila sudah diizinkan."
            else -> "Belum diizinkan · disarankan agar kirim otomatis tidak dimatikan"
        }
        bgVal.setTextColor(if (ok) Ui.OK else if (asked) Ui.MUTED else Ui.WARN_TX)
        val nOn = notifOn()
        notifVal.text = if (nOn) "Sudah diizinkan" else "Belum diizinkan · kabar file masuk tidak muncul"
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
            Toast.makeText(this, "Buka Pengaturan > Aplikasi > DropBridge > Notifikasi, lalu izinkan", Toast.LENGTH_LONG).show()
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
                tmpVal.text = if (n == 0L) "Kosong · tidak ada yang perlu dibersihkan" else "${Cleanup.human(n)} · salinan titipan & kiriman terputus. Antrean tidak ikut terhapus."
                tmpBtn.isEnabled = n > 0
                tmpBtn.alpha = if (n > 0) 1f else 0.5f
            }
        }.start()
    }

    private fun askClean() {
        AlertDialog.Builder(this).setTitle("Bersihkan file sementara?")
            .setMessage("Yang dihapus: salinan sementara dan sisa kiriman yang terputus. Antrean yang belum terkirim, titipan yang masih menunggu, dan foto di Galeri tidak disentuh.")
            .setPositiveButton("Bersihkan") { _, _ ->
                Thread {
                    val freed = try { Cleanup.clean(applicationContext) } catch (e: Exception) { 0L }
                    runOnUiThread {
                        Toast.makeText(this, "${Cleanup.human(freed)} dibersihkan", Toast.LENGTH_SHORT).show()
                        countTmp()
                    }
                }.start()
            }
            .setNegativeButton("Batal", null).show()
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
                Toast.makeText(this, "Buka Pengaturan > Baterai > DropBridge, lalu izinkan jalan di latar belakang", Toast.LENGTH_LONG).show()
            }
          }
        }
    }
}
