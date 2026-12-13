package pl.pierun.bastion

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class GuardService : AccessibilityService() {
    private lateinit var scorer: Scorer
    private lateinit var domains: DomainList
    private lateinit var lock: Lock
    private lateinit var stats: Stats
    private lateinit var exempt: Exempt
    private lateinit var channels: Channels
    private var activeChannels = emptyList<String>()
    private val exemptAt = HashMap<String, Long>()
    private val safePkg = HashMap<String, Boolean>()
    private val claudePkg = HashMap<String, Boolean>()
    private var onClaude = false
    private var editing = false
    private val handler = Handler(Looper.getMainLooper())
    private val monitored = HashMap<String, Boolean>()
    private var browsers = emptySet<String>()
    private var lastScan = 0L
    private var lastBlock = 0L
    private var ready = false

    private val ticker = object : Runnable {
        override fun run() {
            lock.tick()
            exemptAt.clear()
            activeChannels = channels.activeKeys()
            monitored.clear()
            handler.postDelayed(this, 60_000)
        }
    }

    override fun onServiceConnected() {
        lock = Lock(this)
        stats = Stats(this)
        exempt = Exempt(this)
        channels = Channels(this)
        activeChannels = channels.activeKeys()
        scorer = Scorer(assets.open("keywords.json").bufferedReader().readText())
        domains = DomainList(assets.open("domains.txt"))
        browsers = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com")), PackageManager.MATCH_ALL
        ).map { it.activityInfo.packageName }.toSet()
        ready = true
        handler.post(ticker)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (!ready || !lock.locked) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName || pkg.startsWith("com.anthropic.")) return
        val now = SystemClock.uptimeMillis()
        if (now - lastBlock < 2000) return
        if (pkg in PROTECTED) {
            if (now - lastScan < 400) return
            lastScan = now
            val n = Scorer.normalize(collect())
            if (" bastion " in n && scorer.hasAction(n)) {
                lastBlock = now
                performGlobalAction(GLOBAL_ACTION_BACK)
                performGlobalAction(GLOBAL_ACTION_HOME)
                stats.add("Ustawienia", "próba wyłączenia")
            }
            return
        }
        if (!isMonitored(pkg)) return
        if (claudePkg[pkg] == true && e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) return
        if (isExempt(pkg)) {
            if (now - lastScan < 1500) return
            lastScan = now
            val text = if (e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) e.text.joinToString(" ") else collect()
            if (scorer.strongOnly(text) || domains.findInText(text)) block(pkg, "treść (gra)")
            return
        }
        if (e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED && safePkg[pkg] != true) {
            val typed = e.text.joinToString(" ")
            if (scorer.check(typed) || domains.findInText(typed)) {
                block(pkg, "wpisany tekst")
                return
            }
            if (scorer.asmr(typed)) {
                block(pkg, "ASMR")
                return
            }
        }
        if (now - lastScan < 1000) return
        lastScan = now
        val text = collect()
        claudePkg[pkg] = onClaude
        if (onClaude) return
        safePkg[pkg] = scorer.safeContext(text)
        if (pkg.startsWith("com.google.android.youtube") && channelOnScreen(text)) {
            when {
                domains.findInText(text) -> block(pkg, "strona z listy")
                scorer.strongOnly(text) -> block(pkg, "treść (kanał z wyjątkiem)")
                !editing && scorer.asmr(text) -> block(pkg, "ASMR")
            }
            return
        }
        when {
            safePkg[pkg] != true && domains.findInText(text) -> block(pkg, "strona z listy")
            scorer.check(text) -> block(pkg, "treść")
            !editing && scorer.asmr(text) -> block(pkg, "ASMR")
        }
    }

    private fun channelOnScreen(text: String): Boolean {
        if (activeChannels.isEmpty()) return false
        val low = text.lowercase()
        if ("ograniczenie wiekowe" in low || "age-restricted" in low || "age restricted" in low) return false
        return text.lineSequence().any { line ->
            val k = Channels.key(line)
            k.isNotEmpty() && activeChannels.any { it == k || it == k.removePrefix("@") }
        }
    }

    private fun isExempt(pkg: String): Boolean {
        val at = exemptAt.getOrPut(pkg) { exempt.activeAt(pkg, browsers) ?: Long.MAX_VALUE }
        return System.currentTimeMillis() >= at
    }

    private fun isMonitored(pkg: String): Boolean = monitored.getOrPut(pkg) {
        if (pkg in browsers || SOCIAL_AI.any { pkg.startsWith(it) }) return@getOrPut true
        try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            (info.flags and ApplicationInfo.FLAG_SYSTEM) == 0
        } catch (ex: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun collect(): String {
        onClaude = false
        editing = false
        val root = rootInActiveWindow ?: return ""
        val sb = StringBuilder()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var n = 0
        while (stack.isNotEmpty() && n < 3000 && sb.length < 100_000) {
            val node = stack.removeLast()
            n++
            node.text?.let {
                sb.append(it).append('\n')
                val id = node.viewIdResourceName ?: ""
                if (URL_IDS.any { k -> id.contains(k) } && CLAUDE.containsMatchIn(it)) onClaude = true
            }
            if (node.isEditable && node.isFocused) editing = true
            node.contentDescription?.let { sb.append(it).append('\n') }
            for (i in 0 until node.childCount) node.getChild(i)?.let { stack.add(it) }
        }
        return sb.toString()
    }

    private fun block(pkg: String, kind: String) {
        lastBlock = SystemClock.uptimeMillis()
        performGlobalAction(GLOBAL_ACTION_BACK)
        startActivity(
            Intent(this, BlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (ex: PackageManager.NameNotFoundException) {
            pkg
        }
        stats.add(label, kind)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        val CLAUDE = Regex("^(https?://)?([a-z0-9-]+\\.)*(claude\\.ai|claude\\.com|anthropic\\.com)(/|$)", RegexOption.IGNORE_CASE)
        val URL_IDS = listOf("url", "location", "address", "omnibox")
        val PROTECTED = setOf(
            "com.android.settings",
            "com.samsung.accessibility",
            "com.samsung.android.lool",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.samsung.android.packageinstaller",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller"
        )
        val SOCIAL_AI = listOf(
            "com.facebook.", "com.instagram.", "com.twitter.android", "com.zhiliaoapp.musically",
            "com.ss.android.ugc", "com.reddit.", "com.tumblr", "com.pinterest", "com.snapchat.",
            "org.telegram.", "com.discord", "com.vkontakte.", "com.google.android.youtube",
            "com.openai.", "com.google.android.apps.bard", "com.microsoft.copilot",
            "ai.perplexity.", "ai.x.grok", "ai.character.", "com.deepseek.", "com.mistral."
        )
    }
}
