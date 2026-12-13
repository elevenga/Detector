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

    fun check(text: String): Boolean {
        if (text.isBlank()) return false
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
        val t = normalize(text)
        val strong = terms.count { it.w >= 4 && it.rx.containsMatchIn(t) }
        val neg = terms.any { it.w < 0 && it.rx.containsMatchIn(t) }
        return strong >= 2 && !neg
    }

    private fun asmrLine(n: String): Boolean {
        if (!asmrRx.containsMatchIn(n)) return false
        if (asmrFull || asmrTriggers.any { it.containsMatchIn(n) }) return true
        return asmrActions.any { it.containsMatchIn(n) } && asmrContext.any { it.containsMatchIn(n) }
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
        if (text.isBlank()) return false
        if (text.trim().length > 200 && safeContext(text)) return false
        val hits = text.lines().count { line ->
            val n = normalize(line)
            asmrLine(n) || titleTriggers.any { it.containsMatchIn(n) }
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

        fun compile(term: String): Regex {
            val prefix = term.endsWith("*")
            val n = normalize(term.trimEnd('*')).trim()
            if (nonAscii.containsMatchIn(n)) return Regex(Regex.escape(n))
            return Regex("(?<![a-z0-9])" + Regex.escape(n) + (if (prefix) "[a-z0-9]*" else "") + "(?![a-z0-9])")
        }
    }
}
