package pl.pierun.bastion

import android.content.Context

class Usage(ctx: Context) {
    private val p = ctx.getSharedPreferences("usage_rolling", Context.MODE_PRIVATE)

    private fun buckets(now: Long): Map<Long, Long> =
        p.all.mapNotNull { (k, v) ->
            val b = k.removePrefix("b").toLongOrNull() ?: return@mapNotNull null
            if (b * BUCKET + WINDOW <= now) null else b to ((v as? Long) ?: 0L)
        }.toMap()

    fun today(now: Long = System.currentTimeMillis()): Long = buckets(now).values.sum()

    @Synchronized
    fun add(ms: Long, now: Long = System.currentTimeMillis()) {
        if (ms <= 0) return
        val b = now / BUCKET
        val e = p.edit()
        p.all.keys.forEach { k ->
            val kb = k.removePrefix("b").toLongOrNull()
            if (kb == null || kb * BUCKET + WINDOW <= now) e.remove(k)
        }
        e.putLong("b$b", p.getLong("b$b", 0) + ms).apply()
    }

    fun exceeded(now: Long = System.currentTimeMillis()): Boolean = today(now) >= LIMIT

    fun nextFree(now: Long = System.currentTimeMillis()): Long {
        val first = buckets(now).keys.minOrNull() ?: return now
        return (first + 1) * BUCKET + WINDOW
    }

    companion object {
        const val LIMIT = 60 * 60_000L
        const val WINDOW = 24 * 3_600_000L
        const val BUCKET = 5 * 60_000L
    }
}
