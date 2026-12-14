package pl.pierun.bastion

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Rect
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
    private lateinit var passes: Passes
    private lateinit var usage: Usage
    private lateinit var blockList: BlockList
    private lateinit var relax: Relax
    private lateinit var rewards: Rewards
    private val reelsPkg = HashMap<String, Boolean>()
    private var onReels = false
    private var lastReelTick = 0L
    private var lastReelPkg = ""
    private var activeChannels = emptyList<String>()
    private val exemptAt = HashMap<String, Long>()
    private val safePkg = HashMap<String, Boolean>()
    private val claudePkg = HashMap<String, Boolean>()
    private var onClaude = false
    private var editing = false
    private var onShop = false
    private var urlText = ""
    private val shopPkg = HashMap<String, Boolean>()
    private lateinit var overlay: Overlay
    private var lastOverlay = 0L
    private var overlayShown = false

    private class Item(val node: Rect, val cover: Rect, val flagged: Boolean, val text: String, val url: Boolean, val hard: Boolean, val clickable: Boolean)
    private val handler = Handler(Looper.getMainLooper())
    private val monitored = HashMap<String, Boolean>()
    private var browsers = emptySet<String>()
    private var lastScan = 0L
    private var lastText = ""
    private var fgPkg = ""
    private var lastCovered = 0L
    private var lastBlock = 0L
    private var ready = false

    private val ticker = object : Runnable {
        override fun run() {
            lock.tick()
            blockList.reload()
            relax.update()
            applyLevels()
            trackUsage()
            exemptAt.clear()
            activeChannels = channels.activeKeys()
            monitored.clear()
            val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (nm.areNotificationsEnabled() && rewards.shouldNotify()) ReportNotice.show(this@GuardService)
            handler.postDelayed(this, 60_000)
        }
    }

    override fun onServiceConnected() {
        lock = Lock(this)
        stats = Stats(this)
        exempt = Exempt(this)
        channels = Channels(this)
        activeChannels = channels.activeKeys()
        passes = Passes(this)
        usage = Usage(this)
        blockList = BlockList(this)
        relax = Relax(this)
        relax.update()
        rewards = Rewards(this)
        overlay = Overlay(this)
        scorer = Scorer(assets.open("keywords.json").bufferedReader().readText())
        applyLevels()
        domains = DomainList(assets.open("domains.txt"))
        browsers = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com")), PackageManager.MATCH_ALL
        ).map { it.activityInfo.packageName }.toSet()
        ready = true
        handler.post(ticker)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (!ready) return
        if (!lock.locked) {
            hideOverlay()
            return
        }
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) fgPkg = pkg
        scorer.relaxed = passes.active()
        if (trackReels(pkg)) return
        if (pkg.startsWith("com.anthropic.") || !overlayPkg(pkg)) {
            if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) hideOverlay()
            if (pkg.startsWith("com.anthropic.")) return
        }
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
        val active = try { rootInActiveWindow?.packageName?.toString() } catch (ex: Exception) { null }
        if (active != null && active.startsWith("com.anthropic.")) return
        if (claudePkg[pkg] == true && e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) return
        if (isExempt(pkg)) {
            if (now - lastScan < 1500) return
            lastScan = now
            val text = if (e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) e.text.joinToString(" ") else collect()
            if (scorer.strongOnly(text) || domains.findInText(text)) block(pkg, if (scorer.isShopApp(pkg)) "treść (sklep)" else "treść (gra)")
            return
        }
        if (e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED && pkg in browsers) return
        if (e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED && safePkg[pkg] != true) {
            val typed = e.text.joinToString(" ")
            val bad = if (shopPkg[pkg] == true) scorer.strongOnly(typed) else scorer.check(typed)
            if (bad || domains.findInText(typed)) {
                block(pkg, "wpisany tekst")
                return
            }
            if (overlayPkg(pkg) && shopPkg[pkg] != true && scorer.asmr(typed)) {
                block(pkg, "ASMR (wyszukiwanie)", text = typed)
                return
            }
        }
        if (overlayPkg(pkg) && now - lastOverlay >= 300) {
            lastOverlay = now
            if (updateOverlay(pkg)) return
        }
        if (now - lastScan < 1000) return
        lastScan = now
        val text = collect()
        if (pkg == "com.discord" && "Treść z blokady (Bastion)" in text && System.currentTimeMillis() - lastCovered > 600_000) {
            lastCovered = System.currentTimeMillis()
            stats.add("Discord", "Discord (zakryte)")
        }
        if (!pkg.startsWith("com.google.android.youtube")) reelsPkg[pkg] = onReels
        claudePkg[pkg] = onClaude
        if (onClaude) return
        if (pkg in browsers) {
            if (editing) {
                hideOverlay()
                return
            }
            val q = queryOf(urlText)
            if (q != null && scorer.check(q)) {
                block(pkg, "wyszukiwanie")
                return
            }
            if (q != null && !onShop && scorer.asmr(q)) {
                block(pkg, "ASMR (wyszukiwanie)", text = q)
                return
            }
        }
        shopPkg[pkg] = onShop
        if (onShop) {
            hideOverlay()
            if (scorer.strongOnly(text) || domains.findInText(text)) block(pkg, "treść (sklep)")
            return
        }
        safePkg[pkg] = scorer.safeContext(text)
        if (pkg.startsWith("com.google.android.youtube") && channelOnScreen(text)) {
            when {
                domains.findInText(text) -> block(pkg, "strona z listy")
                scorer.strongOnly(text) -> block(pkg, "treść (kanał z wyjątkiem)")
            }
            return
        }
        when {
            !overlayPkg(pkg) && scorer.onlyFans(text) -> block(pkg, "OnlyFans")
            !overlayPkg(pkg) && blockList.match(text) -> block(pkg, "zablokowany kanał")
            safePkg[pkg] != true && domains.findInText(text) -> block(pkg, "strona z listy")
            scorer.check(text) -> block(pkg, "treść")
        }
    }

    private fun queryOf(url: String): String? {
        val u = url.trim()
        if (u.isEmpty()) return null
        if (!u.contains('.') && !u.contains('/')) return u
        val query = u.substringAfter('?', "")
        if (query.isEmpty()) return null
        for (part in query.split('&')) {
            val k = part.substringBefore('=')
            if (k in QUERY_KEYS) {
                return try {
                    java.net.URLDecoder.decode(part.substringAfter('=', ""), "UTF-8")
                } catch (e: Exception) {
                    part.substringAfter('=', "")
                }
            }
        }
        return null
    }

    private fun trackReels(pkg: String): Boolean {
        val reelsLevel = relax.level("reels")
        if (reelsLevel >= 2) return false
        val now = SystemClock.uptimeMillis()
        val inReels = SHORT_APPS.any { pkg.startsWith(it) } || reelsPkg[pkg] == true
        if (!inReels) {
            if (pkg != lastReelPkg) lastReelTick = 0
            return false
        }
        if (lastReelTick > 0 && pkg == lastReelPkg && now - lastReelTick < 5000) usage.add(now - lastReelTick)
        lastReelTick = now
        lastReelPkg = pkg
        if (usage.today() >= Usage.LIMIT * (reelsLevel + 1) && now - lastBlock > 2000) {
            reelsPkg[pkg] = false
            block(pkg, "limit rolek", "Limit rolek na dobę został wykorzystany. Minuty wracają stopniowo, 24 h po obejrzeniu.")
            return true
        }
        return false
    }

    private fun overlayPkg(pkg: String) = pkg in browsers || pkg.startsWith("com.google.android.youtube") || pkg.startsWith("tv.twitch")

    private fun hideOverlay() {
        if (overlayShown && ::overlay.isInitialized) overlay.hide()
        overlayShown = false
    }

    private fun clickableParent(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo = n
        for (i in 0 until 6) {
            if (cur.isClickable) return cur
            cur = cur.parent ?: return null
        }
        return null
    }

    private fun updateOverlay(pkg: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val screenH = resources.displayMetrics.heightPixels
        val items = ArrayList<Item>()
        var player: Rect? = null
        var reel = false
        var watchUrl = false
        var skip = false
        var typing = false
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var n = 0
        while (stack.isNotEmpty() && n < 3000) {
            val node = stack.removeLast()
            n++
            val id = node.viewIdResourceName ?: ""
            if (node.isEditable && node.isFocused) typing = true
            if (id.contains("reel_player") || id.contains("reel_watch")) reel = true
            if (id.contains("watch_player") || id.contains("watch_while")) {
                val r = Rect()
                node.getBoundsInScreen(r)
                if (r.height() > screenH / 6 && r.top < screenH / 3 && (player == null || r.height() < player!!.height())) player = r
            }
            val t = (node.text ?: node.contentDescription)?.toString()
            if (!t.isNullOrBlank()) {
                val isUrl = URL_IDS.any { id.contains(it) }
                if (isUrl) {
                    if (CLAUDE.containsMatchIn(t) || scorer.isShopUrl(t)) skip = true
                    if (WATCH_URL.containsMatchIn(t)) watchUrl = true
                }
                val r = Rect()
                node.getBoundsInScreen(r)
                val short = t.take(300)
                val hard = !isUrl && (scorer.onlyFans(short) || blockList.match(short))
                val flagged = hard || (!isUrl && (scorer.asmr(short.take(200)) || scorer.twitch(short)))
                val cover = Rect()
                val parent = if (flagged) clickableParent(node) else null
                if (flagged) (parent ?: node).getBoundsInScreen(cover)
                if (!r.isEmpty) items.add(Item(r, cover, flagged, t, isUrl, hard, parent != null))
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { stack.add(it) }
        }
        if (pkg.startsWith("com.google.android.youtube")) reelsPkg[pkg] = reel
        if (skip || (typing && pkg in browsers)) {
            hideOverlay()
            return false
        }
        val flagged = items.filter { it.flagged }
        val p = player
        val current: Item? = when {
            p != null && !reel -> items.filter { !it.url && it.node.top >= p.bottom - 10 && it.text.trim().length >= 4 }
                .minByOrNull { it.node.top }
            watchUrl -> items.filter { !it.url && it.node.top > screenH * 0.15 && it.text.trim().length >= 10 }
                .minByOrNull { it.node.top }
            else -> null
        }
        val hardItem = flagged.firstOrNull { it.hard && !it.clickable }
        if (hardItem != null) {
            hideOverlay()
            block(pkg, if (scorer.onlyFans(hardItem.text)) "OnlyFans" else "zablokowany kanał")
            return true
        }
        if ((reel && pkg.startsWith("com.google.android.youtube") && flagged.isNotEmpty()) || current?.flagged == true) {
            hideOverlay()
            block(pkg, "ASMR (otwarty film)", text = current?.text ?: flagged.firstOrNull()?.text ?: "")
            return true
        }
        val rects = flagged.map { it.cover }.filter { !it.isEmpty && it.bottom > 0 && it.top < screenH }.distinct().take(12)
        if (rects.isEmpty()) {
            hideOverlay()
        } else {
            overlay.show(rects)
            overlayShown = true
        }
        return false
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
        if (scorer.isShopApp(pkg)) return true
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
        onReels = false
        onShop = false
        urlText = ""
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
                if (URL_IDS.any { k -> id.contains(k) }) {
                    if (urlText.isEmpty()) urlText = it.toString()
                    if (CLAUDE.containsMatchIn(it)) onClaude = true
                    if (scorer.isShopUrl(it)) onShop = true
                }
            }
            if (node.isEditable && node.isFocused) editing = true
            val vid = node.viewIdResourceName ?: ""
            if (REEL_IDS.any { vid.contains(it) }) onReels = true
            node.contentDescription?.let { sb.append(it).append('\n') }
            for (i in 0 until node.childCount) node.getChild(i)?.let { stack.add(it) }
        }
        lastText = sb.toString()
        return lastText
    }

    private fun applyLevels() {
        scorer.titlesLevel = relax.level("titles")
        scorer.streamsLevel = relax.level("streams")
        scorer.mildLevel = relax.level("mild")
    }

    private fun trackUsage() {
        val pm = getSystemService(POWER_SERVICE) as android.os.PowerManager
        if (!pm.isInteractive || fgPkg.isEmpty()) return
        val cats = mutableSetOf<String>()
        val host = if (fgPkg in browsers) urlText.lowercase().substringAfter("://").substringBefore("/") else ""
        when {
            fgPkg.startsWith("tv.twitch") || host.endsWith("twitch.tv") -> cats.add("streams")
            fgPkg.startsWith("com.google.android.youtube") || host.endsWith("youtube.com") -> {
                cats.add("titles"); cats.add("mild")
                if (reelsPkg[fgPkg] == true) cats.add("reels")
            }
            SHORT_APPS.any { fgPkg.startsWith(it) } || host.endsWith("tiktok.com") -> { cats.add("titles"); cats.add("reels") }
            fgPkg.startsWith("com.instagram") || host.endsWith("instagram.com") -> {
                cats.add("titles")
                if (reelsPkg[fgPkg] == true) cats.add("reels")
            }
        }
        relax.addUsage(cats)
    }

    private fun block(pkg: String, kind: String, msg: String? = null, text: String = lastText) {
        hideOverlay()
        lastBlock = SystemClock.uptimeMillis()
        performGlobalAction(GLOBAL_ACTION_BACK)
        startActivity(
            Intent(this, BlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .apply { if (msg != null) putExtra("msg", msg) }
        )
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (ex: PackageManager.NameNotFoundException) {
            pkg
        }
        val (cat, w) = if (kind in Rewards.PORN) "heavy" to 1.0 else scorer.explain(kind, text)
        stats.add(label, kind, cat, w)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::overlay.isInitialized) overlay.destroy()
        super.onDestroy()
    }

    companion object {
        val CLAUDE = Regex("^(https?://)?([a-z0-9-]+\\.)*(claude\\.ai|claude\\.com|anthropic\\.com)(/|$)", RegexOption.IGNORE_CASE)
        val WATCH_URL = Regex("(youtube\\.com/(watch|shorts/)|youtu\\.be/)", RegexOption.IGNORE_CASE)
        val SHORT_APPS = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc", "video.like", "com.kwai", "com.triller", "in.mohalla")
        val REEL_IDS = listOf("clips_viewer", "clips_tab", "reel_player", "reel_watch")
        val QUERY_KEYS = setOf("q", "query", "search_query", "p", "text", "k", "s", "search")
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
