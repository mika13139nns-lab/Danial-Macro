package dev.danial

import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node
import org.json.JSONArray
import java.util.ArrayDeque

/** Per script, never carried into the next run. A package alone does not distinguish Android user profiles. */
internal class DraftSession(private val service: Control) {
    private val origin = service.rootInActiveWindow?.let { it.packageName?.toString() to it.windowId }
    private val pkg = origin?.first
    private val window = origin?.second
    private var first = true
    private val done = mutableSetOf<DraftRules.Kind>()
    private var ended = false
    private data class Input(val node:Node, val box:Rect, val field:DraftRules.Field, val old:String)
    private data class Page(val kind:DraftRules.Kind, val inputs:List<Input>, val overflow:Boolean,
        val button: Node? = null, val seen:Set<String> = emptySet())
    private fun valid(root:Node?) = !ended && root != null && window != null && window >= 0 &&
        root.windowId == window && root.packageName?.toString() == pkg && Control.current === service
    private fun valid() = valid(service.rootInActiveWindow)
    private fun close(reason:String):String { ended = true; return reason }
    private fun actual(n:Node) = if (n.isShowingHintText) "" else n.text?.toString().orEmpty()

    private fun page(root:Node,links:List<String> = emptyList()):Page {
        val frame = Rect().apply { root.getBoundsInScreen(this) }
        val screen = service.wm.maximumWindowMetrics.bounds
        val height = screen.height().coerceAtLeast(1).toFloat()
        if (screen.width() >= height || frame.width() < screen.width() * .83f) {
            return Page(DraftRules.Kind.AMBIGUOUS, emptyList(), false)
        }
        val labels = mutableListOf<DraftRules.Label>()
        val inputs = mutableListOf<Input>()
        val sends = mutableListOf<Node>()
        val seen = mutableSetOf<String>()
        val pending = ArrayDeque<Node>()
        pending.add(root)
        var count = 0
        while(pending.isNotEmpty()) {
            val node = pending.removeFirst()
            if (++count > 300 || node.childCount > 300 || pending.size + node.childCount > 300)
                return Page(DraftRules.Kind.OTHER, emptyList(), true)
            if (node !== root && !node.isVisibleToUser) continue
            if (node.isPassword || node.className?.toString()?.contains("WebView",true) == true)
                return Page(DraftRules.Kind.PROTECTED, emptyList(), false)
            val bounds = Rect().apply { node.getBoundsInScreen(this) }
            val y = bounds.centerY()/height
            if(node.isEditable) {
                if(!node.isEnabled || node.packageName?.toString()!=pkg || node.windowId!=window ||
                    node.actionList.none { it.id==Node.ACTION_SET_TEXT } || bounds.isEmpty ||
                    !screen.contains(bounds)) return Page(DraftRules.Kind.AMBIGUOUS, emptyList(), false)
                val hint=node.hintText?.toString().orEmpty()
                inputs.add(Input(node,bounds,DraftRules.Field(bounds.top/height,bounds.bottom/height,hint),actual(node)))
            } else if (node.isVisibleToUser && !bounds.isEmpty) {
                for (value in listOf(node.text,node.contentDescription).distinct()) {
                    if (value==null) continue
                    if (value.length in 2..54) {
                        val label=value.toString()
                        labels.add(DraftRules.Label(label,y))
                        if (SavedRules.isSend(label) && node.isEnabled && node.isClickable &&
                            node.windowId==window && node.packageName?.toString()==pkg &&
                            node.actionList.any { it.id==Node.ACTION_CLICK }) sends.add(node)
                    }
                    if (links.isNotEmpty() && y > .135f && value.length in 6..12000)
                        for (url in links) if (SavedRules.hit(value.toString(),url)) seen.add(url)
                }
            }
            for(i in 0 until node.childCount) node.getChild(i)?.let { pending.add(it) }
        }
        val sorted = inputs.sortedBy { it.box.top }
        val mid=sorted.singleOrNull()?.field?.mid
        val button=if (mid==null) null else sends.distinct().filter {
            val b=Rect().apply { it.getBoundsInScreen(this) }
            SavedRules.position(b.centerX().toFloat()/screen.width(), b.centerY()/height, mid)
        }.singleOrNull()
        return Page(DraftRules.classify(labels.distinct(),sorted.map{it.field},false,false), sorted, false, button, seen)
    }

