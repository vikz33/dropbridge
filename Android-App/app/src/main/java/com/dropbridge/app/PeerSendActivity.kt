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

        /** 4.2.8: HP tepercaya yang tidak terjangkau: pilih file lalu ditawari titip (papan 43). */
        fun openOffline(a: Activity, id: String, name: String) {
            a.startActivity(Intent(a, PeerSendActivity::class.java).putExtra("id", id).putExtra("name", name)
                .putExtra("kind", "phone").putExtra("offline", true))
        }

        /** 4.3.3: kirim file yang sudah dipilih (kamera / menu Bagikan) ke HP tujuan; f = null → tidak terjangkau (titip). */
        fun sendNow(a: Activity, f: Net.Found?, id: String, name: String, uris: List<Uri>, shrink: Boolean) {
            val i = Intent(a, PeerSendActivity::class.java).putExtra("id", id).putExtra("name", name).putExtra("kind", f?.kind ?: "phone")
                .putParcelableArrayListExtra("uris", ArrayList(uris)).putExtra("shrink", shrink)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (f != null) i.putExtra("base", f.base) else i.putExtra("offline", true)
            if (uris.isNotEmpty()) i.clipData = android.content.ClipData.newRawUri("f", uris[0]).apply { for (u in uris.drop(1)) addItem(android.content.ClipData.Item(u)) }
            a.startActivity(i)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        if (savedInstanceState != null) return
        @Suppress("DEPRECATION")
        val given: ArrayList<Uri>? = if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra("uris", Uri::class.java) else intent.getParcelableArrayListExtra("uris")
        if (!given.isNullOrEmpty()) { send(given); return }
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        @Suppress("DEPRECATION")
        try { startActivityForResult(i, 10) } catch (e: Exception) {
            Toast.makeText(this, L.t("Pemilih file tidak tersedia"), Toast.LENGTH_LONG).show(); finish()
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
        val name = intent.getStringExtra("name") ?: L.t("perangkat")
        val phone = intent.getStringExtra("kind") == "phone"
        val offline = intent.getBooleanExtra("offline", false)
        val shrink = intent.getBooleanExtra("shrink", false)
        val link = if (id.isNotEmpty()) Peer.linkById(id) else null
        if (offline && link == null) { finish(); return }
        val msg = Ui.text(c, L.t("Menyiapkan file…"), 15f, false, Ui.INK).apply { setPadding(Ui.dp(c, 24), Ui.dp(c, 12), Ui.dp(c, 24), 0) }
        var stop = false
        val dlg = AlertDialog.Builder(this).setTitle(if (offline) L.f("Titip untuk {}", name) else L.f("Kirim ke {}", name)).setView(msg)
            .setNegativeButton(L.t("Tutup")) { _, _ -> stop = true; finish() }.setCancelable(false).show()
        Thread {
            val dir = java.io.File(cacheDir, "kirim-sekali-" + System.currentTimeMillis()).apply { mkdirs() }
            var keep = false
            var rest: List<Pair<java.io.File, String>> = emptyList()
            val done = java.util.Collections.synchronizedSet(HashSet<Int>())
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
                    // 4.3.3: Kecilkan foto juga berlaku untuk kiriman ke HP
                    if (ok && shrink && ImageShrink.isImageName(nm) && dst.length() > ImageShrink.MAX_BYTES && ImageShrink.shrink(dst))
                        nm = nm.substringBeforeLast('.') + ".jpg"
                    if (ok) dst to nm else null
                }
                if (files.isEmpty()) throw java.io.IOException(L.t("File tidak bisa dibaca."))
                rest = files
                if (offline) throw java.io.IOException(L.f("{} tidak terjangkau.", name))
                val n = Peer.sendEach(base, link, name, files, { t -> if (!stop) runOnUiThread { msg.text = t } }) { i -> done.add(i) }
                rest = emptyList()
                runOnUiThread { msg.text = if (phone) L.f("{} file terkirim ke {}.", n, name) else L.f("{} file terkirim ke {}, masuk folder Masuk.", n, name) }
            } catch (e: Exception) {
                // 4.2.8: tepercaya tidak terjangkau / terputus → tawarkan titip sisa file (papan 43)
                val left = rest.filterIndexed { i, _ -> i !in done }
                if (link != null && phone && left.isNotEmpty() && !stop) {
                    keep = true
                    runOnUiThread {
                        dlg.dismiss()
                        Titip.offer(this, id, name, left) { dir.deleteRecursively(); finish() }
                    }
                } else runOnUiThread { msg.text = L.tn(e.message) ?: L.t("Gagal mengirim.") }
            } finally { if (!keep) dir.deleteRecursively() }
            if (!keep) runOnUiThread { dlg.getButton(AlertDialog.BUTTON_NEGATIVE)?.text = L.t("Selesai") }
        }.start()
    }
}
