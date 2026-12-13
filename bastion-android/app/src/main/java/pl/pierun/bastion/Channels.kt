package pl.pierun.bastion

import android.content.Context

class Channels(ctx: Context) {
    private val p = ctx.getSharedPreferences("channels", Context.MODE_PRIVATE)

    data class Entry(val name: String, val activeAt: Long)

    fun entries(): List<Entry> = p.all.mapNotNull { (k, v) ->
        (v as? Long)?.let { Entry(k, it + Exempt.DELAY) }
    }.sortedBy { it.name.lowercase() }

    fun add(name: String, locked: Boolean) {
        val n = name.trim()
        if (n.isEmpty()) return
        p.edit().putLong(n, System.currentTimeMillis() - if (locked) 0 else Exempt.DELAY).commit()
    }

    fun remove(name: String) {
        p.edit().remove(name).commit()
    }

    fun activeKeys(): List<String> {
        val now = System.currentTimeMillis()
        return entries().filter { it.activeAt <= now }.map { key(it.name) }.filter { it.length >= 3 }
    }

    companion object {
        fun key(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }
    }
}
