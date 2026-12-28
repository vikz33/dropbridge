package com.dropbridge.app

import android.app.Activity

/** Sambungan ke PC: dipakai layar utama (otomatis) dan layar Lainnya (manual). */
object Conn {
    /** Catat isi /api/info laptop: nama, versi laptop, versi APK yang dibawanya (untuk tawaran update HP). */
    fun applyInfo(info: org.json.JSONObject) {
        val n = info.optString("pc_name", "")
        if (n.isNotEmpty()) Prefs.pcName = n
        Prefs.pcVersion = info.optString("version", "")
        info.optString("pc_id", "").let { if (it.isNotEmpty()) Prefs.pcId = it }
        info.optString("os", "").let { if (it.isNotEmpty()) Prefs.pcOs = it }
        Net.learnRemote(info)
        AppUpdate.learn(info)
        Beat.infoAt = System.currentTimeMillis()
    }

    fun normalize(a: String): String {
        var s = a.trim().trimEnd('/')
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://$s"
        if (!Regex(":\\d+$").containsMatchIn(s)) s = "$s:${Net.DEFAULT_PORT}"
        return s
    }

    @Volatile var busy = false

    /**
     * Cari PC (atau pakai alamat tersimpan), login, lalu kirim antrean bila ada. Hasil di Status.line.
     * rescan = true: cari ulang di Wi-Fi dulu (tombol "Cari PC"), baru alamat tersimpan dan Tailscale.
     */
    fun connect(a: Activity, rescan: Boolean = false, onAddr: (String) -> Unit = {}) {
        if (busy) return
        busy = true
        if (Status.line != Net.PENDING) Status.line = "Mencari komputer..."
        Thread {
            try { work(a, rescan, onAddr) } finally { busy = false }
        }.start()
    }

    private fun work(a: Activity, rescan: Boolean, onAddr: (String) -> Unit) {
        run {
            val base = if (rescan) Net.rescan() else Net.ensureServer()
            if (base == null) {
                Beat.lost()
                val name = Prefs.pcName.ifEmpty { "PC" }
                // PC lain (mis. laptop satunya) ada di Wi-Fi ini? Sarankan, tapi jangan pindah sendiri.
                val other = if (Prefs.pcId.isNotEmpty()) Net.discoverAll(1).firstOrNull { it.id.isNotEmpty() && it.id != Prefs.pcId } else null
                Status.line = when {
                    other != null -> "Komputer tidak ditemukan. $name tidak terjangkau. ${other.host.ifEmpty { "PC lain" }} ada di Wi-Fi ini: ketuk kotaknya di Kirim ke untuk mengirim ke sana."
                    Prefs.remoteServer.isNotEmpty() -> "Komputer tidak ditemukan. $name tidak terjangkau. Di luar jaringan? Nyalakan Tailscale di HP."
                    else -> "Komputer tidak ditemukan. Pastikan DropBridge jalan di $name dan HP satu Wi-Fi (atau hotspot) dengannya."
                }
                return
            }
            try {
                val token = Net.ensureToken(base)
                Net.folders(base, token)
                try {
                    applyInfo(Net.getJson(base, token, "/api/info"))
                } catch (e: Exception) { /* server lama: tanpa nama PC */ }
                Pcs.saveActive()
                Beat.ok()
                Status.line = "Tersambung ke komputer ($base)." + if (Net.viaRemote) " Lewat internet (Tailscale)." else ""
                a.runOnUiThread { onAddr(base) }
                if (Queue.all().isNotEmpty() && !UploadService.running) {
                    a.runOnUiThread { UploadService.start(a) }
                }
            } catch (e: NetError) {
                Status.line = when {
                    e.code == 403 && e.message == Net.PENDING -> Net.PENDING
                    e.code == 401 && (e.message ?: "").startsWith("Ditolak") -> e.message ?: "Ditolak oleh komputer."
                    e.code == 401 -> e.message ?: Net.RELINK
                    else -> "Gagal masuk: ${e.message}"
                }
            } catch (e: Exception) {
                Beat.lost()
                Status.line = "Gagal terhubung: ${e.message}"
            }
        }
    }
}
