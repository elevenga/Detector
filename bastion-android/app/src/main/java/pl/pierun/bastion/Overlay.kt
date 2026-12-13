package pl.pierun.bastion

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView

class Overlay(private val service: AccessibilityService) {
    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val views = mutableListOf<TextView>()

    private fun params(r: Rect) = WindowManager.LayoutParams(
        maxOf(r.width(), 1),
        maxOf(r.height(), 1),
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = r.left
        y = r.top
        if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    fun show(rects: List<Rect>) {
        try {
            while (views.size < rects.size) {
                val v = TextView(service).apply {
                    text = "Bastion: ukryte"
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#8A939D"))
                    setBackgroundColor(Color.parseColor("#FA0D0F12"))
                    isClickable = true
                    visibility = View.GONE
                }
                wm.addView(v, params(Rect()))
                views.add(v)
            }
            views.forEachIndexed { i, v ->
                if (i < rects.size) {
                    wm.updateViewLayout(v, params(rects[i]))
                    v.visibility = View.VISIBLE
                } else {
                    v.visibility = View.GONE
                }
            }
        } catch (e: Exception) {
        }
    }

    fun hide() {
        views.forEach { it.visibility = View.GONE }
    }

    fun destroy() {
        views.forEach { try { wm.removeView(it) } catch (e: Exception) { } }
        views.clear()
    }
}