    private fun current(field:Input):String? {
        val n=field.node
        if(!valid() || !n.refresh() || !n.isVisibleToUser || n.isPassword || !n.isEditable || !n.isEnabled ||
            n.windowId!=window || n.packageName?.toString()!=pkg ||
            Rect().apply { n.getBoundsInScreen(this) } != field.box) return null
        return actual(n)
    }
    private fun write(field:Input, old:String, value:String):Boolean {
        if(current(field) != old) return false
        return field.node.performAction(Node.ACTION_SET_TEXT,Bundle().apply {
            putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value)
        })
    }

    private fun saved(input: Node, links: List<String>): Page? {
        val root = service.rootInActiveWindow
        if (!valid(root)) return null
        val p = page(checkNotNull(root), links)
        if (p.kind!=DraftRules.Kind.SAVED || p.inputs.singleOrNull()?.node != input || !valid()) return null
        return p
    }

    /** The user starts this run in their private chat. A click is never retried. */
    private fun sendLinks(initial: Input, lines: List<String>, handle:String, engine: Engine): String {
        val box=initial.node
        val visible=saved(box,lines+handle)?.seen ?: return close("changed")
        val outcome=postSavedItems(lines,handle,visible) { link -> postOne(box,link,engine) }
        done.add(DraftRules.Kind.SAVED)
        return if(outcome.startsWith("saved.")) outcome else close(outcome)
    }

    private fun postOne(box:Node, link:String, engine:Engine):String {
        engine.checkRun()
        val before=saved(box,listOf(link)) ?: return "changed"
        if(link in before.seen) return "seen"
        val field=before.inputs.single()
        if(field.old.isNotEmpty()) return "occupied"
        engine.checkRun()
        if(!write(field,"",link)) return "failed"
        val deadline=SystemClock.elapsedRealtime()+5000L
        var click=false
        while(SystemClock.elapsedRealtime()<deadline) {
            Thread.sleep(245)
            engine.checkRun()
            val p=saved(box,emptyList()) ?: return "changed"
            val edit=p.inputs.single()
            if(edit.old!=link) return "changed"
            val send=p.button ?: continue
            if(!send.refresh() || !send.isVisibleToUser || !send.isEnabled || !send.isClickable ||
                send.windowId!=window || send.packageName?.toString()!=pkg ||
                listOf(send.text,send.contentDescription).none { it!=null && SavedRules.isSend(it.toString()) }) continue
            engine.checkRun()
            if(current(edit)!=link || SystemClock.elapsedRealtime()>=deadline) return "changed"
            if(!send.performAction(Node.ACTION_CLICK)) return "draft"
            click=true
            break
        }
        if(!click) return "draft"
        val until=SystemClock.elapsedRealtime()+5500L
        while(SystemClock.elapsedRealtime()<until) {
            Thread.sleep(300)
            engine.checkRun()
            val p=saved(box,emptyList()) ?: return "changed"
            val text=p.inputs.single().old
            if (text.isEmpty()) {
                Thread.sleep(360)
                return "cleared"
            }
            if (text!=link) return "changed"
        }
        return "unconfirmed"
    }

    fun step(args:JSONArray, engine:Engine):String {
        val handle = args.getString(0)
        val links = args.getString(1).trim()
        require(Regex("@[a-zA-Z0-9_]{5,32}").matches(handle))
        require(links.length in 12..1000 && SavedRules.allowLinks(links.lines()))
        if(pkg==null || DraftRules.client(pkg)==null) return close("unsupported")
        if(!valid()) return close("changed")
        val start = SystemClock.elapsedRealtime()
        val r = service.rootInActiveWindow
        if(!valid(r)) return close("changed")
        val view = page(checkNotNull(r))
        if(!valid()) return close("changed")
        val manualStart=first
        first=false
        if (view.overflow) return "unknown"
        val kind = view.kind
        if(kind in done) return "already"
        val edits = when(kind) {
            DraftRules.Kind.FOLDER -> return "folder"
            DraftRules.Kind.PROTECTED -> return close("protected")
            DraftRules.Kind.PICKER -> return close("picker")
            DraftRules.Kind.OTHER -> return "unknown"
            DraftRules.Kind.AMBIGUOUS -> return "uncertain"
            DraftRules.Kind.SAVED -> {
                if(!manualStart) return close("restart")
                if(view.inputs[0].old.isNotEmpty()) return close("occupied")
                emptyMap()
            }
            DraftRules.Kind.PROFILE -> linkedMapOf(1 to handle, 2 to handle)
        }
        // Reject moving layouts and text changes during inspection. Read only new nodes for the actual edits.
        Thread.sleep(195)
        engine.checkRun()
        val next=service.rootInActiveWindow
        if(!valid(next)) return close("changed")
        val stable=page(checkNotNull(next))
        if(stable.overflow || stable.kind!=kind || stable.inputs.size!=view.inputs.size ||
            stable.inputs.zip(view.inputs).any { (a,b) -> a.box!=b.box || a.old!=b.old || a.node!=b.node } ||
            SystemClock.elapsedRealtime()-start > 4000) return "unstable"
        if (!valid()) return close("changed")
        val fields=stable.inputs
        if (kind==DraftRules.Kind.SAVED) return sendLinks(fields.single(),links.lines(),handle,engine)
        val tx=DraftTransaction({ current(fields[it]) }) { i,old,value -> write(fields[i],old,value) }
        val result=tx.apply(fields.map{it.old},edits)
        done.add(kind)
        if(result!="ready" && result!="same") return close(result)
        return "profile." + result
    }
}
