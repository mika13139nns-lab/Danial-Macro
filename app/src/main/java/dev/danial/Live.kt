package dev.danial

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.WindowManager
import android.widget.Toast
import org.json.JSONArray
import java.util.concurrent.atomic.AtomicReference

// Permission is per session. A virtual display is created only on floating Start.
class Live : Service() {
    companion object {
        @Volatile var current: Live?=null
            private set
        private val ui=Handler(Looper.getMainLooper())
        fun end() {
            val session=current ?: return
            session.running=false
            ui.post { if(current===session) session.finishSession() }
        }
        fun time()=SystemClock.elapsedRealtime()
    }
    private var projection: MediaProjection?=null
    private var display: VirtualDisplay?=null
    private var reader: ImageReader?=null
    private var thread: HandlerThread?=null
    private var timeout: Runnable?=null
    private var closed=false
    @Volatile private var running=false
    @Volatile private var suspended=false
    @Volatile private var generation=0
    @Volatile private var owner=""
    @Volatile var hint="آماده"
        private set
    private var screenWidth=0
    private var screenHeight=0
    @Volatile private var road=Road()
    private var serial=0L
    @Volatile private var lastRead=0L
    private var detectorGeneration=-1
    private var lastTimestamp=0L
    private var alertUntil=0L
    private var baitUntil=0L
    private var lastPlay=0L
    private val newest=AtomicReference<Decision?>()
    @Volatile private var delivered: Decision?=null
    @Volatile private var samplePlan:List<SampleGrid>?=null
    private data class Decision(val id:Long,val at:Long,val gen:Int,val mode:Int,
        val row:Int,val side:Int,val duration:Int,val cars:Int,val nitro:Boolean,val front:Boolean,val fast:Boolean,val bait:Boolean,
        val plan:List<SampleGrid>?,val geometry:DoubleArray,val samples:List<IntArray>)
    private val callback=object:MediaProjection.Callback(){
        override fun onStop(){ finishSession() }
    }
    override fun onBind(intent:Intent?) : IBinder?=null
    @Suppress("DEPRECATION")
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(intent?.action=="END"){ finishSession();return START_NOT_STICKY }
        if(current!=null || closed)return START_NOT_STICKY
        try {
            val grant=checkNotNull(intent?.getParcelableExtra<Intent>("grant"))
            val nm=getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("live","Live screen",NotificationManager.IMPORTANCE_LOW))
            val stop=PendingIntent.getService(this,42,Intent(this,Live::class.java).setAction("END"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val note=Notification.Builder(this,"live").setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("makro-god • تصویر زنده")
                .setContentText("پردازش روی گوشی • برای توقف لمس کنید")
                .setContentIntent(stop).setOngoing(true).build()
            startForeground(112,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            projection=checkNotNull(getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(Activity.RESULT_OK,grant))
            projection!!.registerCallback(callback,ui)
            current=this
            check(Control.connected(this) && Runner.last!=null)
            Control.current!!.panel(true)
            timeout=Runnable { if(!running) finishSession() }.also { ui.postDelayed(it,120000) }
            Toast.makeText(this,"آماده • داخل بازی «شروع اسکریپت» را بزنید",Toast.LENGTH_LONG).show()
        }catch(e:Exception){
            Runner.last=null
            Runner.output=e.toString()
            Toast.makeText(this,"مجوز تصویر را دوباره بگیرید",Toast.LENGTH_LONG).show()
            finishSession()
        }
        return START_NOT_STICKY
    }
    fun begin(){
        check(!closed && !running && display==null) { "مجوز تصویر را دوباره بگیرید" }
        val service=checkNotNull(Control.current)
        val pkg=service.rootInActiveWindow?.packageName?.toString().orEmpty()
        check(pkg.isNotEmpty() && !pkg.startsWith("dev.danial.macro") && pkg!="android" &&
            pkg!="com.android.systemui") { "اول وارد بازی شوید و دوباره شروع را بزنید" }
        val bounds=getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        screenWidth=bounds.width()
        screenHeight=bounds.height()
        val h=(160.0*screenHeight/screenWidth+.5).toInt()
        check(h in 245..400) { "گوشی را عمودی بگیرید" }
        owner=pkg
        try {
            val worker=HandlerThread("screen-analysis").apply { start() }
            thread=worker
            val sink=ImageReader.newInstance(320,h*2,PixelFormat.RGBA_8888,3)
            reader=sink
            val buf=IntArray(160*h)
            running=true
            hint="تصویر؟"
            sink.setOnImageAvailableListener({ src ->
                if(running) try {
                    src.acquireLatestImage()?.use { frame ->
                        if(!suspended && time()-lastRead>=22) read(frame,h,buf)
                    }
                } catch(e:Exception) {
                    if(running) {
                        Runner.output=e.toString()
                        end()
                    }
                }
            },Handler(worker.looper))
            display=checkNotNull(projection!!.createVirtualDisplay("live",320,h*2,
                resources.configuration.densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                sink.surface,null,null))
        } catch(e:Exception){ finishSession();throw e }
    }
    private fun read(image:Image,h:Int,buf:IntArray){
        val at=time()
        lastRead=at
        val gen=generation
        if(detectorGeneration!=gen){road=Road();detectorGeneration=gen}
        if(image.timestamp!=0L && image.timestamp==lastTimestamp)return
        lastTimestamp=image.timestamp
        // Discard queued frames when the producer uses the monotonic timebase.
        val lag=(System.nanoTime()-image.timestamp)/1000000
        if(lag in 126L..60000L){hint="کند";Control.current?.pulse?.release();return}
        val captured=at-(if(lag in 0L..125L)lag else 0L)
        val plane=image.planes[0]
        val data=plane.buffer.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val stride=plane.rowStride
        val dx=plane.pixelStride
        // RGBA bytes, average the 2x2 subpixels of each sample.
        var k=0
        for(y in 0 until h){
            var i=y*2*stride
            repeat(160){
                val a=data.getInt(i)
                val b=data.getInt(i+dx)
                val c=data.getInt(i+stride)
                val d=data.getInt(i+stride+dx)
                val rb=((a and 0xff00ff)+(b and 0xff00ff)+(c and 0xff00ff)+(d and 0xff00ff)) ushr 2
                val g=((a and 0xff00)+(b and 0xff00)+(c and 0xff00)+(d and 0xff00)) ushr 2
                buf[k++]=((rb and 255) shl 16) or (g and 0xff00) or ((rb ushr 16) and 255)
                i+=dx*2
            }
        }
        val pulse=Control.current?.pulse ?: return
        synchronized(road){ road.update(buf,h,captured,pulse.held,(time()-captured).toInt()) }
        if(!running || gen!=generation || suspended)return
        val plan=samplePlan
        val geometry=if(plan!=null)synchronized(road){road.geometry(captured)} else DoubleArray(0)
        val samples=if(plan!=null && road.state==3)plan.map { it.sample(buf) } else emptyList()
        val item=Decision(++serial,captured,gen,road.state,road.keyY,road.direction,road.duration,road.count,road.nitro,road.frontal,road.inNitro(),road.bait,plan,geometry,samples)
        newest.set(item)
        if(item.mode==0 || item.mode==1 || item.mode==4)pulse.release()
    }
    fun next(scene:Boolean=false, grids:JSONArray?=null):JSONArray {
        val plan=if(scene) SampleGrid.parse(grids,(160.0*screenHeight/screenWidth+.5).toInt()) else null
        samplePlan=plan
        delivered=null
        val until=time()+100
        while(running && !suspended && time()<until){
            val f=newest.getAndSet(null)
            if(f!=null && f.plan==plan && f.gen==generation && time()-f.at<=100){
                if(scene && f.mode==3){
                    val c=Control.current ?: return JSONArray()
                    if(!foreground(c) || !valid(f)){hint="پنجره؟";return JSONArray()}
                }
                val age=time()-f.at
                delivered=f
                if(f.mode==3)lastPlay=time()
                if(f.front && f.mode==3)alertUntil=time()+350
                hint=when(f.mode){
                    0->if(lastPlay>0 && time()-lastPlay>800)"انتظار" else "فلش؟"
                    1->"ماشین؟"
                    2->"ثابت"
                    4->"دستی"
                    else->if(time()<alertUntil)"جلو" else if(f.fast)"نیترو" else if(time()<baitUntil)"قیچی" else "${age}ms"
                }
                val result=JSONArray().put(f.id).put(f.mode).put(f.side).put(f.duration).put(f.cars).put(age).put(f.front).put(f.nitro).put(f.bait)
                if(scene){
                    result.put(f.at).put(f.fast).put(f.row).put(JSONArray(f.geometry)).put(f.gen)
                    for(sample in f.samples)result.put(JSONArray(sample))
                }
                return result
            }
            Thread.sleep(5)
        }
        if(!suspended && time()-lastRead>300)hint="تصویر؟"
        return JSONArray()
    }
    fun applyTurn(id:Long,allow:Boolean,side:Int?=null,ms:Int=0,pair:Boolean=false):Boolean {
        val seen=delivered ?: return false
        delivered=null
        val c=Control.current ?: return false
        if(!allow || seen.id!=id || seen.mode!=3 || !valid(seen)){
            c.pulse.release()
            return false
        }
        val f=if(side==null)seen else {
            if(seen.plan==null || !validStroke(seen.geometry,side,ms) ||
                (seen.cars==0 && seen.samples.isEmpty()))return false
            seen.copy(side=side,duration=ms,nitro=ms==380,bait=pair && ms<=158)
        }
        if(f.side==0)return false
        fun agrees(latest:Decision?):Boolean {
            if(latest==null)return true
            if(latest.mode!=3 || latest.gen!=f.gen || latest.row!=f.row)return false
            if(side==null)return latest.side==f.side && (!f.nitro || latest.nitro) && (!f.bait || latest.bait)
            if(!validStroke(latest.geometry,f.side,f.duration))return false
            if(latest.front && !f.front)return false
            if(latest.cars==0 && f.cars>0)return false
            return !f.nitro || !latest.fast && !latest.front
        }
        if(!agrees(newest.get()))return false
        val x=screenWidth*(if(f.side<0)1f else 5f)/6f
        val y=(f.row+.5f)*screenWidth/160f
        if(!foreground(c) || !valid(f)) {
            hint="پنجره؟"
            c.pulse.release()
            return false
        }
        val detector=road
        val started=time()
        if(f.nitro)hint="شتاب"
        val ok=try { c.pulse.request(f.side,x,y,f.duration,f.at) {
            valid(f) && agrees(newest.get())
        } } catch(_:java.util.concurrent.TimeoutException) {
            // No acknowledgement from Android. Wait for explicit resume, never retry blind.
            Runner.setPaused(true)
            Runner.output+="\nلمس تأیید نشد. در بازی «ادامه» را بزنید."
            return false
        }
        if(ok){
            if(f.bait)baitUntil=time()+550
            synchronized(detector){ detector.committed(started,f.side,f.duration) }
        }
        return ok
    }
    private fun valid(f:Decision)=running && !suspended && generation==f.gen && time()-f.at in 0L..125L
    fun foreground(c:Control):Boolean {
        val b=c.wm.maximumWindowMetrics.bounds
        return b.width()==screenWidth && b.height()==screenHeight &&
            c.rootInActiveWindow?.packageName?.toString()==owner
    }
    fun pause(value:Boolean){
        suspended=value
        generation++
        delivered=null;newest.set(null)
        Control.current?.pulse?.release()
    }
    private fun finishSession(){
        if(closed)return
        closed=true
        running=false
        timeout?.let { ui.removeCallbacks(it) }
        if(current===this) {
            current=null
            Control.current?.pulse?.release()
            Runner.last=null
            Runner.stop()
        }
        projection?.unregisterCallback(callback)
        display?.release()
        reader?.close()
        thread?.quitSafely()
        projection?.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    override fun onDestroy(){ finishSession();super.onDestroy() }
}
