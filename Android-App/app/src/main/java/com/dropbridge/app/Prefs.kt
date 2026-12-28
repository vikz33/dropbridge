package com.dropbridge.app

import android.content.Context
import android.content.SharedPreferences

/** Pengaturan kecil yang disimpan di HP: alamat PC, PIN, token, folder terakhir. */
object Prefs {
    private var sp: SharedPreferences? = null

    fun init(ctx: Context) {
        if (sp == null) {
            sp = ctx.applicationContext.getSharedPreferences("dropbridge", Context.MODE_PRIVATE)
            // 4.2.15: HP yang diperbarui dari versi lama tetap Indonesia; pasang baru mengikuti bahasa HP
            sp?.let { p -> if (!p.contains("lang") && p.all.isNotEmpty()) p.edit().putString("lang", "id").apply() }
            L.init(ctx)
            Net.setAppVersion(Ui.appVersion(ctx.applicationContext))
        }
    }

    fun get(key: String): String = sp?.getString(key, "") ?: ""
    fun put(key: String, value: String) { sp?.edit()?.putString(key, value)?.apply() }

    var server: String
        get() = get("server")
        set(v) = put("server", v)

    var pin: String
        get() = get("pin")
        set(v) = put("pin", v)

    var token: String
        get() = get("token")
        set(v) = put("token", v)

    var hostAddr: String
        get() = get("hostAddr")
        set(v) = put("hostAddr", v)

    /** Nama komputer PC (mis. PC-GATE), untuk judul dan status. */
    var pcName: String
        get() = get("pcName")
        set(v) = put("pcName", v)

    /** Tampilan: "system" (ikut HP), "light", atau "dark". */
    var theme: String
        get() = get("theme").ifEmpty { "system" }
        set(v) = put("theme", v)

    /** Alamat PC lewat Tailscale (mis. http://100.88.12.4:8000), dipelajari dari PC saat satu Wi-Fi. */
    var remoteServer: String
        get() = get("remoteServer")
        set(v) = put("remoteServer", v)

    /** Kirim otomatis boleh memakai data seluler (lewat Tailscale). */
    var allowMobile: Boolean
        get() = get("allowMobile") != "0"
        set(v) = put("allowMobile", if (v) "1" else "0")

    /** Versi DropBridge di PC (dari /api/info), untuk dicocokkan dengan versi aplikasi. */
    var pcVersion: String
        get() = get("pcVersion")
        set(v) = put("pcVersion", v)

    var lastFolder: String
        get() = get("lastFolder")
        set(v) = put("lastFolder", v)

    /** Folder bawaan di layar Kirim: "root" (Tanpa folder, bawaan), "last" (terakhir dipakai), atau "fixed" (folder tertentu). */
    var defaultFolderMode: String
        get() = get("defFolderMode").ifEmpty { "root" }
        set(v) = put("defFolderMode", v)

    /** Folder tertentu untuk mode "fixed". */
    var fixedFolder: String
        get() = get("fixedFolder")
        set(v) = put("fixedFolder", v)

    /** Isi kolom folder saat layar Kirim dibuka, sesuai folder bawaan. Folder tertentu yang sudah tidak ada di PC → Tanpa folder. */
    fun startFolder(): String = when (defaultFolderMode) {
        "last" -> lastFolder.ifEmpty { FolderPicker.ROOT }
        "fixed" -> {
            val f = fixedFolder
            val gone = f.isNotEmpty() && folders.isNotEmpty() && folders.none { it.equals(f, ignoreCase = true) }
            if (f.isEmpty() || gone) FolderPicker.ROOT else f
        }
        else -> FolderPicker.ROOT
    }

    /** Cara memberi nama file: "asli" (bawaan) atau "otomatis" (PC memberi nomor urut). */
    var nameMode: String
        get() = get("nameMode").ifEmpty { "asli" }
        set(v) = put("nameMode", v)

