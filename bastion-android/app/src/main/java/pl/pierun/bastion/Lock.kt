package pl.pierun.bastion

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

class Lock(private val ctx: Context) {
    private val p = ctx.getSharedPreferences("bastion", Context.MODE_PRIVATE)

    val locked get() = p.getBoolean("locked", false)
    val days get() = p.getInt("days", MIN_DAYS)
    val requested get() = p.getBoolean("requested", false)

    fun leftMs(): Long = maxOf(days * DAY - p.getLong("counted", 0), 0)

    private fun boot(): Int = Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, -1)

    @Synchronized
    fun tick() {
        val wall = System.currentTimeMillis()
        val mono = SystemClock.elapsedRealtime()
        val boot = boot()
        val e = p.edit()
        if (requested) {
            val delta = if (boot == p.getInt("lastBoot", -2)) {
                mono - p.getLong("lastMono", mono)
            } else {
                (wall - p.getLong("lastWall", wall)).coerceIn(0, MAX_GAP)
            }
            val counted = p.getLong("counted", 0) + maxOf(delta, 0)
            e.putLong("counted", counted)
            if (counted >= days * DAY) {
                e.putBoolean("locked", false).putBoolean("requested", false).putLong("counted", 0)
            }
        }
        e.putLong("lastWall", wall).putLong("lastMono", mono).putInt("lastBoot", boot).commit()
    }

    @Synchronized
    fun lock(d: Int) {
        tick()
        p.edit().putBoolean("locked", true).putInt("days", maxOf(d, MIN_DAYS))
            .putBoolean("requested", false).putLong("counted", 0).commit()
    }

    @Synchronized
    fun request() {
        tick()
        if (locked) p.edit().putBoolean("requested", true).putLong("counted", 0).commit()
    }

    @Synchronized
    fun cancel() {
        p.edit().putBoolean("requested", false).putLong("counted", 0).commit()
    }

    @Synchronized
    fun tryCode(code: String): Boolean {
        if (!Palette.blend(code)) return false
        p.edit().putBoolean("locked", false).putBoolean("requested", false).putLong("counted", 0).commit()
        return true
    }

    companion object {
        const val MIN_DAYS = 30
        const val DAY = 86_400_000L
        const val MAX_GAP = 12 * 3_600_000L
    }
}
