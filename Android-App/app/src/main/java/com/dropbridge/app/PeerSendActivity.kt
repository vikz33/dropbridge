package com.dropbridge.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast

/**
 * 4.2.1: kirim langsung ke satu perangkat (HP lain atau laptop) lewat dbp/1. Layar transparan:
 * pilih file → kirim → tampilkan kemajuan → selesai. Dipakai tab Perangkat (ketuk baris) dan tab Kirim.
 * Tepercaya langsung masuk; belum dikenal ditanya Terima/Tolak di perangkat tujuan.
 */
class PeerSendActivity : Activity() {

    companion object {
        fun open(a: Activity, f: Net.Found) {
            a.startActivity(Intent(a, PeerSendActivity::class.java).putExtra("base", f.base).putExtra("id", f.id)
                .putExtra("name", f.host.ifEmpty { f.base.removePrefix("http://") }).putExtra("kind", f.kind))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        if (savedInstanceState != null) return
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        @Suppress("DEPRECATION")
        try { startActivityForResult(i, 10) } catch (e: Exception) {
            Toast.makeText(this, "Pemilih file tidak tersedia", Toast.LENGTH_LONG).show(); finish()
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uris = ArrayList<Uri>()
        if (resultCode == RESULT_OK && data != null) {
            val clip = data.clipData
            if (clip != null) for (k in 0 until clip.itemCount) uris.add(clip.getItemAt(k).uri) else data.data?.let { uris.add(it) }
        }
        if (uris.isEmpty()) { finish(); return }
        send(uris)
    }

    private fun send(uris: List<Uri>) {
        val c: Context = this
        val base = intent.getStringExtra("base") ?: ""
        val id = intent.getStringExtra("id") ?: ""
        val name = intent.getStringExtra("name") ?: "perangkat"
        val phone = intent.getStringExtra("kind") == "phone"
        val msg = Ui.text(c, "Menyiapkan file…", 15f, false, Ui.INK).apply { setPadding(Ui.dp(c, 24), Ui.dp(c, 12), Ui.dp(c, 24), 0) }
        var stop = false
        val dlg = AlertDialog.Builder(this).setTitle("Kirim ke $name").setView(msg)
            .setNegativeButton("Tutup") { _, _ -> stop = true; finish() }.setCancelable(false).show()
        Thread {
            val dir = java.io.File(cacheDir, "kirim-sekali-" + System.currentTimeMillis()).apply { mkdirs() }
            try {
                val files = uris.mapIndexedNotNull { i, u ->
                    var nm = "file"
                    try {
                        contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                            if (cur.moveToFirst() && !cur.isNull(0)) nm = cur.getString(0)
                        }
                    } catch (e: Exception) { /* pakai nama awal */ }
                    val dst = java.io.File(dir, "$i")
                    val ok = try { contentResolver.openInputStream(u)?.use { ins -> dst.outputStream().use { ins.copyTo(it) } } != null } catch (e: Exception) { false }
                    if (ok) dst to nm else null
                }
                if (files.isEmpty()) throw java.io.IOException("File tidak bisa dibaca.")
                val link = if (id.isNotEmpty()) Peer.linkById(id) else null
                val n = Peer.sendTo(base, link, name, files) { t -> if (!stop) runOnUiThread { msg.text = t } }
                runOnUiThread { msg.text = if (phone) "$n file terkirim ke $name." else "$n file terkirim ke $name, masuk folder Masuk." }
            } catch (e: Exception) {
                runOnUiThread { msg.text = e.message ?: "Gagal mengirim." }
            } finally { dir.deleteRecursively() }
            runOnUiThread { dlg.getButton(AlertDialog.BUTTON_NEGATIVE)?.text = "Selesai" }
        }.start()
    }
}