    /** Pola nama otomatis: "foto" (Foto 01, bawaan), "folder" (Nama folder 01), atau "tanggal" (2026-11-18 01). */
    var namePattern: String
        get() = get("namePattern").ifEmpty { "foto" }
        set(v) = put("namePattern", v)

    /** 4.3.10 (papan 101–103): Kompres foto, batas per foto dalam KB (0 = mati). Nilai lama "shrinkPhotos" ikut dibaca. */
    /** 4.3.10: komputer yang dibuka di tab File ("" = komputer aktif). Terpisah dari tujuan Kirim. */
    var filesPc: String
        get() = get("filesPc")
        set(v) = put("filesPc", v)

    var photoMaxKb: Int
        get() = sp?.let { if (it.contains("photoMaxKb")) it.getInt("photoMaxKb", 500) else if (it.getBoolean("shrinkPhotos", true)) 500 else 0 } ?: 500
        set(v) { sp?.edit()?.putInt("photoMaxKb", v.coerceAtLeast(0))?.apply() }

    /** Kompres foto nyala? (setel true = pakai batas terakhir, bawaan 500 KB) */
    var shrinkPhotos: Boolean
        get() = photoMaxKb > 0
        set(v) { photoMaxKb = if (!v) 0 else if (photoMaxKb > 0) photoMaxKb else 500 }

    var autoSend: Boolean
        get() = sp?.getBoolean("autoSend", true) ?: true
        set(v) { sp?.edit()?.putBoolean("autoSend", v)?.apply() }

    /** Pengiriman dijeda pengguna: tidak ada yang mengirim sendiri sampai Lanjut. Antrean tetap utuh. */
    var paused: Boolean
        get() = sp?.getBoolean("paused", false) ?: false
        set(v) { sp?.edit()?.putBoolean("paused", v)?.apply() }

    /** PC yang sedang dipakai: kode tetap dan sistemnya (Windows/Linux), dari /api/info. */
    var pcId: String
        get() = get("pcId")
        set(v) = put("pcId", v)

    var pcOs: String
        get() = get("pcOs")
        set(v) = put("pcOs", v)

    /** Hak HP ini di PC yang dipakai: "full" atau "send" (hanya kirim). */
    var role: String
        get() = get("role").ifEmpty { "full" }
        set(v) = put("role", v)

    /** Kode tetap HP ini; PC mengingat izinnya, jadi login ulang tidak perlu izin lagi. */
    val deviceId: String
        get() {
            var v = get("deviceId")
            if (v.isEmpty()) { v = "a" + java.util.UUID.randomUUID().toString().replace("-", ""); put("deviceId", v) }
            return v
        }

    /** Semua PC yang pernah disambungkan (JSON), untuk pindah PC tanpa PIN lagi. */
    var pcList: String
        get() = get("pcList")
        set(v) = put("pcList", v)

    /** Nama HP ini yang tampil di laptop (kosong = merek + model HP). */
    var devName: String
        get() = get("devName")
        set(v) = put("devName", v)

    /** Folder yang terakhir dipakai HP ini (terbaru di depan), untuk "Terakhir dipakai" di Pilih folder. */
    var recentTargets: List<String>
        get() = get("recentTargets").split("\n").filter { it.isNotEmpty() }
        set(v) = put("recentTargets", v.joinToString("\n"))

    fun rememberTarget(p: String) {
        if (p.isEmpty()) return
        recentTargets = (listOf(p) + recentTargets.filter { !it.equals(p, ignoreCase = true) }).take(8)
    }

    /** Terima file yang dikirim laptop ke HP ini (laptop → HP). Bawaan: hidup. */
    /** 4.2.3: tidak ada saklar sendiri lagi; ambil kiriman cara lama (laptop PIN) ikut saklar Terima. */
    var receiveFromPc: Boolean
        get() = get("recvPc") != "0"
        set(v) = put("recvPc", if (v) "1" else "0")

