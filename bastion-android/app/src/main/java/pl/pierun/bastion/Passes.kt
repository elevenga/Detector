package pl.pierun.bastion

import android.content.Context

class Passes(ctx: Context) {
    private val p = ctx.getSharedPreferences("passes", Context.MODE_PRIVATE)

    data class Phase(val periodMs: Long, val allowed: Int, val label: String)

    data class State(
        val phase: Phase?,
        val left: Int,
        val nextPeriod: Long,
        val pendingAt: Long,
        val activeUntil: Long
    )

    fun start(now: Long = System.currentTimeMillis()) {
        p.edit().putLong("start", now).remove("pending").remove("waited").remove("until")
            .putString("used", firstRound(now)).putBoolean("firstRound", true).commit()
    }

    private fun firstRound(now: Long): String = List(PHASES.first().second.allowed) { now }.joinToString(",")

    @Synchronized
    private fun ensureFirstRound() {
        if (p.getBoolean("firstRound", false)) return
        val now = System.currentTimeMillis()
        val list = (used() + List(PHASES.first().second.allowed) { now }).takeLast(50)
        p.edit().putString("used", list.joinToString(",")).putBoolean("firstRound", true).commit()
    }

    private fun startTime(): Long {
        val s = p.getLong("start", 0)
        if (s > 0) return s
        val now = System.currentTimeMillis()
        p.edit().putLong("start", now).commit()
        ensureFirstRound()
        return now
    }

    private fun used(): List<Long> =
        (p.getString("used", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }

    private fun phaseAt(now: Long): Pair<Phase?, Long> {
        val elapsed = now - startTime()
        var offset = 0L
        for ((weeks, phase) in PHASES) {
            val len = weeks * WEEK
            if (elapsed < offset + len) return phase to (startTime() + offset)
            offset += len
        }
        return null to 0L
    }

    @Synchronized
    fun state(now: Long = System.currentTimeMillis()): State {
        ensureFirstRound()
        activate(now)
        val (phase, phaseStart) = phaseAt(now)
        val until = p.getLong("until", 0)
        val pending = p.getLong("pending", 0)
        if (phase == null) return State(null, 0, 0, pending, until)
        val inWindow = used().filter { it > now - phase.periodMs && it <= now }
        val renew = inWindow.minOrNull()?.plus(phase.periodMs) ?: now
        return State(phase, maxOf(phase.allowed - inWindow.size, 0), renew, pending, until)
    }

    @Synchronized
    private fun activate(now: Long) {
        val pending = p.getLong("pending", 0)
        if (pending > 0 && p.getLong("waited", 0) >= WAIT) {
            val list = (used() + now).takeLast(50)
            p.edit().remove("pending").remove("waited").putLong("until", now + DURATION)
                .putString("used", list.joinToString(",")).commit()
        }
    }

    fun waited(): Long = p.getLong("waited", 0)

    @Synchronized
    fun addWaited(ms: Long): Boolean {
        if (p.getLong("pending", 0) == 0L) return false
        val w = minOf(p.getLong("waited", 0) + maxOf(ms, 0), WAIT)
        p.edit().putLong("waited", w).commit()
        if (w >= WAIT) {
            activate(System.currentTimeMillis())
            return true
        }
        return false
    }

    fun active(now: Long = System.currentTimeMillis()): Boolean {
        activate(now)
        return now < p.getLong("until", 0)
    }

    @Synchronized
    fun request(now: Long = System.currentTimeMillis()): Boolean {
        val s = state(now)
        if (s.left <= 0 || s.pendingAt > 0 || now < s.activeUntil) return false
        p.edit().putLong("pending", now).putLong("waited", 0).commit()
        return true
    }

    @Synchronized
    fun cancel() {
        p.edit().remove("pending").remove("waited").commit()
    }

    companion object {
        const val DAY = 86_400_000L
        const val WEEK = 7 * DAY
        const val WAIT = 5 * 60_000L
        const val DURATION = 30 * 60_000L
        val PHASES = listOf(
            2L to Phase(DAY, 2, "2 na dzień"),
            2L to Phase(DAY, 1, "1 na dzień"),
            4L to Phase(2 * DAY, 1, "1 na 2 dni"),
            4L to Phase(WEEK, 2, "2 na tydzień"),
            4L to Phase(WEEK, 1, "1 na tydzień")
        )
    }
}
