package com.dropbridge.app

import android.app.Activity
import android.app.AlertDialog
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * 4.2.8 (papan 43–45): titip kiriman ke HP tepercaya yang sedang tidak terjangkau.
 * File disalin ke penyimpanan aplikasi, lalu terkirim sendiri saat HP tujuan terlihat lagi
 * (siaran "hello", Cari lagi, atau tugas latar), juga saat aplikasi ditutup.
 */
object Titip {
    class T(val qid: String, val peer: String, val name: String, val path: String, val size: Long)

    private const val JOB_ID = 4713
    private val lock = Any()
    @Volatile private var running = false
    private var app: Context? = null

    fun init(c: Context) { Prefs.init(c); if (app == null) app = c.applicationContext }

    /** Dari siaran "hello" (tanpa Context): pakai Context aplikasi yang sudah dicatat. */
    fun wake() { app?.let { kick(it) } }

    private fun dir(c: Context) = File(c.filesDir, "titip").apply { mkdirs() }

    private fun load(): JSONArray = try { JSONArray(Prefs.get("titip").ifEmpty { "[]" }) } catch (e: Exception) { JSONArray() }

    fun all(): List<T> = synchronized(lock) {
        val a = load()
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
            T(it.optString("qid"), it.optString("peer"), it.optString("name"), it.optString("path"), it.optLong("size"))
        }
    }

    fun of(peer: String): List<T> = all().filter { it.peer == peer }
    fun count(peer: String): Int = of(peer).size

    /** Pindahkan file (salinan sementara) ke titipan untuk perangkat [peer]. */
    fun add(c: Context, peer: String, files: List<Pair<File, String>>): Int {
        init(c)
        var n = 0
        synchronized(lock) {
            val a = load()
            for ((f, nm) in files) {
                val qid = UUID.randomUUID().toString()
                val dst = File(dir(c), qid)
                val ok = f.renameTo(dst) || try { f.copyTo(dst, true); true } catch (e: Exception) { false }
                if (!ok) continue
                a.put(JSONObject().put("qid", qid).put("peer", peer).put("name", nm).put("path", dst.absolutePath)
                    .put("size", dst.length()).put("added", System.currentTimeMillis()))
                n++
            }
            Prefs.put("titip", a.toString())
        }
        schedule(c)
        return n
    }

    fun remove(qid: String) = drop { it.optString("qid") == qid }
    fun cancel(peer: String) = drop { it.optString("peer") == peer }

    private fun drop(match: (JSONObject) -> Boolean) {
        synchronized(lock) {
            val a = load(); val keep = JSONArray()
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                if (match(o)) File(o.optString("path")).delete() else keep.put(o)
            }
            Prefs.put("titip", keep.toString())
        }
    }

    /** Coba kirim semua titipan sekarang (di thread sendiri; aman dipanggil sering). */
    fun kick(c: Context, done: (() -> Unit)? = null) {
        init(c)
        if (all().isEmpty() || running) { done?.invoke(); return }
        Thread { flush(c.applicationContext); done?.invoke() }.start()
    }

    /** Kirim titipan per perangkat. Kembalikan true bila semua sudah terkirim. */
    fun flush(c: Context): Boolean {
        synchronized(lock) { if (running) return false; running = true }
        try {
            for ((peer, items) in all().groupBy { it.peer }) {
                val link = Peer.linkById(peer)
                if (link == null) { cancel(peer); continue } // sudah diputus: titipan dibuang
                val mate = Recv.mates().firstOrNull { it.id == peer }
                val name = mate?.name ?: L.t("perangkat")
                val bases = listOfNotNull(Recv.near[peer]?.addr, mate?.addr, mate?.ts).filter { it.isNotEmpty() }.distinct().map { "http://$it" }
                val base = bases.firstOrNull { b -> Peer.verify(b, link) != null } ?: continue
                val live = items.filter { File(it.path).isFile }
                items.filter { it !in live }.forEach { remove(it.qid) }
                if (live.isEmpty()) continue
                var sent = 0
                try {
                    Peer.sendEach(base, link, name, live.map { File(it.path) to it.name }, {}) { i -> remove(live[i].qid); sent++ }
                } catch (e: Exception) { /* dicoba lagi nanti */ }
                if (sent > 0) {
                    Notify.titip(c, L.f("{} file titipan terkirim ke {}", sent, name))
                    Status.line = "$sent file titipan terkirim ke $name"
                }
            }
        } finally { running = false }
        return all().isEmpty()
    }

    // ---------- Tugas latar: dicoba lagi saat ada Wi-Fi, makin lama makin jarang ----------
    fun schedule(c: Context) {
        val a = c.applicationContext
        init(a)
        if (all().isEmpty()) return
        val js = a.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        if (js.allPendingJobs.any { it.id == JOB_ID }) return
        val info = JobInfo.Builder(JOB_ID, ComponentName(a, TitipJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(60_000L)
            .setBackoffCriteria(120_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .setPersisted(false)
            .build()
        try { js.schedule(info) } catch (e: Exception) { /* abaikan */ }
    }

    // ---------- Papan 43: tawaran titip ----------
    fun offer(a: Activity, peer: String, name: String, files: List<Pair<File, String>>, after: (Boolean) -> Unit) {
        val n = files.size
        AlertDialog.Builder(a).setTitle(L.f("{} tidak terjangkau", name))
            .setMessage(L.f("{} file dititipkan di HP ini dan terkirim sendiri saat {} tersambung lagi (satu Wi-Fi atau Tailscale).\n\nTetap jalan walau aplikasi ditutup. Bisa dibatalkan di Kelola perangkat.", n, name))
            .setPositiveButton(L.f("Titipkan {} file", n)) { _, _ ->
                val k = add(a, peer, files)
                android.widget.Toast.makeText(a, L.f("{} file dititipkan untuk {}", k, name), android.widget.Toast.LENGTH_LONG).show()
                after(true)
            }
            .setNegativeButton(L.t("Batal")) { _, _ -> after(false) }
            .setOnCancelListener { after(false) }
            .show()
    }

    // ---------- Papan 45: daftar titipan ----------
    fun sheet(a: Activity, peer: String, name: String, changed: () -> Unit) {
        val c: Context = a
        val (d, box) = Ui.sheet(a, L.f("Titipan ke {}", name)) { changed() }
        fun mb(b: Long) = String.format("%.1f MB", b / 1048576.0).replace('.', ',')
        val info = Ui.text(c, "", 13f, false, Ui.MUTED)
        box.addView(info, Ui.lp(c, b = 10))
        val list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        box.addView(list)
        fun render() {
            val items = of(peer)
            if (items.isEmpty()) { d.dismiss(); return }
            info.text = L.f("{} file · {} · menunggu {} tersambung. Dicoba lagi tiap kali terlihat.", items.size, mb(items.sumOf { it.size }), name)
            list.removeAllViews()
            for (t in items) {
                val x = TextView(c).apply {
                    text = "✕"; textSize = 18f; setTextColor(Ui.MUTED); gravity = android.view.Gravity.CENTER
                    minimumWidth = Ui.dp(c, 44); minimumHeight = Ui.dp(c, 44); contentDescription = L.t("Hapus dari titipan")
                }
                val row = Ui.settingRow(c, t.name, mb(t.size) + L.t(" · menunggu"), x)
                x.setOnClickListener { remove(t.qid); render() }
                list.addView(row)
            }
        }
        render()
        val btns = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        btns.addView(Ui.button(c, L.t("Batalkan semua"), Ui.Kind.OUTLINE, 48) {
            AlertDialog.Builder(a).setTitle(L.f("Batalkan semua titipan ke {}?", name))
                .setMessage(L.t("Salinan file di HP ini dihapus. File asli di Galeri tidak tersentuh."))
                .setPositiveButton(L.t("Batalkan semua")) { _, _ -> cancel(peer); d.dismiss() }
                .setNegativeButton(L.t("Kembali"), null).show()
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { rightMargin = Ui.dp(c, 8) })
        btns.addView(Ui.button(c, L.t("Coba sekarang"), Ui.Kind.PRIMARY, 48) {
            info.text = L.f("Mencari {}…", name)
            kick(a) { a.runOnUiThread { if (count(peer) > 0) { render(); info.text = L.f("{} belum terjangkau. ", name) + info.text } else d.dismiss() } }
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        box.addView(btns, Ui.lp(c, t = 12))
        box.addView(Ui.text(c, L.t("Setelah terkirim: muncul notifikasi, lalu salinan di HP ini dihapus."), 12f, false, Ui.MUTED), Ui.lp(c, t = 10))
        d.show()
    }
}

class TitipJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Titip.init(this)
        if (Titip.all().isEmpty()) return false
        Thread {
            val done = try { Titip.flush(applicationContext) } catch (e: Exception) { false }
            jobFinished(params, !done)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
