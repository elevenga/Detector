package pl.pierun.bastion

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class BlockActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0D0F12"))
            setPadding(60, 60, 60, 60)
        }
        box.addView(TextView(this).apply {
            text = "Zablokowano"
            textSize = 30f
            setTextColor(Color.parseColor("#5FD38D"))
            gravity = Gravity.CENTER
        })
        box.addView(TextView(this).apply {
            text = intent.getStringExtra("msg") ?: "Ta treść została zatrzymana."
            textSize = 17f
            setTextColor(Color.parseColor("#D8DDE3"))
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 48)
        })
        box.addView(Button(this).apply {
            text = "OK"
            setOnClickListener { goHome() }
        })
        setContentView(box)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        goHome()
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
