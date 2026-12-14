package pl.pierun.bastion

import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var lock: Lock
    private lateinit var stats: Stats
    private lateinit var exempt: Exempt
    private lateinit var channels: Channels
    private lateinit var passes: Passes
    private lateinit var box: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val refresher = object : Runnable {
        override fun run() {
            if (currentFocus !is EditText) render()
            handler.postDelayed(this, 30_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lock = Lock(this)
        stats = Stats(this)
        exempt = Exempt(this)
        channels = Channels(this)
        passes = Passes(this)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 60, 40, 60)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0D0F12"))
            addView(box)
        })
    }

    override fun onResume() {
        super.onResume()
        render()
        handler.postDelayed(refresher, 30_000)
    }

    override fun onPause() {
        handler.removeCallbacks(refresher)
        super.onPause()
    }

    private fun a11yOn(): Boolean {
        val list = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        return list.split(':').any { it.startsWith("$packageName/") }
    }

    private fun admin() = ComponentName(this, AdminReceiver::class.java)

    private fun adminOn() = (getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager).isAdminActive(admin())

    private fun label(t: String, size: Float = 16f, color: String = "#D8DDE3") = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(Color.parseColor(color))
        setPadding(0, 12, 0, 12)
    }

    private fun button(t: String, action: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        setOnClickListener { action() }
    }

    private fun field(hint: String, number: Boolean) = EditText(this).apply {
        this.hint = hint
        setTextColor(Color.WHITE)
        setHintTextColor(Color.GRAY)
        inputType = if (number) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }

    private fun space() = View(this).apply { minimumHeight = 40 }

    private fun fmt(ms: Long): String {
        val m = ms / 60_000
        return "${m / 1440} dni ${m % 1440 / 60} h ${m % 60} min"
    }

    private fun render() {
        lock.tick()
        box.removeAllViews()
        box.addView(label("Bastion", 30f, "#5FD38D"))

        val a11y = a11yOn()
        val adm = adminOn()
        box.addView(label((if (a11y) "✔" else "✘") + " Usługa ułatwień dostępu"))
        if (!a11y) box.addView(button("Włącz usługę ułatwień dostępu") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        box.addView(label((if (adm) "✔" else "✘") + " Ochrona przed odinstalowaniem"))
        if (!adm) box.addView(button("Włącz administratora urządzenia") {
            startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin())
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Utrudnia odinstalowanie Bastionu."))
        })
        box.addView(space())

        if (lock.locked) {
            box.addView(label("Blokada włączona", 22f, "#5FD38D"))
            if (lock.requested) {
                box.addView(label("Odliczanie do wyłączenia: zostało ${fmt(lock.leftMs())}"))
                box.addView(button("Anuluj odliczanie") { lock.cancel(); render() })
            } else {
                box.addView(label("Wyłączenie wymaga ${lock.days} dni odliczania."))
                box.addView(button("Rozpocznij odliczanie do wyłączenia") { lock.request(); render() })
            }
            box.addView(space())
            val code = field("Kod awaryjny", false)
            box.addView(code)
            box.addView(button("Użyj kodu") {
                if (lock.tryCode(code.text.toString())) {
                    stats.add("Bastion", "użyto kodu")
                    render()
                } else {
                    Toast.makeText(this, "Zły kod", Toast.LENGTH_SHORT).show()
                }
            })
        } else {
            box.addView(label("Blokada wyłączona", 22f, "#E0A95F"))
            val days = field("Dni odliczania (min. ${Lock.MIN_DAYS})", true)
            days.setText(maxOf(lock.days, Lock.MIN_DAYS).toString())
            box.addView(days)
            box.addView(button("Włącz blokadę") {
                val d = days.text.toString().toIntOrNull() ?: Lock.MIN_DAYS
                when {
                    !a11yOn() -> Toast.makeText(this, "Najpierw włącz usługę ułatwień dostępu", Toast.LENGTH_LONG).show()
                    !adminOn() -> Toast.makeText(this, "Najpierw włącz administratora urządzenia", Toast.LENGTH_LONG).show()
                    d < Lock.MIN_DAYS -> Toast.makeText(this, "Minimum ${Lock.MIN_DAYS} dni", Toast.LENGTH_SHORT).show()
                    else -> { lock.lock(d); passes.start(); Relax(this).start(); render() }
                }
            })
        }
        box.addView(space())
        box.addView(label("Przepustki", 20f, "#5FD38D"))
        box.addView(label("Porno jest zablokowane zawsze. Przepustka otwiera na 30 minut lżejsze kategorie: ASMR, soft porno i ryzykowny Twitch. Włącza się po 5 minutach odczekania, a limit przepustek z czasem spada do zera.", 14f, "#8A939D"))
        if (lock.locked) {
            val ps = passes.state()
            val fmtT = java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale("pl"))
            val t = System.currentTimeMillis()
            when {
                ps.phase == null -> box.addView(label("Przepustki zakończone – wszystko zablokowane na stałe."))
                t < ps.activeUntil -> box.addView(label("Przepustka aktywna do ${fmtT.format(java.util.Date(ps.activeUntil))}", 16f, "#E0A95F"))
                ps.pendingAt > 0 -> {
                    val sLeft = maxOf(Passes.WAIT - passes.waited(), 0) / 1000
                    box.addView(label("Odliczanie wstrzymane – zostało ${sLeft / 60}:${String.format("%02d", sLeft % 60)}. Czas płynie tylko wtedy, gdy ekran licznika jest otwarty."))
                    box.addView(button("Wróć do licznika") { startActivity(Intent(this, WaitActivity::class.java)) })
                    box.addView(button("Rezygnuję (przepustka nie przepada)") {
                        passes.cancel()
                        stats.add("Bastion", "rezygnacja z przepustki")
                        render()
                    })
                }
                else -> {
                    val renewText = if (ps.left < ps.phase.allowed) " Najbliższa przepustka odnowi się ${fmtT.format(java.util.Date(ps.nextPeriod))}." else ""
                    box.addView(label("Obecny limit: ${ps.phase.label} (liczony w ruchomym oknie czasu). Dostępne przepustki: ${ps.left}.$renewText"))
                    if (ps.left > 0) box.addView(button("Poproś o przepustkę") {
                        if (passes.request()) {
                            stats.add("Bastion", "prośba o przepustkę")
                            startActivity(Intent(this, WaitActivity::class.java))
                        }
                        render()
                    })
                }
            }
        } else {
            box.addView(label("Przepustki działają tylko przy włączonej blokadzie. Harmonogram liczony jest od jej włączenia."))
        }

        box.addView(space())
        box.addView(label("Skarbonka", 20f, "#5FD38D"))
        val rw = Rewards(this)
        val loc = java.util.Locale("pl")
        box.addView(label(String.format(loc, "Uzbierane w poprzednim miesiącu: %.2f zł", rw.previousMonth()), 20f, "#E0A95F"))
        box.addView(label(String.format(loc, "W tym miesiącu do tej pory: %.2f zł", rw.currentMonth()), 16f))
        box.addView(label("Za każdy dzień bez porno wpada kwota, która rośnie, im dłużej się trzymasz. Słabszy dzień (ASMR, przepustka) to połowa kwoty. Kwotę z poprzedniego miesiąca przepisz do budżetu przy wypłacie.", 14f, "#8A939D"))
        box.addView(button("Kopiuj spis za poprzedni miesiąc") {
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Bastion", rw.report()))
            rw.collect()
            ReportNotice.hide(this)
            Toast.makeText(this, "Skopiowano spis", Toast.LENGTH_SHORT).show()
        })

        box.addView(space())
        box.addView(label("Zablokowane kanały i profile", 20f, "#5FD38D"))
        box.addView(label("Nazwy z tej listy są zakrywane w wynikach i blokowane po otwarciu. Profile z dopiskami typu OnlyFans, Fansly czy 🔞 są blokowane automatycznie. Dodanie działa od razu, a usunięcie jest możliwe tylko przy wyłączonej blokadzie.", 14f, "#8A939D"))
        val bl = BlockList(this)
        bl.names().forEach { name ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(label(name, 15f).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (!lock.locked) row.addView(button("Usuń") { bl.remove(name); render() })
            box.addView(row)
        }
        val blField = field("Nazwa kanału lub profilu", false)
        box.addView(blField)
        box.addView(button("Zablokuj") {
            bl.add(blField.text.toString())
            render()
        })

        box.addView(space())
        box.addView(label("Rolki", 20f, "#5FD38D"))
        val usage = Usage(this)
        val reelsMin = usage.today() / 60_000
        val reelsInfo = if (usage.exceeded()) " Limit wykorzystany – minuty zaczną wracać od ${java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale("pl")).format(java.util.Date(usage.nextFree()))}." else ""
        box.addView(label("W ostatnich 24 h: $reelsMin z ${Usage.LIMIT / 60_000} min (TikTok, Shorts, rolki na Instagramie). Każda minuta wraca dobę po obejrzeniu.$reelsInfo", 15f))

        box.addView(space())
        box.addView(label("Wyjątki dla gier", 20f, "#5FD38D"))
        box.addView(label("W grach z wyjątkiem sprawdzane są tylko mocne słowa. Nowy wyjątek zaczyna działać po 24 h.", 14f, "#8A939D"))
        val now = System.currentTimeMillis()
        exempt.entries().forEach { en ->
            val status = when {
                en.removed -> "usunięty"
                en.activeAt <= now -> "aktywny"
                en.activeAt == Long.MAX_VALUE -> "—"
                else -> "za ${(en.activeAt - now + 3_599_999) / 3_600_000} h"
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(label("${en.label}${if (en.auto) " (gra)" else ""}\n$status", 15f).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(button(if (en.removed) "Przywróć" else "Usuń") {
                if (en.removed) exempt.add(en.pkg, lock.locked) else exempt.remove(en.pkg)
                render()
            })
            box.addView(row)
        }
        box.addView(button("Dodaj aplikację do wyjątków") {
            val list = exempt.candidates()
            AlertDialog.Builder(this)
                .setTitle("Wybierz aplikację")
                .setItems(list.map { it.second }.toTypedArray()) { _, i ->
                    exempt.add(list[i].first, lock.locked)
                    render()
                }
                .setNegativeButton("Anuluj", null)
                .show()
        })

        box.addView(space())
        box.addView(label("Wyjątki dla kanałów YouTube", 20f, "#5FD38D"))
        box.addView(label("Wpisz nazwę kanału dokładnie tak, jak wyświetla się pod filmem. Wyjątek zaczyna działać po 24 h. ASMR, soft porno i mocne słowa nadal są blokowane.", 14f, "#8A939D"))
        channels.entries().forEach { ch ->
            val status = if (ch.activeAt <= now) "aktywny" else "za ${(ch.activeAt - now + 3_599_999) / 3_600_000} h"
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(label("${ch.name}\n$status", 15f).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(button("Usuń") { channels.remove(ch.name); render() })
            box.addView(row)
        }
        val chField = field("Nazwa kanału", false)
        box.addView(chField)
        box.addView(button("Dodaj kanał") {
            channels.add(chField.text.toString(), lock.locked)
            render()
        })

        box.addView(space())
        box.addView(label("Statystyki prób", 20f, "#5FD38D"))
        box.addView(label(stats.summary(), 15f))
    }
}
