package dev.danial

import android.graphics.PixelFormat
import android.view.*
import android.widget.*
import android.view.WindowManager.LayoutParams as Params

class Panel(private val service: Control) {
    private fun sample() {
        val layer = View(service)
        val layout = Params(-1,-1,Params.TYPE_ACCESSIBILITY_OVERLAY,
            Params.FLAG_NOT_FOCUSABLE or Params.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT)
        layer.setBackgroundColor(0x331111ff)
        var x=0
        var y=0
        fun cancel() {
            if (layer.isAttachedToWindow) service.wm.removeView(layer)
        }
        layer.setOnTouchListener { _,event ->
            when(event.action) {
                MotionEvent.ACTION_DOWN -> { x=event.rawX.toInt();y=event.rawY.toInt() }
                MotionEvent.ACTION_CANCEL -> cancel()
                MotionEvent.ACTION_UP -> {
                    val endX=event.rawX.toInt()
                    val endY=event.rawY.toInt()
                    cancel()
                    val dir=Runner.selected
                    kotlin.concurrent.thread {
                        val result=runCatching {
                            Thread.sleep(350)
                            val screen=service.screen()
                            try {
                                val color="#%06X".format(screen.getPixel(x,y) and 0xffffff)
                                val w=kotlin.math.abs(endX-x)
                                val h=kotlin.math.abs(endY-y)
                                val bitmap=if(w>8 && h>8) android.graphics.Bitmap.createBitmap(screen,
                                    minOf(x,endX),minOf(y,endY),w,h) else screen
                                val file=child(checkNotNull(dir),"pick-${System.currentTimeMillis()}.png")
                                file.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
                                if(bitmap!==screen)bitmap.recycle()
                                "$x,$y  $color  ${file.name}"
                            } finally {screen.recycle()}
                        }.getOrElse { it.toString() }
                        row.post {
                            Runner.output+="\n$result"
                            Toast.makeText(service,result,Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            true
        }
        service.wm.addView(layer,layout)
        layer.postDelayed({cancel()},8000)
    }

    private val row = LinearLayout(service)
    private val params = Params(-2,-2,Params.TYPE_ACCESSIBILITY_OVERLAY,
        Params.FLAG_NOT_FOCUSABLE or Params.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.LEFT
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
        button("▶") { Runner.last?.invoke() ?: Toast.makeText(service,"Run in Danial Macro first",Toast.LENGTH_SHORT).show() }
        button("Ⅱ") { Runner.pause() }
        button("⊹") { sample() }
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
