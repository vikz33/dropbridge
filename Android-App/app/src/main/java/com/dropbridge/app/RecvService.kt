package com.dropbridge.app

import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress

/**
 * 4.2: menjaga HP bisa ditemukan dan menerima, juga saat aplikasi ditutup (ilustrasi "11 · menerima saat aplikasi tertutup").
 * Android mewajibkan notifikasi tetap "DropBridge siap menerima". Mati bila Recv.on dimatikan di Pengaturan.
 */
class RecvService : Service() {
    companion object {
        const val NOTIF_ID = 42
        @Volatile var running = false

        @Volatile var light = false

        /**
         * Nyalakan (dipanggil saat aplikasi dibuka dan saat HP menyala). Recv.on mati: hanya selama aplikasi terbuka
         * (tanpa notifikasi tetap; berhenti sendiri ±30 dtk setelah aplikasi ditinggalkan).
         */
        fun ensure(c: Context) {
            Prefs.init(c)
            if (c is Activity) RecvNote.watch(c.application) // sebelum super.onResume: layar ini ikut terhitung
            val fg = want()
            if (running && light == !fg) return
            if (running) stop(c)
            if (!fg && c !is Activity && RecvNote.visible == 0) return // aplikasi masih terbuka (mis. Hentikan dari notifikasi): tetap menyala
            val i = Intent(c, RecvService::class.java)
            try {
                if (fg && Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
            } catch (e: Exception) { /* sistem menolak: coba lagi saat aplikasi dibuka */ }
        }

        /** Tetap di latar dengan notifikasi: menerima saat aplikasi ditutup, atau 4.3 sedang membagikan ke sekitar. */
        fun want(): Boolean = Recv.on || Share.active || Recv.timed

        fun stop(c: Context) { c.stopService(Intent(c, RecvService::class.java)) }
    }

    private var udp: DatagramSocket? = null
    private var mlock: WifiManager.MulticastLock? = null
    @Volatile private var alive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Prefs.init(this)
        Titip.init(this)
        light = !want()
        if (!light) {
            val n = RecvNote.idleNote(this)
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            else startForeground(NOTIF_ID, n)
        }
        if (running) return if (light) START_NOT_STICKY else START_STICKY
        running = true
        RecvNote.watch(application)
        if (Recv.server == null) {
            val s = PeerServer(applicationContext)
            if (s.start()) Recv.server = s else { stopSelf(); return START_NOT_STICKY }
        }
        try {
            mlock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("dropbridge").apply {
                setReferenceCounted(false); acquire()
            }
        } catch (e: Exception) { /* tanpa kunci: siaran mungkin tidak terdengar saat layar mati */ }
        alive = true
        Thread { listen() }.start()
        Thread { announce() }.start()
        return if (light) START_NOT_STICKY else START_STICKY
    }

    /** Jawab "siapa di sana?" dan catat "hello" dari perangkat lain (UDP 47800, sama dengan laptop). */
    private fun listen() {
        val s = try {
            DatagramSocket(null).apply { reuseAddress = true; broadcast = true; bind(InetSocketAddress(Net.UDP_PORT)) }
        } catch (e: Exception) { return }
        udp = s
        val buf = ByteArray(2048)
        while (alive) {
            try {
                val p = DatagramPacket(buf, buf.size)
                s.receive(p)
                val text = String(p.data, 0, p.length)
                if (!text.startsWith("{")) continue
                val j = try { JSONObject(text) } catch (e: Exception) { continue }
                if (j.optInt("dbp") != 1) continue
                when (j.optString("t")) {
                    "who" -> if (j.optString("id") != Peer.myId) {
                        val out = Recv.hello(this).toString().toByteArray()
                        s.send(DatagramPacket(out, out.size, p.address, p.port))
                    }
                    "hello" -> Recv.noteHello(j, p.address.hostAddress ?: continue)
                }
            } catch (e: Exception) { if (!alive) break }
        }
    }

