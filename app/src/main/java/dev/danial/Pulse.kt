package dev.danial

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper

/** A gesture is extended only in short segments with a fresh decision.
 * The final continuation explicitly lifts at the same coordinate.
 */
class Pulse(private val control: Control) {
    private val ui=Handler(Looper.getMainLooper())
    @Volatile var held=0
        private set
    @Volatile private var wanted=0
    @Volatile private var epoch=0L
    private var expires=0L
    private var limit=0L
    private var started=0L
    private var restUntil=0L
    private var path=Path()
    private var token=0
    fun release(){ wanted=0;epoch++ }
    fun request(side:Int,x:Float,y:Float,ms:Int,at:Long,valid:()->Boolean){
        val version=epoch
        ui.post {
            val now=Live.time()
            if(!valid() || version!=epoch || now<restUntil)return@post
            if(held!=0 && held!=side){release();return@post}
            if(held!=0 && wanted==0)return@post
            wanted=side
            expires=at+125
            if(held==0){
                held=side;started=now
                path=Path().apply { moveTo(x,y) }
                token++
            }
            limit=minOf(started+1400,now+ms.coerceIn(12,1400).toLong())
            if(!inFlight) segment(null)
        }
    }
    private var inFlight=false
    private fun done(){
        restUntil=Live.time()+35
        wanted=0;held=0;inFlight=false;token++
    }
    private fun segment(previous:GestureDescription.StrokeDescription?){
        val now=Live.time()
        val left=limit-now
        val go=wanted==held && held!=0 && now<expires && left>0 &&
            Live.current?.foreground(control)==true && Runner.status=="Running"
        if(!go && previous==null){done();return}
        val more=go && left>48
        val span=if(go)minOf(left,42L) else 1L
        val seq=++token
        val stroke=previous?.continueStroke(path,0,span,more)
            ?: GestureDescription.StrokeDescription(path,0,span,more)
        val gesture=GestureDescription.Builder().addStroke(stroke).build()
        inFlight=true
        val listener=object:AccessibilityService.GestureResultCallback(){
            override fun onCompleted(g:GestureDescription){
                if(seq!=token)return
                if(more) segment(stroke) else done()
            }
            override fun onCancelled(g:GestureDescription){ if(seq==token)done() }
        }
        if(!runCatching { control.dispatchGesture(gesture,listener,ui) }.getOrDefault(false)){
            done()
            return
        }
        ui.postDelayed({
            if(seq==token){
                release()
                if(more)segment(stroke) else done()
            }
        },span+155)
    }
}
