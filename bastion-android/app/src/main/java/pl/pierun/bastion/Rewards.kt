package pl.pierun.bastion

import android.content.Context
import java.util.Calendar

class Rewards(ctx: Context) {
    private val p = ctx.getSharedPreferences("rewards", Context.MODE_PRIVATE)
    private val stats = Stats(ctx)

    private fun dayStart(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun start(): Long {
        val s = p.getLong("start", 0)
        if (s > 0) return s
        val d = dayStart(System.currentTimeMillis())
        p.edit().putLong("start", d).commit()
        return d
    }

    private fun kindOf(kinds: List<String>): String = when {
        kinds.any { it in PORN } -> "wpadka"
        kinds.any { it in SOFT } -> "słabszy"
        else -> "czysty"
    }

    fun report(now: Long = System.currentTimeMillis()): String {
        val from = monthStart(now, -1)
        val to = monthStart(now, 0)
        val byDay = HashMap<Long, MutableList<String>>()
        stats.events().forEach { (t, k) -> byDay.getOrPut(dayStart(t)) { mutableListOf() }.add(k) }
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val loc = java.util.Locale("pl")
        val d = deposits(now).filterKeys { it in from until to }
        val sb = StringBuilder("Bastion – telefon – spis za poprzedni miesiąc\n")
        d.forEach { (day, v) ->
            sb.append(fmt.format(java.util.Date(day))).append(": ")
                .append(String.format(loc, "%.2f zł", v)).append(" (").append(kindOf(byDay[day] ?: emptyList())).append(")\n")
        }
        sb.append(String.format(loc, "Razem: %.2f zł", d.values.sum()))
        return sb.toString()
    }

    private fun deposits(now: Long): Map<Long, Double> {
        val today = dayStart(now)
        val byDay = HashMap<Long, MutableList<String>>()
        stats.events().forEach { (t, k) -> byDay.getOrPut(dayStart(t)) { mutableListOf() }.add(k) }
        val out = LinkedHashMap<Long, Double>()
        var day = start()
        var streak = 0
        val cal = Calendar.getInstance()
        while (day < today) {
            val kinds = byDay[day] ?: emptyList()
            val amount = BASE + minOf(streak * BONUS, CAP)
            when {
                kinds.any { it in PORN } -> {
                    out[day] = 0.0
                    streak = 0
                }
                kinds.any { it in SOFT } -> {
                    out[day] = amount / 2
                    streak++
                }
                else -> {
                    out[day] = amount
                    streak++
                }
            }
            cal.timeInMillis = day
            cal.add(Calendar.DAY_OF_YEAR, 1)
            day = cal.timeInMillis
        }
        return out
    }

    private fun monthStart(t: Long, shift: Int): Long = Calendar.getInstance().apply {
        timeInMillis = dayStart(t)
        set(Calendar.DAY_OF_MONTH, 1)
        add(Calendar.MONTH, shift)
    }.timeInMillis

    private fun payday(now: Long): Long = Calendar.getInstance().apply {
        timeInMillis = dayStart(now)
        set(Calendar.DAY_OF_MONTH, 10)
        when (get(Calendar.DAY_OF_WEEK)) {
            Calendar.SATURDAY -> add(Calendar.DAY_OF_MONTH, -1)
            Calendar.SUNDAY -> add(Calendar.DAY_OF_MONTH, -2)
        }
    }.timeInMillis

    private fun reportMonth(now: Long): String =
        java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.US).format(java.util.Date(monthStart(now, -1)))

    fun due(now: Long = System.currentTimeMillis()): Boolean =
        now >= payday(now) && p.getString("collected", "") != reportMonth(now)

    fun collect(now: Long = System.currentTimeMillis()) {
        p.edit().putString("collected", reportMonth(now)).commit()
    }

    fun shouldNotify(now: Long = System.currentTimeMillis()): Boolean {
        if (!due(now)) return false
        val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        if (hour < 7) return false
        val today = dayStart(now)
        if (p.getLong("notified", 0) == today) return false
        p.edit().putLong("notified", today).commit()
        return true
    }

    fun previousMonth(now: Long = System.currentTimeMillis()): Double {
        val from = monthStart(now, -1)
        val to = monthStart(now, 0)
        return deposits(now).filterKeys { it in from until to }.values.sum()
    }

    fun currentMonth(now: Long = System.currentTimeMillis()): Double {
        val from = monthStart(now, 0)
        return deposits(now).filterKeys { it >= from }.values.sum()
    }

    companion object {
        const val BASE = 5.0
        const val BONUS = 0.5
        const val CAP = 5.0
        val PORN = setOf("treść", "strona z listy", "wpisany tekst", "wyszukiwanie", "OnlyFans", "treść (gra)",
            "treść (sklep)", "treść (kanał z wyjątkiem)")
        val SOFT = setOf("ASMR", "ASMR (otwarty film)", "ASMR (wyszukiwanie)", "limit rolek", "zablokowany kanał",
            "przepustka użyta", "próba wyłączenia")
    }
}