    /** Umumkan diri tiap 30 detik supaya tampil di daftar Sekitar laptop dan HP lain. */
    private fun announce() {
        while (alive) {
            try {
                DatagramSocket().use { s ->
                    s.broadcast = true
                    val out = Recv.hello(this).toString().toByteArray()
                    for (t in Net.broadcastTargets()) try { s.send(DatagramPacket(out, out.size, t, Net.UDP_PORT)) } catch (e: Exception) { /* abaikan */ }
                }
            } catch (e: Exception) { /* coba lagi nanti */ }
            for (i in 0 until 30) {
                if (!alive) return
                if (Recv.timedOver()) { // 4.3.2: waktu "10 menit" habis → kembali "Saat dibuka"
                    Recv.until = 0
                    android.os.Handler(android.os.Looper.getMainLooper()).post { RecvService.ensure(applicationContext); RecvNote.idle(applicationContext); Recv.announce(applicationContext) }
                }
                Thread.sleep(1000)
            }
        }
    }

    override fun onDestroy() {
        alive = false
        running = false
        try { udp?.close() } catch (e: Exception) { /* abaikan */ }
        try { mlock?.release() } catch (e: Exception) { /* abaikan */ }
        Recv.server?.stop()
        Recv.server = null
        super.onDestroy()
    }
}

/** Notifikasi penerimaan: tetap (siap/menerima), permintaan Terima/Tolak, selesai, teks. */
@Suppress("DEPRECATION")
object RecvNote {
    private const val CH_ON = "dropbridge_recv"
    private const val CH_ASK = "dropbridge_ask"
    private const val CH_DONE = "dropbridge_got"
    private const val ASK_ID = 43
    private const val DONE_ID = 44
    private const val TEXT_ID = 45
    @Volatile var visible = 0
    private var watching = false

