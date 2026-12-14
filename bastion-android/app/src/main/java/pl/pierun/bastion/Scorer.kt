package pl.pierun.bastion

import org.json.JSONObject
import java.text.Normalizer

class Scorer(json: String) {
    private class Term(val rx: Regex, val w: Int)

    private val terms = mutableListOf<Term>()
    private val actions = mutableListOf<Regex>()
    private val asmrTriggers = mutableListOf<Regex>()
    private val titleTriggers = mutableListOf<Regex>()
    private val asmrActions = mutableListOf<Regex>()
    private val asmrContext = mutableListOf<Regex>()
    private val safe = mutableListOf<Regex>()
    private val shopDomains = mutableListOf<String>()
    private val sites = mutableListOf<Regex>()
    private val twitchRisky = mutableListOf<Regex>()
    private val twitchCategories = mutableListOf<Regex>()
    private val twitchViewers = mutableListOf<Regex>()
    private val ofSignals = mutableListOf<Regex>()
    var relaxed = false
    var titlesLevel = 0
    var streamsLevel = 0
    var mildLevel = 0
    private val titleBroad = mutableListOf<Regex>()
    private val twitchCore = mutableListOf<Regex>()
    private val broadPatterns by lazy { titleBroad.map { it.pattern }.toSet() }
    private val shopApps = mutableListOf<String>()
    private val asmrRx = compile("asmr")
    private val asmrFull: Boolean

    init {
        val o = JSONObject(json)
        val weights = mapOf("strong" to 4, "medium" to 2, "weak" to 1, "negative" to -6)
        for ((group, w) in weights) {
            val a = o.optJSONArray(group) ?: continue
            for (i in 0 until a.length()) terms.add(Term(compile(a.getString(i)), w))
        }
        val aw = o.optJSONArray("action_words")
        if (aw != null) for (i in 0 until aw.length()) actions.add(compile(aw.getString(i)))
        val at = o.optJSONArray("asmr_triggers")
        if (at != null) for (i in 0 until at.length()) asmrTriggers.add(compile(at.getString(i)))
        asmrFull = true
        val tt = o.optJSONArray("title_triggers")
        if (tt != null) for (i in 0 until tt.length()) titleTriggers.add(compile(tt.getString(i)))
        val ac = o.optJSONArray("asmr_actions")
        if (ac != null) for (i in 0 until ac.length()) asmrActions.add(compile(ac.getString(i)))
        for ((key, list) in listOf("twitch_categories" to twitchCategories, "twitch_viewers" to twitchViewers, "of_signals" to ofSignals,
                "title_broad" to titleBroad, "twitch_core" to twitchCore)) {
            val a = o.optJSONArray(key) ?: continue
            for (i in 0 until a.length()) list.add(compile(a.getString(i)))
        }
        val tw = o.optJSONArray("twitch_risky")
        if (tw != null) for (i in 0 until tw.length()) twitchRisky.add(compile(tw.getString(i)))
        val st = o.optJSONArray("sites")
        if (st != null) for (i in 0 until st.length()) sites.add(compileSite(st.getString(i)))
        val sd = o.optJSONArray("shop_domains")
        if (sd != null) for (i in 0 until sd.length()) shopDomains.add(sd.getString(i).lowercase())
        val sa = o.optJSONArray("shop_apps")
        if (sa != null) for (i in 0 until sa.length()) shopApps.add(sa.getString(i))
        val sf = o.optJSONArray("context_safe")
        if (sf != null) for (i in 0 until sf.length()) safe.add(compile(sf.getString(i)))
        val cx = o.optJSONArray("asmr_context")
        if (cx != null) for (i in 0 until cx.length()) asmrContext.add(compile(cx.getString(i)))
    }

    private fun score(text: String, leet: Boolean): IntArray {
        val t = normalize(text, leet)
        var total = 0
        var distinct = 0
        var strong = 0
        var neg = 0
        for (term in terms) {
            val c = term.rx.findAll(t).count()
            if (c == 0) continue
            if (term.w < 0) {
                total += term.w
                neg = 1
            } else {
                total += term.w * minOf(c, 3)
                distinct++
                if (term.w >= 4) strong = 1
            }
        }
        return intArrayOf(total, distinct, strong, neg)
    }

    fun twitch(text: String): Boolean {
        if (relaxed || streamsLevel >= 2) return false
        val n = normalize(text)
        if (streamsLevel >= 1) return twitchCore.any { it.containsMatchIn(n) }
        if (twitchRisky.any { it.containsMatchIn(n) }) return true
        return twitchViewers.any { it.containsMatchIn(n) } && twitchCategories.any { it.containsMatchIn(n) }
    }

    fun onlyFans(text: String): Boolean {
        if (text.contains("\uD83D\uDD1E")) return true
        val n = normalize(text)
        return ofSignals.any { it.containsMatchIn(n) }
    }

    fun site(text: String): Boolean {
        val n = normalize(text)
        return sites.any { it.containsMatchIn(n) }
    }

    fun check(text: String): Boolean {
        if (text.isBlank()) return false
        if (site(text) && !(text.trim().length > 200 && safeContext(text))) return true
        if (text.trim().length <= 200) {
            for (leet in listOf(false, true)) {
                val s = score(text, leet)
                if ((s[2] == 1 && s[3] == 0) || s[0] >= 4) return true
            }
            return false
        }
        if (safeContext(text)) return false
        val s = score(text, false)
        return s[0] >= 12 && s[1] >= 3
    }

