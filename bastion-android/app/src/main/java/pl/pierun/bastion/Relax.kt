package pl.pierun.bastion

import android.content.Context

class Relax(ctx: Context) {
    private val p = ctx.getSharedPreferences("relax", Context.MODE_PRIVATE)
    private val stats = Stats(ctx)

    val level get() = p.getInt("level", 0)

    fun start(now: Long = System.currentTimeMillis()) {
        p.edit().putLong("start", now).putInt("level", 0).putLong("loosened", 0).putLong("tightened", 0).commit()
    }

    private fun startTime(): Long {
        val s = p.getLong("start", 0)
        if (s > 0) return s
        val now = System.currentTimeMillis()
        p.edit().putLong("start", now).commit()
        return now
    }

    @Synchronized
    fun update(now: Long = System.currentTimeMillis()) {
        val start = startTime()
        if (now - start < START) return
        val events = stats.events()
        val blocks = { since: Long -> events.count { it.first >= since && it.second !in NOT_BLOCKS } }
        val passes = { since: Long -> events.count { it.first >= since && it.second == "prośba o przepustkę" } }
        val lvl = level
        val e = p.edit()
        if (lvl > 0 && now - p.getLong("tightened", 0) >= 7 * Lock.DAY && blocks(now - 30 * Lock.DAY) >= 5) {
            e.putInt("level", lvl - 1).putLong("tightened", now).putLong("loosened", now)
        } else if (lvl < MAX && now - maxOf(p.getLong("loosened", 0), start + START - CHECK) >= CHECK &&
            blocks(now - 60 * Lock.DAY) <= 2 && passes(now - 60 * Lock.DAY) == 0
        ) {
            e.putInt("level", lvl + 1).putLong("loosened", now)
        }
        e.commit()
    }

    companion object {
        const val MAX = 5
        const val START = 180 * Lock.DAY
        const val CHECK = 30 * Lock.DAY
        val NOT_BLOCKS = setOf(
            "przepustka", "prośba o przepustkę", "przepustka użyta", "przepustka anulowana",
            "rezygnacja z przepustki", "użyto kodu"
        )
    }
}
