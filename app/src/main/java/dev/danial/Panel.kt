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

    private val fa = service.getSharedPreferences("studio",0).getBoolean("fa",true)
    private fun t(p:String,e:String) = if(fa) p else e
    private fun dp(n:Int)=(service.resources.displayMetrics.density*n).toInt()
    private val row = LinearLayout(service).apply {
        orientation=LinearLayout.VERTICAL
        setBackgroundColor(0xF0172137.toInt())
    }
    private val params = Params(-2,-2,Params.TYPE_ACCESSIBILITY_OVERLAY,
        Params.FLAG_NOT_FOCUSABLE or Params.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT).apply {
        gravity=Gravity.TOP or Gravity.LEFT
        x=dp(8)
        y=dp(96)
    }
    private fun button(label:String, action:()->Unit) = Button(service).apply {
        text=label
        isAllCaps=false
        textSize=14f
        setPadding(dp(6),0,dp(6),0)
        setTextColor(android.graphics.Color.WHITE)
        setBackgroundColor(0xff223452.toInt())
        setOnClickListener {
            runCatching { action() }.onFailure {
                Toast.makeText(service,it.message ?: "Error",Toast.LENGTH_LONG).show()
            }
        }
        row.addView(this,LinearLayout.LayoutParams(-1,dp(46)))
    }
    private var expanded=false
    private fun expand(show:Boolean) {
        expanded=show
        for(i in 1 until row.childCount) row.getChildAt(i).visibility=if(show) View.VISIBLE else View.GONE
        params.width=dp(if(show) 156 else 58)
        bound()
    }
    private fun bound() {
        val frame=service.wm.currentWindowMetrics.bounds
        params.x=params.x.coerceIn(0,maxOf(0,frame.width()-params.width))
        params.y=params.y.coerceIn(0,maxOf(0,frame.height()-dp(if(expanded) 409 else 50)))
        if(row.isAttachedToWindow) service.wm.updateViewLayout(row,params)
    }
    private fun home() {
        expand(false)
        service.startActivity(android.content.Intent(service,MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setAction("dev.danial.SHOW_HOME"))
    }
    private val handle=button("☰") { expand(!expanded) }
    private val hint=TextView(service).apply {
        textSize=12f
        gravity=Gravity.CENTER
        setTextColor(0xffc7ecff.toInt())
        setPadding(dp(6),dp(4),dp(6),dp(4))
        maxLines=4
        row.addView(this,LinearLayout.LayoutParams(-1,-2))
    }
    private val play=button(t("▶  شروع اسکریپت","▶  Start script")) {
        if(Live.current!=null && Runner.busy){
            Runner.setPaused(Runner.status!="Paused")
            expand(false)
            return@button
        }
        val replay=Runner.last
        if(replay==null) {
            Toast.makeText(service,t("اول اجرا را در برنامه تأیید کنید","Approve a run in the app first"),Toast.LENGTH_LONG).show()
            home()
        } else {
            check(Control.connected(service)) { t("دسترسی‌پذیری قطع است","Accessibility disconnected") }
            expand(false)
            Runner.startPrepared()
        }
    }
    private val pauseKey=button("") { Runner.pause();expand(false) }
    private val stopKey=button(t("■  توقف","■  Stop")) { Runner.stop(); expand(false) }
    private val update = object: Runnable {
        override fun run() {
            Runner.tick()
            if (hint.text.toString()!=Runner.note) hint.text=Runner.note
            hint.visibility=if(expanded && Runner.note.isNotEmpty()) View.VISIBLE else View.GONE
            val active=Runner.busy
            val paused=Runner.status=="Paused"
            handle.textSize=if(active && Live.current!=null)11f else 14f
            handle.text=when {paused -> "☰ Ⅱ"; active -> Live.current?.hint ?: "☰ ●"; Runner.last!=null -> "☰ ▶"; else -> "☰"}
            handle.setBackgroundColor(when {paused -> 0xff955605; active -> 0xff05745f; Runner.last!=null -> 0xff1458ae; else -> 0xff4841aa}.toInt())
            val live=Live.current!=null
            play.text=when {
                active && live && paused -> t("▶  شروع دست بعدی","▶  Next round")
                active && live -> t("Ⅱ  پایان دست","Ⅱ  End round")
                else -> t("▶  شروع اسکریپت","▶  Start script")
            }
            stopKey.text=if(live)t("■  قطع اشتراک","■  End sharing") else t("■  توقف","■  Stop")
            play.isEnabled=!active || live
            pauseKey.isEnabled=active
            stopKey.isEnabled=active || Live.current!=null
            pauseKey.text=if(paused)t("▶  ادامه","▶  Resume") else t("Ⅱ  مکث","Ⅱ  Pause")
            for(key in listOf(play,pauseKey,stopKey)) key.alpha=if(key.isEnabled)1f else .45f
            row.postDelayed(this,200)
        }
    }
    init {
        var downX=0
        var downY=0
        var startX=0
        var startY=0
        var dragging=false
        val slop=ViewConfiguration.get(service).scaledTouchSlop
        handle.contentDescription=t("منوی شناور","Floating controls")
        handle.setOnTouchListener { v,e ->
            val x=e.rawX.toInt()
            val y=e.rawY.toInt()
            when(e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX=x;downY=y;startX=params.x;startY=params.y;dragging=false
                }
                MotionEvent.ACTION_MOVE -> {
                    if(kotlin.math.abs(x-downX)>slop || kotlin.math.abs(y-downY)>slop) dragging=true
                    if(dragging) {
                        params.x=startX+x-downX
                        params.y=startY+y-downY
                        bound()
                    }
                }
                MotionEvent.ACTION_UP -> if(!dragging) v.performClick()
            }
            true
        }
        button(t("⌂  خانه","⌂  Home")) { home() }
        button(t("⊹  انتخاب تصویر","⊹  Pick image")) { expand(false);sample() }
        button(t("×  بستن منو","×  Hide panel")) { service.panel(false) }
        expand(false)
        service.wm.addView(row,params)
        row.post(update)
    }
    fun close() {
        row.removeCallbacks(update)
        service.wm.removeView(row)
    }
}
