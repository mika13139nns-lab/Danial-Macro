package dev.danial

import android.accessibilityservice.*
import android.graphics.*
import android.os.Bundle
import android.view.accessibility.*
import android.view.WindowManager
import org.json.*
import java.util.concurrent.*

class Control : AccessibilityService() {
    companion object {
        @Volatile var current: Control? = null
        fun connected(ctx: android.content.Context): Boolean {
            val service = current ?: return false
            val manager = ctx.getSystemService(AccessibilityManager::class.java)
            val required = AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES or
                AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT or
                AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT
            return manager.isEnabled && manager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
                val info = it.resolveInfo.serviceInfo
                info.packageName == ctx.packageName && info.name == service.javaClass.name &&
                    (it.capabilities and required) == required
            }
        }
    }
    override fun onUnbind(intent: android.content.Intent): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }
    private fun disconnect() {
        if (current === this) {
            current = null
            Runner.stop()
            Runner.last = null
        }
        panel(false)
    }
    override fun onServiceConnected() { current = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {
        // Interrupt requests silence feedback. Actual unbind still tears down capture.
        if(Live.current!=null) Runner.setPaused(true) else Runner.stop()
    }
    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }
    val pulse by lazy { Pulse(this) }
    val wm get() = getSystemService(WindowManager::class.java)
    private var overlay: Panel? = null
    val showing get() = overlay != null
    fun showHint(text:String) {
        mainExecutor.execute {
            if (current===this && Runner.note==text && text.isNotEmpty())
                android.widget.Toast.makeText(this,text,android.widget.Toast.LENGTH_LONG).show()
        }
    }
    fun panel(show: Boolean) {
        if (show == showing) return
        if(!show) Live.end()
        overlay?.close()
        overlay = if (show) Panel(this) else null
    }
    fun touch(x: Float, y: Float, ms: Long = 60, end: Pair<Float,Float>? = null): Boolean {
        val path = Path().apply { moveTo(x,y); end?.let { lineTo(it.first,it.second) } }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path,0,ms)).build()
        val result = CompletableFuture<Boolean>()
        if (!dispatchGesture(gesture,object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription) { result.complete(true) }
            override fun onCancelled(g: GestureDescription) { result.complete(false) }
        },null)) return false
        return result.get(ms+2000,TimeUnit.MILLISECONDS)
    }
    @Synchronized fun screen(): Bitmap {
        val future = CompletableFuture<Bitmap>()
        takeScreenshot(0,mainExecutor,object : TakeScreenshotCallback {
            override fun onFailure(errorCode: Int) {
                future.completeExceptionally(IllegalStateException("Screenshot $errorCode"))
            }
            override fun onSuccess(s: ScreenshotResult) {
                s.hardwareBuffer.use {
                    val hw = Bitmap.wrapHardwareBuffer(it,s.colorSpace)
                    if (hw == null) future.completeExceptionally(IllegalStateException("Buffer"))
                    else {
                        future.complete(hw.copy(Bitmap.Config.ARGB_8888,false))
                        hw.recycle()
                    }
                }
            }
        })
        return future.get(5,TimeUnit.SECONDS)
    }
    fun action(name: String, a: JSONArray): Any? {
        val root by lazy { rootInActiveWindow }
        fun tap() = touch(a.getInt(0).toFloat(),a.getInt(1).toFloat())
        return when(name) {
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "tap" -> tap()
            "doubleTap" -> tap() && run { Thread.sleep(90); tap() }
            "longPress" -> {
                // Optional foreground and freshness checks after a possible pause.
                if (a.length() >= 5 && (root?.packageName?.toString() != a.getString(3) ||
                        System.currentTimeMillis()-a.getLong(4) !in 0L..550L)) false
                else touch(a.getInt(0).toFloat(),a.getInt(1).toFloat(),a.getLong(2))
            }
            "swipe" -> touch(a.getInt(0).toFloat(),a.getInt(1).toFloat(),a.getLong(4),
                a.getInt(2).toFloat() to a.getInt(3).toFloat())
            "launchApp" -> packageManager.getLaunchIntentForPackage(a.getString(0))?.let {
                startActivity(it); true
            } ?: false
            "getCurrentApp" -> root?.packageName?.toString()
            "getScreenSize" -> wm.maximumWindowMetrics.bounds.let {
                JSONObject().put("width",it.width()).put("height",it.height())
            }
            "inputText" -> root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeUnless { it.isPassword }
                ?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,a.getString(0))
                }) ?: false
            "findElement","clickElement" -> {
                val q = a.optJSONObject(0)
                val nodes = if (q?.has("id")==true) root?.findAccessibilityNodeInfosByViewId(q.getString("id"))
                    else root?.findAccessibilityNodeInfosByText(q?.getString("text") ?: a.getString(0))
                val node = nodes?.firstOrNull { it.isVisibleToUser && !it.isPassword }
                if (name=="clickElement") node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
                else node?.let {
                    val r = Rect().apply { it.getBoundsInScreen(this) }
                    JSONObject().put("x",r.centerX()).put("y",r.centerY()).put("text",it.text?.toString()).put("id",it.viewIdResourceName)
                }
            }
            else -> error("Unknown action")
        }
    }
}
