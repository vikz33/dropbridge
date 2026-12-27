package com.dropbridge.app

import android.content.Context
import java.util.Locale

/**
 * 4.2.15: bahasa tampilan HP (Indonesia / English).
 *
 * Teks sumber tetap bahasa Indonesia di kode dan sekaligus menjadi kunci kamus.
 * - `L.t("Teks")` untuk teks tetap; `L.f("Ada {} file", n)` untuk teks berisian (isian `{}` urut, atau `{1}`, `{2}`).
 * - Kamus English: `assets/i18n_en.tsv` (satu baris = kunci TAB terjemahan, escape seperti di Kotlin).
 * - Teks status yang dibandingkan di kode (mis. `Status.line`) dibiarkan Indonesia dan baru diterjemahkan saat
 *   ditampilkan: `L.t` juga mengenali pola `{}` dan ikut menerjemahkan isinya.
 * Pilihan disimpan di Prefs "lang": "" = ikuti HP (Indonesia bila bahasa HP Indonesia, selain itu English), "id", "en".
 * Teks baru yang dilihat pengguna wajib ditambahkan ke kamus (lihat PANDUAN_TIM).
 */
object L {
    @Volatile var en = false
        private set
    private var map: HashMap<String, String>? = null
    private var pats: List<Pair<Regex, String>> = emptyList()

    /** Pilihan tersimpan: "", "id", atau "en". */
    val pref: String get() = Prefs.get("lang")

    fun systemIsId(): Boolean = Locale.getDefault().language.lowercase() in setOf("id", "in", "ms")

    fun init(ctx: Context) {
        en = when (pref) { "en" -> true; "id" -> false; else -> !systemIsId() }
        if (en && map == null) load(ctx.applicationContext)
    }

    private fun load(ctx: Context) {
        val m = HashMap<String, String>(1200)
        val p = ArrayList<Pair<Regex, String>>()
        try {
            ctx.assets.open("i18n_en.tsv").bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (raw in lines) {
                    val line = raw.trimEnd('\r')  // berkas bisa ber-CRLF setelah checkout di Windows
                    val tab = line.indexOf('\t')
                    if (tab <= 0) continue
                    val k = unesc(line.substring(0, tab))
                    val v = unesc(line.substring(tab + 1))
                    m[k] = v
                    if (k.contains("{}")) p.add(pattern(k) to v)
                }
            }
        } catch (_: Exception) { }
        // Pola yang lebih panjang dulu, supaya yang lebih khusus menang
        pats = p.sortedByDescending { it.first.pattern.length }
        map = m
    }

    private fun pattern(k: String): Regex =
        Regex(k.split("{}").joinToString("(.*?)") { Regex.escape(it) }, RegexOption.DOT_MATCHES_ALL)

    private fun unesc(s: String): String {
        if (!s.contains('\\')) return s
        val b = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    'n' -> b.append('\n'); 't' -> b.append('\t')
                    else -> b.append(n)
                }
                i += 2
            } else { b.append(c); i++ }
        }
        return b.toString()
    }

    /** Terjemahan teks tetap (atau teks jadi yang cocok dengan pola kamus). */
    fun t(s: String): String = tr(s, 0)

    /** Seperti [t], untuk pesan yang bisa null (mis. `e.message`). */
    fun tn(s: String?): String? = s?.let { t(it) }

    private fun tr(s: String, depth: Int): String {
        if (!en || s.isEmpty()) return s
        val m = map ?: return s
        m[s]?.let { return it }
        if (depth > 2) return s
        for ((re, v) in pats) {
            val r = re.matchEntire(s) ?: continue
            return plural(fill(v, r.groupValues.drop(1).map { tr(it, depth + 1) }))
        }
        return s
    }

    /** Teks berisian: kunci memakai `{}` di tempat isian. */
    fun f(key: String, vararg a: Any?): String {
        val v = if (en) map?.get(key) ?: key else key
        val s = fill(v, a.map { it.toString() })
        return if (en) plural(s) else s
    }

    private fun fill(v: String, args: List<String>): String {
        val b = StringBuilder(v.length + 16)
        var next = 0
        var i = 0
        while (i < v.length) {
            if (v[i] == '{') {
                val end = v.indexOf('}', i)
                if (end > i) {
                    val inner = v.substring(i + 1, end)
                    val idx = if (inner.isEmpty()) next++ else inner.toIntOrNull()?.minus(1)
                    if (idx != null) {
                        b.append(args.getOrElse(idx) { "" }); i = end + 1; continue
                    }
                }
            }
            b.append(v[i]); i++
        }
        return b.toString()
    }

    private val ONE = Regex("(?<![\\d.,])1 (file|photo|folder|device|phone|minute|day|level|text|line|time)s\\b")
    private fun plural(s: String): String = if (s.contains("1 ")) ONE.replace(s) { "1 " + it.groupValues[1] } else s

    /** Locale untuk tanggal/jam. */
    fun locale(): Locale = if (en) Locale.ENGLISH else Locale("id")
}