    private fun nm(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun builder(c: Context, ch: String): Notification.Builder {
        if (Build.VERSION.SDK_INT >= 26) {
            val m = nm(c)
            if (m.getNotificationChannel(ch) == null) {
                val (name, imp) = when (ch) {
                    CH_ASK -> "Permintaan Terima/Tolak" to NotificationManager.IMPORTANCE_HIGH
                    CH_DONE -> "File masuk" to NotificationManager.IMPORTANCE_DEFAULT
                    else -> "Siap menerima" to NotificationManager.IMPORTANCE_LOW
                }
                m.createNotificationChannel(NotificationChannel(ch, name, imp))
            }
            return Notification.Builder(c, ch)
        }
        @Suppress("DEPRECATION")
        return Notification.Builder(c).also { if (ch == CH_ASK) it.setPriority(Notification.PRIORITY_HIGH) }
    }

    private fun open(c: Context, cls: Class<*>, code: Int): PendingIntent =
        PendingIntent.getActivity(c, code, Intent(c, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Notifikasi tetap saat diam: "siap menerima", atau 4.3 "Membagikan ke sekitar" dengan +10 mnt / Hentikan. */
    fun idleNote(c: Context): Notification {
        if (!Share.active && Recv.timed) {
            val b = builder(c, CH_ON).setContentTitle(L.f("Menerima sampai {}", java.text.SimpleDateFormat("HH.mm", L.locale()).format(java.util.Date(Recv.until))))
                .setContentText(L.t("Terlihat dan bisa dikirimi walau aplikasi ditutup.")).setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setOngoing(true).setContentIntent(open(c, ReceiveActivity::class.java, 6)).setWhen(Recv.until).setShowWhen(true)
            if (Build.VERSION.SDK_INT >= 24) b.setUsesChronometer(true).setChronometerCountDown(true)
            b.addAction(Notification.Action.Builder(0, L.t("+10 mnt"), recvAct(c, "more", 15)).build())
            b.addAction(Notification.Action.Builder(0, L.t("Hentikan"), recvAct(c, "stop", 16)).build())
            return b.build()
        }
        if (!Share.active) return base(c, L.t("DropBridge siap menerima"), L.t("Bisa ditemukan di Wi-Fi ini · ketuk untuk membuka"))
        val f = Share.files().size; val t = Share.texts().size
        val what = listOfNotNull(if (f > 0) L.f("{} file", f) else null, if (t > 0) L.f("{} teks", t) else null).joinToString(" + ")
        val b = builder(c, CH_ON).setContentTitle(L.t("Membagikan ke sekitar")).setContentText("$what · ${Share.modeLabel()}" +
                if (Share.mode == "code") " · " + L.f("kode {}", Share.code) else "")
            .setSmallIcon(android.R.drawable.stat_sys_upload).setOngoing(true)
            .setContentIntent(open(c, ShareNearActivity::class.java, 5))
        if (Share.ends > 0) {
            b.setWhen(Share.ends).setShowWhen(true)
            if (Build.VERSION.SDK_INT >= 24) b.setUsesChronometer(true).setChronometerCountDown(true)
            b.addAction(Notification.Action.Builder(0, L.t("+10 mnt"), shareAct(c, "more", 13)).build())
        }
        b.addAction(Notification.Action.Builder(0, L.t("Hentikan"), shareAct(c, "stop", 14)).build())
        return b.build()
    }

    private fun recvAct(c: Context, what: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(c, code, Intent(c, RecvActionReceiver::class.java).putExtra("recv", what),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun shareAct(c: Context, what: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(c, code, Intent(c, RecvActionReceiver::class.java).putExtra("share", what),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Perbarui notifikasi tetap (dipanggil saat pembagian berubah). */
    fun idle(c: Context) {
        if (RecvService.running && !RecvService.light) try { nm(c).notify(RecvService.NOTIF_ID, idleNote(c)) } catch (e: Exception) { /* abaikan */ }
    }

    fun base(c: Context, title: String, text: String): Notification = builder(c, CH_ON)
        .setContentTitle(title).setContentText(text).setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentIntent(open(c, ReceiveActivity::class.java, 1)).setOngoing(true).build()

    /** Lacak apakah ada layar aplikasi yang terbuka (permintaan langsung tampil sebagai lembar). */
    fun watch(app: Application) {
        if (watching) return
        watching = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) {
                visible++
                // Di tab Terima permintaan dijawab langsung di halaman: tanpa lembar
                if (a !is PromptActivity && a !is ReceiveActivity && Recv.asks().isNotEmpty()) PromptActivity.show(a)
                Ui.syncDots()
            }
            override fun onActivityPaused(a: Activity) {
                visible = maxOf(0, visible - 1)
                if (visible == 0 && RecvService.light) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    if (visible == 0 && RecvService.light && RecvService.running) RecvService.stop(app)
                }, 30_000)
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    private fun act(c: Context, id: String, accept: Boolean, code: Int): PendingIntent =
        PendingIntent.getBroadcast(c, code, Intent(c, RecvActionReceiver::class.java).putExtra("id", id).putExtra("accept", accept),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Ada permintaan baru: lembar bila aplikasi terbuka, selalu juga notifikasi (bisa dijawab dari situ). */
    fun ask(c: Context) {
        val a = Recv.asks().lastOrNull() ?: return
        val title = if (a.pair) L.f("{} ingin tersambung", a.fromName) else L.f("{} ingin mengirim", a.fromName)
        val text = if (a.pair) L.f("Kode {} · cocokkan dengan layar {}", a.code, a.fromName)
            else if (a.count == 0) L.t("Teks · belum dikenal") else L.f("{} file · {} · belum dikenal", a.count, Xfer.size(a.total))
        val b = builder(c, CH_ASK).setContentTitle(title).setContentText(text).setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentIntent(open(c, PromptActivity::class.java, 2)).setAutoCancel(true)
            .addAction(Notification.Action.Builder(0, L.t("Tolak"), act(c, a.id, false, 10)).build())
            .addAction(Notification.Action.Builder(0, if (a.pair) L.t("Sambung") else L.t("Terima"), act(c, a.id, true, 11)).build())
        if (Build.VERSION.SDK_INT >= 26) b.setTimeoutAfter(120_000)
        try { nm(c).notify(ASK_ID, b.build()) } catch (e: Exception) { /* izin notifikasi belum ada */ }
        Ui.syncDots()
        if (visible > 0 && !ReceiveActivity.shown) try {
            c.startActivity(Intent(c, PromptActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { /* abaikan */ }
    }

    fun askDone(c: Context, id: String) {
        Ui.syncDots()
        if (Recv.asks().isEmpty()) nm(c).cancel(ASK_ID) else ask(c)
    }

    fun progress(c: Context, from: String, i: Int, n: Int) {
        Recv.live = Recv.Live(from, i, n, System.currentTimeMillis())
        if (!RecvService.running || RecvService.light || Share.active || Recv.timed) return
        try { nm(c).notify(RecvService.NOTIF_ID, base(c, L.f("Menerima dari {}", from), if (n > 1) L.f("{} dari {} file", i, n) else L.t("1 file"))) } catch (e: Exception) { /* abaikan */ }
    }

    fun finished(c: Context, from: String, n: Int, photos: Boolean) {
        val what = if (n == 1) "1 ${if (photos) "foto" else "file"}" else "$n ${if (photos) "foto" else "file"}"
        Recv.live = null
        Ui.syncDots()
        if (RecvService.running && !RecvService.light) try { nm(c).notify(RecvService.NOTIF_ID, if (Share.active || Recv.timed) idleNote(c) else base(c, L.t("DropBridge siap menerima"), L.f("Terakhir: {} dari {}", what, from))) } catch (e: Exception) { /* abaikan */ }
        val b = builder(c, CH_DONE).setContentTitle(L.f("{} dari {}", what, from)).setContentText(L.f("Tersimpan di {} › DropBridge", if (photos) "Galeri · Pictures" else "Download"))
            .setSmallIcon(android.R.drawable.stat_sys_download_done).setContentIntent(open(c, ReceiveActivity::class.java, 3)).setAutoCancel(true)
        try { nm(c).notify(DONE_ID, b.build()) } catch (e: Exception) { /* abaikan */ }
    }

    fun text(c: Context, from: String, text: String) {
        Recv.add(Recv.Got("", from, "", 0, System.currentTimeMillis(), text, ""))
        Ui.syncDots()
        val copy = PendingIntent.getBroadcast(c, 12, Intent(c, RecvActionReceiver::class.java).putExtra("copy", text),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = builder(c, CH_DONE).setContentTitle(L.f("Teks dari {}", from)).setContentText(text.take(120))
            .setStyle(Notification.BigTextStyle().bigText(text.take(1000))).setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentIntent(open(c, ReceiveActivity::class.java, 4)).setAutoCancel(true)
            .addAction(Notification.Action.Builder(0, L.t("Salin"), copy).build())
        try { nm(c).notify(TEXT_ID, b.build()) } catch (e: Exception) { /* abaikan */ }
    }
}

/** Tombol di notifikasi: Terima / Tolak / Sambung / Salin. */
class RecvActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Prefs.init(c)
        when (i.getStringExtra("recv")) {
            "more" -> { Recv.extend(c, 10); return }
            "stop" -> { Recv.setMode(c, "open"); return }
        }
        when (i.getStringExtra("share")) {
            "more" -> { Share.extend(10); return }
            "stop" -> { Share.stop(c); return }
        }
        val copy = i.getStringExtra("copy")
        if (copy != null) {
            (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("DropBridge", copy))
            android.widget.Toast.makeText(c, L.t("Teks disalin"), android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val id = i.getStringExtra("id") ?: return
        Recv.answer(id, i.getBooleanExtra("accept", false))
    }
}

/** HP dinyalakan ulang: kembali siap menerima (bila diizinkan di Pengaturan). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == "android.intent.action.MY_PACKAGE_REPLACED") RecvService.ensure(c)
    }
}
