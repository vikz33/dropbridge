package com.dropbridge.app

/**
 * 4.3.8 (papan 95): "Menunggu untuk HP ini": file yang antre di komputer lain untuk HP ini.
 * Ditanyakan ke komputer tepercaya yang terjangkau lewat GET /dbp/1/waiting (paling sering tiap 20 detik).
 */
object Waiting {
    class Item(val name: String, val size: Long, val status: String, val note: String)
    class From(val id: String, val name: String, val base: String, val link: Peer.Link, val items: List<Item>)

    @Volatile var list: List<From> = emptyList(); private set
    @Volatile private var at = 0L
    @Volatile private var busy = false

    fun count(): Int = list.sumOf { it.items.size }

    /** Tanya ulang di latar (force = abaikan jeda 20 detik). done dipanggil di thread latar. */
    fun refresh(force: Boolean = false, done: (() -> Unit)? = null) {
        val now = System.currentTimeMillis()
        if (busy || (!force && now - at < 20_000)) return  // tidak ditanya ulang: done tidak dipanggil
        busy = true
        Thread {
            try {
                val out = ArrayList<From>()
                for (l in Peer.links()) {
                    val f = DevTiles.foundFor(l.id) ?: continue
                    if (f.kind == "phone") continue
                    val j = Peer.waiting(f.base, l) ?: continue
                    val arr = j.optJSONArray("items") ?: continue
                    val items = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map {
                        Item(it.optString("name"), it.optLong("size"), it.optString("status"), it.optString("note"))
                    }
                    if (items.isNotEmpty()) out.add(From(l.id, j.optString("from").ifEmpty { f.host }, f.base, l, items))
                }
                list = out
                at = System.currentTimeMillis()
            } finally {
                busy = false
                done?.invoke()
            }
        }.start()
    }

    fun kick(f: From, done: (Boolean) -> Unit) {
        Thread { done(Peer.waitingKick(f.base, f.link)) }.start()
    }
}