    fun strongOnly(text: String): Boolean {
        if (site(text)) return true
        val t = normalize(text)
        val strong = terms.count { it.w >= 4 && it.rx.containsMatchIn(t) }
        val neg = terms.any { it.w < 0 && it.rx.containsMatchIn(t) }
        return strong >= 2 && !neg
    }

    private fun titleHit(n: String): Boolean {
        if (titlesLevel >= 2) return false
        return titleTriggers.any { (titlesLevel == 0 || it.pattern !in broadPatterns) && it.containsMatchIn(n) }
    }

    private fun asmrLine(n: String): Boolean {
        if (!asmrRx.containsMatchIn(n)) return false
        if ((asmrFull && mildLevel == 0) || asmrTriggers.any { it.containsMatchIn(n) }) return true
        return asmrActions.any { it.containsMatchIn(n) } && asmrContext.any { it.containsMatchIn(n) }
    }

    fun explain(kind: String, text: String): Pair<String?, Double> {
        val n = normalize(text)
        if (kind == "limit rolek") return "reels" to 0.5
        if (!kind.startsWith("ASMR")) return null to 0.0
        if (asmrRx.containsMatchIn(n)) {
            if (asmrTriggers.any { it.containsMatchIn(n) }) return "mild" to 1.0
            if (asmrActions.any { it.containsMatchIn(n) } && asmrContext.any { it.containsMatchIn(n) }) return "mild" to 0.5
            return "mild" to 0.25
        }
        val hits = titleTriggers.filter { it.containsMatchIn(n) }
        if (hits.isEmpty()) {
            if (twitchCore.any { it.containsMatchIn(n) }) return "streams" to 1.0
            val tw = twitchRisky.count { it.containsMatchIn(n) }
            if (tw > 0) return "streams" to (if (tw >= 2) 1.0 else 0.5)
            if (twitchViewers.any { it.containsMatchIn(n) } && twitchCategories.any { it.containsMatchIn(n) }) return "streams" to 0.25
            return "titles" to 0.5
        }
        if (hits.size >= 2) return "titles" to 1.0
        return "titles" to (if (hits[0].pattern in broadPatterns) 0.25 else 0.5)
    }

    fun isShopApp(pkg: String): Boolean = shopApps.any { pkg.startsWith(it) }

    fun isShopUrl(text: CharSequence): Boolean {
        val host = text.toString().trim().lowercase().substringAfter("://").substringBefore("/").substringBefore("?").substringBefore(":")
        return host.isNotEmpty() && shopDomains.any { host == it || host.endsWith(".$it") }
    }

    fun safeContext(text: String): Boolean {
        val n = normalize(text)
        return safe.count { it.containsMatchIn(n) } >= 3
    }

    fun asmr(text: String): Boolean {
        if (relaxed || text.isBlank()) return false
        if (text.trim().length > 200 && safeContext(text)) return false
        val hits = text.lines().count { line ->
            val n = normalize(line)
            asmrLine(n) || titleHit(n)
        }
        return hits >= (if (text.trim().length <= 200) 1 else 2)
    }

    fun hasAction(normalized: String): Boolean = actions.any { it.containsMatchIn(normalized) }

    companion object {
        private val pl = mapOf('ą' to 'a', 'ć' to 'c', 'ę' to 'e', 'ł' to 'l', 'ń' to 'n', 'ó' to 'o', 'ś' to 's', 'ź' to 'z', 'ż' to 'z')
        private val leetMap = mapOf('0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't', '@' to 'a', '$' to 's')
        private val nonAlnum = Regex("[^a-z0-9\\u3040-\\u30ff\\u4e00-\\u9fff\\uac00-\\ud7af]+")
        private val nonAscii = Regex("[^\\x00-\\x7f]")

        fun normalize(text: String, leet: Boolean = false): String {
            val sb = StringBuilder(text.length + 2)
            for (c0 in Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase()) {
                var c = pl[c0] ?: c0
                if (leet) c = leetMap[c] ?: c
                sb.append(c)
            }
            return " " + nonAlnum.replace(sb, " ") + " "
        }

        private const val TLDS = "com|net|org|tv|xxx|pl|to|cc|su|io|me|co|de|fr|uk|ru|cz|nl|es|it|jp|us|eu|party|club|site|ws|is|ph|info|biz|vip|life|world|art|sex|porn|adult|love|gg|xyz|one|live|fun|top|red|cam|tube|video|online"

        fun compileSite(name: String): Regex =
            Regex("(?<![a-z0-9])" + Regex.escape(normalize(name).trim()) + " (?:" + TLDS + ")(?![a-z0-9])")

        fun compile(term: String): Regex {
            val prefix = term.endsWith("*")
            val n = normalize(term.trimEnd('*')).trim()
            if (nonAscii.containsMatchIn(n)) return Regex(Regex.escape(n))
            return Regex("(?<![a-z0-9])" + Regex.escape(n) + (if (prefix) "[a-z0-9]*" else "") + "(?![a-z0-9])")
        }
    }
}
