package pl.pierun.bastion

import android.content.Context

class BlockList(ctx: Context) {
    private val p = ctx.getSharedPreferences("blocklist", Context.MODE_PRIVATE)
    private var cache: List<Regex>? = null

    fun names(): List<String> = p.all.keys.sortedBy { it.lowercase() }

    fun add(name: String) {
        val n = name.trim()
        if (Scorer.normalize(n).trim().length < 3) return
        p.edit().putLong(n, System.currentTimeMillis()).commit()
        cache = null
    }

    fun remove(name: String) {
        p.edit().remove(name).commit()
        cache = null
    }

    fun reload() {
        cache = null
    }

    fun match(text: String): Boolean {
        val list = cache ?: names().map { Scorer.compile(it) }.also { cache = it }
        if (list.isEmpty()) return false
        val n = Scorer.normalize(text)
        return list.any { it.containsMatchIn(n) }
    }
}
