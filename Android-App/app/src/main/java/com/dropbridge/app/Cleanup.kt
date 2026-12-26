package com.dropbridge.app

import android.content.Context
import java.io.File

/**
 * 4.2.12 Pengaturan › HP ini › File sementara (papan 52): sisa salinan dan kiriman terputus.
 * TIDAK disentuh: antrean (filesDir/queue), titipan yang masih menunggu (daftar Titip),
 * dan apa pun yang berubah dalam 10 menit terakhir (mungkin sedang dipakai).
 */
object Cleanup {
    private const val FRESH_MS = 10 * 60_000L

    private fun candidates(c: Context): List<File> {
        val now = System.currentTimeMillis()
        val out = ArrayList<File>()
        fun walk(f: File) {
            if (f.isDirectory) f.listFiles()?.forEach { walk(it) }
            else if (now - f.lastModified() > FRESH_MS) out.add(f)
        }
        // Cache: foto kamera, salinan berbagi, kirim-sekali, unduhan pembaruan. Folder "host" dipakai selama berbagi aktif.
        c.cacheDir.listFiles()?.forEach { if (!(it.name == "host" && Host.server != null)) walk(it) }
        // Kiriman masuk yang terputus (sisa setengah jadi)
        File(c.getExternalFilesDir(null) ?: c.filesDir, "terima").let { walk(it) }
        // File titipan yang tidak lagi tercatat
        val keep = Titip.all().map { it.path }.toSet()
        File(c.filesDir, "titip").listFiles()?.forEach { if (it.isFile && it.absolutePath !in keep && now - it.lastModified() > FRESH_MS) out.add(it) }
        return out
    }

    fun size(c: Context): Long = candidates(c).sumOf { it.length() }

    /** Hapus; kembalikan jumlah byte yang dibebaskan. */
    fun clean(c: Context): Long {
        var freed = 0L
        for (f in candidates(c)) { val n = f.length(); if (f.delete()) freed += n }
        return freed
    }

    fun human(b: Long): String = when {
        b >= 1L shl 30 -> String.format(java.util.Locale.US, "%.1f GB", b / 1073741824.0)
        b >= 1L shl 20 -> "${b shr 20} MB"
        b >= 1024 -> "${b shr 10} KB"
        else -> "$b B"
    }
}
