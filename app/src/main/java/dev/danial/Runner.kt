package dev.danial

import androidx.compose.runtime.*
import org.json.*
import java.io.File
import kotlin.concurrent.thread
import android.os.SystemClock

object Runner {
    @Volatile private var engine: Engine? = null
    var status by mutableStateOf("Idle")
    var output by mutableStateOf("")
    @Volatile var note = ""
        private set
    var history by mutableStateOf("")
    var started = 0L
    var seconds by mutableLongStateOf(0)
    @Volatile var selected:File?=null
    var last by mutableStateOf<(() -> Unit)?>(null)
    fun prepare(run: () -> Unit, message: String) {
        check(!busy) { "Stop the active script first" }
        last=run
        seconds=0
        status="Idle"
        note=""
        output=message
    }
    fun startPrepared(): Boolean {
        if(busy) return false
        val run=last ?: return false
        run()
        return true
    }
    val busy get() = status == "Running" || status == "Paused"
    fun tick() {
        if (engine != null) seconds = (SystemClock.elapsedRealtime()-started)/1000
    }
    fun stop() { engine?.stop();Live.end() }
    @Synchronized fun pause() = setPaused(status!="Paused")
    @Synchronized fun setPaused(value:Boolean) {
        engine?.let {
            if(it.paused==value)return
            if(value)it.paused=true
            Live.current?.pause(value)
            if(!value)it.paused=false
            status = if (it.paused) "Paused" else "Running"
        }
    }
    @Synchronized fun start(file: File, source:String, device: Boolean, network: Boolean, delay: Long, threshold: Double, vault: Vault?, allowRead:Boolean) {
        if (engine != null) return
        if (device) check(Control.current?.let { Control.connected(it) } == true) { "Accessibility disconnected" }
        val live=if(device && source.contains("roadFrame")) checkNotNull(Live.current) {
            "دوباره مجوز تصویر را بگیرید"
        } else null
        live?.begin()
        val draft = if (device && source.contains("draftAssistant")) {
            check(!network && !allowRead) { "دستیار محلی را بدون ماژول و شبکه اجرا کنید." }
            DraftSession(checkNotNull(Control.current))
        } else null
        val js = Engine()
        engine = js
        started = SystemClock.elapsedRealtime()
        seconds = 0
        status = "Running"
        output = ""
        note = ""
        thread(name="Danial JS") {
            var result = "Done"
            try {
                js.run(source) { name, raw ->
                    val a = JSONArray(raw)
                    val value: Any? = when(name) {
                        "log" -> {
                            output = (output+a.join(" ")+"\n").takeLast(16000)
                            null
                        }
                        "roadFrame" -> checkNotNull(live).next(a.optString(0)=="scene",a.optJSONArray(1))
                        "roadHold" -> checkNotNull(live).applyTurn(a.getLong(0),a.optBoolean(1,false),
                            if(a.length()>2)a.getInt(2) else null, a.optInt(3,0), a.optBoolean(4,false))
                        "sleep" -> { Thread.sleep(a.getLong(0)); null }
                        "read" -> { require(allowRead) { "Modules disabled" }; child(file.parentFile!!, a.getString(0),"js").readText() }
                        "chat" -> { require(network); checkNotNull(vault).chat(a.getJSONArray(0)) }
                        "http" -> {
                            require(network) { "Network disabled" }
                            request(a)
                        }
                        else -> {
                            require(device) { "Device access disabled" }
                            val service = Control.current ?: error("Accessibility disabled")
                            if (delay>0) Thread.sleep(delay)
                            js.checkRun()
                            when(name) {
                                "draftAssistant" -> checkNotNull(draft).step(a,js)
                                "panelHint" -> {
                                    note=a.getString(0).replace('\n',' ').take(95)
                                    service.showHint(note)
                                    null
                                }
                                "currentMark" -> currentMark(service)
                                else -> if (name.contains("Image") || name.contains("Color") || name=="captureScreen" ||
                                name in listOf("recognizeText","findText","clickText","waitText"))
                                vision(service,file.parentFile!!,name,a,threshold,js)
                                else service.action(name,a)
                            }
                        }
                    }
                    JSONArray().put(value ?: JSONObject.NULL).toString().drop(1).dropLast(1)
                }
            } catch (e: Engine.Stop) {
                result = "Stopped"
            } catch (e: InterruptedException) {
                result = "Stopped"
            } catch (e: Throwable) {
                result = "Error"
                output += e.toString().take(1000)
            } finally {
                synchronized(this) {
                    tick()
                    history = ("${file.name} • $result • ${seconds}s\n"+history).take(4096)
                    status = result
                    if(live!=null && Live.current===live)Live.end()
                    engine = null
                }
            }
        }
    }
}
