package dev.danial

import android.graphics.PixelFormat
import android.view.*
import android.widget.*
import android.view.WindowManager.LayoutParams as Params

class Panel(private val service: Control) {
    private val row = LinearLayout(service)
    private val params = Params(-2,-2,Params.TYPE_ACCESSIBILITY_OVERLAY,
        Params.FLAG_NOT_FOCUSABLE or Params.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START
    }
    private fun button(label: String, action: () -> Unit) = Button(service).apply {
        text = label
        minWidth = 0
        minimumWidth = 0
        setOnClickListener { action() }
        row.addView(this)
    }
    private val handle = button("≡") {
        for (i in 1 until row.childCount-1) row.getChildAt(i).apply {
            visibility = if (visibility==View.VISIBLE) View.GONE else View.VISIBLE
        }
    }
    private val update = object : Runnable {
        override fun run() {
            Runner.tick()
            handle.text = "≡ ${Runner.status} ${Runner.seconds}s"
            row.postDelayed(this,1000)
        }
    }
    init {
        var dx = 0
        var dy = 0
        handle.setOnTouchListener { _,e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dx = params.x-e.rawX.toInt(); dy = params.y-e.rawY.toInt() }
                MotionEvent.ACTION_MOVE -> {
                    params.x = e.rawX.toInt()+dx
                    params.y = e.rawY.toInt()+dy
                    service.wm.updateViewLayout(row,params)
                }
            }
            false
        }
        button("▶") { Runner.last?.invoke() }
        button("Ⅱ") { Runner.pause() }
        button("×") { service.panel(false) }
        button("■") { Runner.stop() }
        service.wm.addView(row,params)
        row.post(update)
    }
    fun close() {
        row.removeCallbacks(update)
        service.wm.removeView(row)
    }
}
