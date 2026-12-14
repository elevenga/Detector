package pl.pierun.bastion

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class WaitActivity : Activity() {
    private lateinit var passes: Passes
    private lateinit var stats: Stats
    private lateinit var clock: TextView
    private lateinit var message: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var last = 0L
    private var shownTier = -1
    private var shownAt = 0L

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            val done = passes.addWaited(now - last)
            last = now
            if (done) {
                stats.add("Bastion", "przepustka użyta")
                Toast.makeText(this@WaitActivity, "Przepustka aktywna przez 30 minut.", Toast.LENGTH_LONG).show()
                finish()
                return
            }
            update()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        passes = Passes(this)
        stats = Stats(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0D0F12"))
            setPadding(60, 60, 60, 60)
        }
        clock = TextView(this).apply {
            textSize = 64f
            setTextColor(Color.parseColor("#5FD38D"))
            gravity = Gravity.CENTER
        }
        message = TextView(this).apply {
            textSize = 20f
            setTextColor(Color.parseColor("#D8DDE3"))
            gravity = Gravity.CENTER
            setPadding(0, 48, 0, 48)
        }
        val info = TextView(this).apply {
            text = "Czas płynie tylko wtedy, gdy ten ekran jest otwarty."
            textSize = 13f
            setTextColor(Color.parseColor("#8A939D"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 32)
        }
        val quit = Button(this).apply {
            text = "Rezygnuję"
            isAllCaps = false
            setOnClickListener {
                passes.cancel()
                stats.add("Bastion", "rezygnacja z przepustki")
                Toast.makeText(this@WaitActivity, "Dobra decyzja.", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
        box.addView(clock)
        box.addView(message)
        box.addView(info)
        box.addView(quit)
        setContentView(box)
    }

    override fun onResume() {
        super.onResume()
        last = SystemClock.elapsedRealtime()
        update()
        handler.postDelayed(tick, 1000)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        passes.addWaited(SystemClock.elapsedRealtime() - last)
        last = SystemClock.elapsedRealtime()
        super.onPause()
    }

    private fun update() {
        val left = maxOf(Passes.WAIT - passes.waited(), 0)
        val s = left / 1000
        clock.text = String.format("%d:%02d", s / 60, s % 60)
        val elapsed = Passes.WAIT - left
        val tier = when {
            elapsed < 60_000 -> 0
            elapsed < 150_000 -> 1
            elapsed < 240_000 -> 2
            else -> 3
        }
        val now = SystemClock.elapsedRealtime()
        if (tier != shownTier || now - shownAt > 15_000) {
            shownTier = tier
            shownAt = now
            message.text = MESSAGES[tier].random()
        }
    }

    companion object {
        val MESSAGES = listOf(
            listOf(
                "Dokończyłeś to, co miałeś dziś zrobić?",
                "Piłeś dziś wodę?",
                "Zjadłeś dziś coś porządnego?",
                "Spójrz na zegarek. Może to po prostu zmęczenie?",
                "Czy to naprawdę ochota, czy nuda?",
                "Co robiłeś 5 minut temu?"
            ),
            listOf(
                "Pamiętasz, po co zainstalowałeś Bastion?",
                "Czy za 30 minut będziesz zadowolony z tej decyzji?",
                "Ta ochota minie – zwykle po kilkunastu minutach.",
                "Twój mózg szuka szybkiej nagrody. Możesz dać mu inną.",
                "Jak się czułeś ostatnim razem po takich 30 minutach?",
                "Nie musisz z tym walczyć. Wystarczy, że zrobisz coś innego."
            ),
            listOf(
                "Wstań i przejdź się, choćby na 10 minut.",
                "Weź zimny prysznic albo umyj twarz zimną wodą.",
                "Zrób 20 przysiadów. Serio, teraz.",
                "Odpal Gothica albo KCD na pół godziny.",
                "Otwórz Unity i popraw jedną małą rzecz w swojej grze.",
                "Usiądź do MPK i pograj cokolwiek przez 10 minut.",
                "Popracuj chwilę nad modpackiem albo cosplayem Duty.",
                "Napisz do kogoś znajomego albo wyślij mu głupiego mema."
            ),
            listOf(
                "Wytrzymałeś już ponad 4 minuty. To właśnie moment, w którym ochota zaczyna słabnąć.",
                "Każda rezygnacja sprawia, że następnym razem głód będzie słabszy.",
                "Jutro podziękujesz sobie za kliknięcie „Rezygnuję”.",
                "Przepustka da Ci tylko 30 minut. Spacer da więcej.",
                "Masz projekty, które dają prawdziwą satysfakcję. Poświęć te 30 minut jednemu z nich.",
                "Możesz zrezygnować teraz i nic nie stracisz – przepustka nie przepada."
            )
        )
    }
}
