package com.dropbridge.app

/**
 * 4.2.13 (papan 56): perangkat favorit (★). Favorit tetap tampil di lembar "Kirim ke mana?"
 * walau tidak terjangkau; kirimannya masuk antrean (laptop) atau titip (HP).
 * Hanya untuk perangkat tepercaya. Tujuan utama (laptop aktif) otomatis dihitung favorit.
 */
object Fav {
    private fun load(): MutableSet<String> = Prefs.get("favs").split('\n').filter { it.isNotEmpty() }.toMutableSet()
    private fun save(s: Set<String>) = Prefs.put("favs", s.joinToString("\n"))

    fun has(key: String): Boolean = key.isNotEmpty() && key in load()
    fun set(key: String, on: Boolean) {
        if (key.isEmpty()) return
        val s = load(); if (on) s.add(key) else s.remove(key); save(s)
    }
    fun drop(key: String) = set(key, false)

    fun key(e: PcEntry): String = e.id.ifEmpty { e.server }
    fun laptop(e: PcEntry): Boolean = Pcs.isActive(e) || has(key(e))
}