    /** Tab Ekosistem: tampilkan Daftar (true) atau Peta tata surya (false). */
    /** Tujuan di tab Kirim: "pc" (laptop) atau "qr" (HP tanpa aplikasi lewat berbagi). */
    var sendTo: String
        get() = get("sendTo").ifEmpty { "pc" }
        set(v) = put("sendTo", v)

    var hubList: Boolean
        get() = get("hubList") == "1"
        set(v) = put("hubList", if (v) "1" else "0")

    /** Daftar folder di PC (disimpan terakhir kali berhasil diambil) untuk saran nama. */
    var folders: List<String>
        get() = get("folders").split("\n").filter { it.isNotEmpty() }
        set(v) = put("folders", v.joinToString("\n"))
}

/** Teks status yang dibaca layar utama. 4.2.6: pesan penting juga dicatat untuk "Salin info masalah". */
object Status {
    @Volatile var line: String = ""
        set(v) { field = v; Diag.note(v) }
}

/** 4.2.6: catatan kejadian singkat (20 terakhir) + teks "Salin info masalah". Tanpa PIN, token, atau isi file. */
object Diag {
    private var last = ""

    @Synchronized
    fun note(msg: String) {
        val m = msg.trim()
        if (m.isEmpty() || m == last || m.startsWith("Mengirim ") || m.startsWith("Mencari") || m.startsWith("Melanjutkan")) return
        last = m
        val a = try { org.json.JSONArray(Prefs.get("diagLog").ifEmpty { "[]" }) } catch (e: Exception) { org.json.JSONArray() }
        a.put(org.json.JSONObject().put("ts", System.currentTimeMillis()).put("m", m.take(160)))
        val out = org.json.JSONArray()
        for (i in maxOf(0, a.length() - 20) until a.length()) out.put(a.get(i))
        Prefs.put("diagLog", out.toString())
    }

    fun text(c: android.content.Context): String {
        val fmt = java.text.SimpleDateFormat("dd/MM HH.mm", java.util.Locale.getDefault())
        val ev = ArrayList<Pair<Long, String>>()
        try {
            val a = org.json.JSONArray(Prefs.get("diagLog").ifEmpty { "[]" })
            for (i in 0 until a.length()) a.getJSONObject(i).let { ev.add(it.optLong("ts") to it.optString("m")) }
        } catch (e: Exception) {}
        Recv.log().groupBy { it.batch.ifEmpty { it.ts.toString() } }.values.forEach { g ->
            ev.add(g.maxOf { it.ts } to L.f("terima {} file dari {}", g.size, g.first().from.ifEmpty { "perangkat" }))
        }
        val pc = Prefs.pcName.ifEmpty { L.t("belum tersambung") }
        val link = if (Beat.alive()) (if (Net.viaRemote) L.t("lewat internet (Tailscale) · siap") else L.t("Wi-Fi · siap")) else L.t("tidak terjangkau")
        val lines = arrayListOf(
            L.f("DropBridge Android {} · Android {} · {}", Ui.appVersion(c), android.os.Build.VERSION.RELEASE, android.os.Build.MODEL),
            L.f("HP: {} · menerima: {}", Net.deviceName(), Recv.mode),
            L.f("Komputer: {} {} · {}", pc, Prefs.pcVersion, link),
            L.f("HP tepercaya: {} · antrean kirim: {}", Recv.mates().size, Queue.all().size),
            L.f("Status: {}", Status.line.ifEmpty { "-" }),
            L.t("Kejadian terakhir:"),
        )
        val last10 = ev.sortedBy { it.first }.takeLast(10).reversed()
        if (last10.isEmpty()) lines.add(L.t(" (belum ada)")) else last10.forEach { lines.add(" ${fmt.format(java.util.Date(it.first))} ${it.second}") }
        return lines.joinToString("\n")
    }
}
