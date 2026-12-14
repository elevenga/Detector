package pl.pierun.bastion

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Relax(ctx: Context) {
    private val p = ctx.getSharedPreferences("relax", Context.MODE_PRIVATE)
    private val stats = Stats(ctx)
    private val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun level(cat: String): Int = p.getInt("lvl_$cat", 0)

    fun start(now: Long = System.currentTimeMillis()) {
        p.edit().clear().putLong("start", now).commit()
    }

    private fun startTime(): Long {
        val s = p.getLong("start", 0)
        if (s > 0) return s
        val now = System.currentTimeMillis()
        p.edit().putLong("start", now).commit()
        return now
    }

    @Synchronized
    fun addUsage(cats: Collection<String>, now: Long = System.currentTimeMillis()) {
        if (cats.isEmpty()) return
        val day = fmt.format(Date(now))
        val cutoff = fmt.format(Date(now - 90 * Lock.DAY))
        val e = p.edit()
        p.all.keys.filter { it.startsWith("u:") && it.substring(2, 12) < cutoff }.forEach { e.remove(it) }
        cats.filter { it in CATS }.forEach { e.putInt("u:$day:$it", p.getInt("u:$day:$it", 0) + 1) }
        e.apply()
    }

    private fun activeDays(cat: String, since: Long): Int {
        val from = fmt.format(Date(since))
        return p.all.count { (k, v) -> k.startsWith("u:") && k.endsWith(":$cat") && k.substring(2, 12) >= from && ((v as? Int) ?: 0) >= 10 }
    }

    private fun catOf(e: Stats.Full): Pair<String, Double>? {
        if (e.cat != null) return e.cat to e.w
        return when {
            e.kind in Rewards.PORN -> "heavy" to 1.0
            e.kind == "limit rolek" -> "reels" to 0.5
            e.kind.startsWith("ASMR") -> "mild" to 0.5
            else -> null
        }
    }

    @Synchronized
    fun update(now: Long = System.currentTimeMillis()) {
        val start = startTime()
        val all = stats.eventsFull()
        val ev = all.mapNotNull { e -> catOf(e)?.let { Triple(e.t, it.first, it.second) } }
        var cursor = p.getLong("cursor", start)
        val levels = CATS.keys.associateWith { level(it) }.toMutableMap()
        val changed = CATS.keys.associateWith { p.getLong("chg_$it", start) }.toMutableMap()
        val e = p.edit()
        for ((t, c, _) in ev) {
            if (t > cursor && c == "heavy") {
                for (k in CATS.keys) {
                    levels[k] = maxOf(0, levels[k]!! - 2)
                    changed[k] = t
                }
            }
        }
        cursor = maxOf(cursor, ev.maxOfOrNull { it.first } ?: cursor)
        val passAsked = all.any { it.t >= now - 30 * Lock.DAY && it.kind == "prośba o przepustkę" }
        for ((c, top) in CATS) {
            val lvl = levels[c]!!
            val w30 = ev.filter { it.second == c && it.first >= now - 30 * Lock.DAY }.sumOf { it.third }
            if (lvl > 0 && w30 >= 1.0 && now - p.getLong("tgt_$c", 0) >= 7 * Lock.DAY) {
                levels[c] = lvl - 1
                e.putLong("tgt_$c", now)
                changed[c] = now
                continue
            }
            if (now - start < START || lvl >= top || passAsked) continue
            if (now - changed[c]!! < 30 * Lock.DAY) continue
            val days = activeDays(c, now - 60 * Lock.DAY)
            val w60 = ev.filter { it.second == c && it.first >= now - 60 * Lock.DAY }.sumOf { it.third }
            if (days >= 20 && w60 / days <= 1.0 / 30) {
                levels[c] = lvl + 1
                changed[c] = now
            }
        }
        levels.forEach { (k, v) -> e.putInt("lvl_$k", v) }
        changed.forEach { (k, v) -> e.putLong("chg_$k", v) }
        e.putLong("cursor", cursor).commit()
    }

    companion object {
        const val START = 90 * Lock.DAY
        val CATS = mapOf("streams" to 2, "titles" to 2, "reels" to 2, "mild" to 1)
        val NOT_BLOCKS = setOf(
            "przepustka", "prośba o przepustkę", "przepustka użyta", "przepustka anulowana",
            "rezygnacja z przepustki", "użyto kodu", "Discord (zakryte)"
        )
    }
}
