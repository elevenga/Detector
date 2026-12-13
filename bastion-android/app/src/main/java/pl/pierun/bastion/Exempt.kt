package pl.pierun.bastion

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri

class Exempt(private val ctx: Context) {
    private val p = ctx.getSharedPreferences("exempt", Context.MODE_PRIVATE)
    private val pm = ctx.packageManager

    data class Entry(val pkg: String, val label: String, val auto: Boolean, val removed: Boolean, val activeAt: Long)

    private fun manual(): Map<String, Long> =
        p.all.filterKeys { it.startsWith("m:") }.mapKeys { it.key.removePrefix("m:") }.mapValues { (it.value as? Long) ?: Long.MAX_VALUE }

    private fun removed(): Set<String> = p.getStringSet("removed", emptySet()) ?: emptySet()

    private fun start(locked: Boolean) = System.currentTimeMillis() - if (locked) 0 else DELAY

    fun browsers(): Set<String> = pm.queryIntentActivities(
        Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com")), PackageManager.MATCH_ALL
    ).map { it.activityInfo.packageName }.toSet()

    private fun social(pkg: String) = GuardService.SOCIAL_AI.any { pkg.startsWith(it) }

    fun isGame(info: ApplicationInfo): Boolean = info.category == ApplicationInfo.CATEGORY_GAME

    fun activeAt(pkg: String, browsers: Set<String>): Long? {
        if (pkg in browsers || pkg == ctx.packageName || social(pkg)) return null
        val m = manual()[pkg]
        if (pkg in removed()) return null
        val info = try {
            pm.getPackageInfo(pkg, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            return null
        }
        val app = info.applicationInfo ?: return null
        val auto = if (isGame(app)) info.firstInstallTime + DELAY else null
        val man = m?.let { it + DELAY }
        return listOfNotNull(auto, man).minOrNull()
    }

    fun add(pkg: String, locked: Boolean) {
        p.edit().putLong("m:$pkg", start(locked)).putStringSet("removed", removed() - pkg).commit()
    }

    fun remove(pkg: String) {
        p.edit().remove("m:$pkg").putStringSet("removed", removed() + pkg).commit()
    }

    fun entries(): List<Entry> {
        val br = browsers()
        val man = manual().keys
        val games = pm.getInstalledApplications(0).filter { isGame(it) && pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { it.packageName }
        val all = (games + man + removed()).toSet() - br - games.filter { social(it) }.toSet()
        return all.mapNotNull { pkg ->
            val label = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (e: PackageManager.NameNotFoundException) {
                return@mapNotNull null
            }
            Entry(pkg, label, pkg in games, pkg in removed(), activeAt(pkg, br) ?: Long.MAX_VALUE)
        }.sortedBy { it.label.lowercase() }
    }

    fun candidates(): List<Pair<String, String>> {
        val br = browsers()
        val taken = entries().filter { !it.removed }.map { it.pkg }.toSet()
        return pm.getInstalledApplications(0)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .filter { it.packageName !in br && it.packageName !in taken && it.packageName != ctx.packageName && !social(it.packageName) }
            .map { it.packageName to pm.getApplicationLabel(it).toString() }
            .sortedBy { it.second.lowercase() }
    }

    companion object {
        const val DELAY = 24 * 3_600_000L
    }
}
