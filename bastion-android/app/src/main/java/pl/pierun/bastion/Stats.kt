package pl.pierun.bastion

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class Stats(ctx: Context) {
    private val file = File(ctx.filesDir, "events.tsv")

    @Synchronized
    fun add(source: String, kind: String) {
        file.appendText("${System.currentTimeMillis()}\t${source.replace('\t', ' ')}\t$kind\n")
    }

    private data class Ev(val t: Long, val source: String, val kind: String)

    fun events(): List<Pair<Long, String>> = if (file.exists()) file.readLines().mapNotNull {
        val p = it.split('\t')
        if (p.size == 3) p[0].toLongOrNull()?.let { t -> t to p[2] } else null
    } else emptyList()

    fun summary(): String {
        val ev = if (file.exists()) file.readLines().mapNotNull {
            val p = it.split('\t')
            if (p.size == 3) p[0].toLongOrNull()?.let { t -> Ev(t, p[1], p[2]) } else null
        } else emptyList()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val today = cal.timeInMillis
        val week = System.currentTimeMillis() - 7 * Lock.DAY
        val hours = ev.groupingBy {
            Calendar.getInstance().apply { timeInMillis = it.t }.get(Calendar.HOUR_OF_DAY)
        }.eachCount().entries.sortedByDescending { it.value }.take(3)
        val sources = ev.groupingBy { it.source }.eachCount().entries.sortedByDescending { it.value }.take(5)
        val kinds = ev.groupingBy { it.kind }.eachCount().entries.sortedByDescending { it.value }.take(5)
        val fmt = SimpleDateFormat("dd.MM HH:mm", Locale("pl"))
        val sb = StringBuilder()
        sb.append("Łącznie: ${ev.size}\n")
        sb.append("Dziś: ${ev.count { it.t >= today }}\n")
        sb.append("Ostatnie 7 dni: ${ev.count { it.t >= week }}\n")
        if (hours.isNotEmpty()) sb.append("Najczęstsze godziny: ${hours.joinToString { "${it.key}:00 (${it.value})" }}\n")
        if (sources.isNotEmpty()) sb.append("Aplikacje: ${sources.joinToString { "${it.key} (${it.value})" }}\n")
        if (kinds.isNotEmpty()) sb.append("Rodzaje: ${kinds.joinToString { "${it.key} (${it.value})" }}\n")
        if (ev.isNotEmpty()) {
            sb.append("\nOstatnie:\n")
            ev.takeLast(10).reversed().forEach { sb.append("${fmt.format(Date(it.t))}  ${it.source} / ${it.kind}\n") }
        }
        return sb.toString()
    }
}
