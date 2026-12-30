package dev.danial

import org.mozilla.javascript.*

class Engine : ContextFactory() {
    @Volatile var paused = false
    @Volatile private var cancelled = false
    @Volatile private var worker: Thread? = null
    class Stop : Error()
    fun stop() {
        cancelled = true
        worker?.interrupt()
    }
    fun checkRun() {
        while (paused && !cancelled) Thread.sleep(40)
        if (cancelled) throw Stop()
    }
    override fun observeInstructionCount(cx: Context, instructionCount: Int) = checkRun()

    fun run(code: String, bridge: (String, String) -> String) {
        worker = Thread.currentThread()
        try {
            call(ContextAction<Unit> { cx ->
                cx.setInterpretedMode(true)
                cx.languageVersion = Context.VERSION_ES6
                cx.instructionObserverThreshold = 2000
                cx.maximumInterpreterStackDepth = 512
                cx.setClassShutter { false }
                val scope = cx.initSafeStandardObjects()
                scope.defineProperty("__call", object : BaseFunction(scope, ScriptableObject.getFunctionPrototype(scope)) {
                    override fun call(c: Context, s: Scriptable, self: Scriptable?, args: Array<out Any?>): Any {
                        checkRun()
                        try {
                            return bridge(Context.toString(args[0]), Context.toString(args[1]))
                        } catch (e: Exception) {
                            if (cancelled) throw Stop()
                            throw ScriptRuntime.typeError(e.message ?: "Operation failed")
                        }
                    }
                }, ScriptableObject.READONLY)
                cx.evaluateString(scope, """
                    function invoke(name,args){return JSON.parse(__call(name,JSON.stringify(args)))}
                    '$functions'.split(' ').forEach(function(n){
                        this[n]=function(){return invoke(n,Array.prototype.slice.call(arguments))}
                    });
                    var console={log:log,error:log};
                    var http={};
                    ['get','post','put','delete'].forEach(function(m){
                        http[m]=function(url,o){return invoke('http',[m,url,o||{}])}
                    });
                    function require(name){
                        var module={exports:{}};
                        Function('module','exports',invoke('read',[name]))(module,module.exports);
                        return module.exports
                    }
                """, "api", 1, null)
                cx.evaluateString(scope, code, "script.js", 1, null)
                cx.processMicrotasks()
                Unit
            })
        } finally {
            worker = null
            Thread.interrupted()
        }
    }
    companion object {
        const val functions = "chat log sleep tap longPress doubleTap swipe back home launchApp inputText getScreenSize getCurrentApp findElement clickElement captureScreen findImage findAllImages clickImage waitImage waitImageDisappear getPixelColor findColor findAllColors clickColor recognizeText findText clickText waitText roadFrame roadHold draftAssistant panelHint currentMark"
    }
}

private val deviceCall = Regex("\\b(" + Engine.functions.split(" ").drop(3).joinToString("|") + ")\\s*\\(")
private val commentsAndStrings = Regex("""//[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'""")
internal fun needsDevice(source:String) = deviceCall.containsMatchIn(commentsAndStrings.replace(source," "))
