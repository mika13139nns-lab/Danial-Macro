package dev.danial

import android.graphics.*
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.*
import org.junit.Test
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.TimeUnit

class DeviceTest {
    @Test fun delayedArrowKeepsTrackingWithoutAnotherGesture() {
        for(side in intArrayOf(-1,1))for(lag in listOf(false,true)){
            val road=Road()
            road.committed(4150L,side,112)
            road.committed(if(lag) 4888L else 4700L,side,112)
            val frame=IntArray(160*348)
            fun box(x:Int,y:Int,w:Int,h:Int,c:Int) {
                for(i in x until x+w)for(j in y until y+h)frame[j*160+i]=c
            }
            repeat(6) { i ->
                frame.fill(0)
                box(25,295,2,8,0xffffff)
                box(132,295,2,8,0xffffff)
                box(67,290,15,2,0xfad23e)
                box(73,297,12,4,0xffffff)
                box(76,170,9,19,0xfad23e)
                box(76,170,9,3,0xf02013)
                box(76,186,9,3,0xfffdff)
                if(lag && (i in 1..2 || i>=4))box(if(side<0) 21 else 128,293,11,13,0xfad23e)
                box(75,130+i,11,15,0x366fcf)
                box(77,132+i,7,11,0xfefeff)
                road.update(frame,348,5000L+i*33,0,9)
                if(lag){
                    assertEquals(0,road.direction)
                    if(i in 1..2)assertEquals(2,road.state)
                    if(i==3)assertEquals(3,road.state)
                    if(i==5)assertEquals(4,road.state)
                } else if(i==3){
                    assertTrue(road.nitro)
                    assertEquals(380,road.duration)
                    assertEquals(-side,road.direction)
                }
            }
        }
    }

    @Test fun lureOnlyTrackedPairsAndYieldToAnOncomingCar() {
        for(side in intArrayOf(-1,1))for(scene in listOf("pair","blocked","upper","single")) {
            val road=Road()
            val frame=IntArray(160*348)
            fun box(x:Int,y:Int,w:Int,h:Int,c:Int) {
                for(i in x until x+w)for(j in y until y+h)frame[j*160+i]=c
            }
            fun cop(x:Int,y:Int,color:Int=0x366fcf) {
                box(x-5,y-7,11,15,color)
                box(x-3,y-5,7,11,0xfefeff)
            }
            repeat(6) { i ->
                frame.fill(0)
                box(25,295,2,8,0xffffff)
                box(132,295,2,8,0xffffff)
                box(67,290,15,2,0xfad23e)
                box(73,297,12,4,0xffffff)
                if(scene=="upper") {
                    box(76,179,9,19,0xfad23e)
                    box(76,195,9,3,0xf02013)
                    box(76,179,9,3,0xfffdff)
                    cop(80+side*8,60+i*7,0xe33666)
                    cop(80,224-i)
                } else {
                    box(76,170,9,19,0xfad23e)
                    box(76,170,9,3,0xf02013)
                    box(76,186,9,3,0xfffdff)
                    cop(80-side*(54-i),143+i)
                    if(scene!="single")cop(80+side*(6-i),113+i)
                    if(scene=="blocked")cop(80+side*8,265-i*7,0xe33666)
                }
                val now=5000L+i*33
                road.update(frame,348,now,0,9)
                if(scene=="pair" && i==2){
                    assertTrue(road.bait)
                    assertEquals(-side,road.direction)
                    assertTrue(road.duration in 64..144)
                    assertFalse(road.nitro)
                    road.committed(now,road.direction,road.duration)
                } else assertFalse(road.bait)
                if((scene=="upper"||scene=="blocked") && i==1){
                    assertTrue(road.frontal)
                    assertFalse(road.nitro)
                    assertTrue(road.duration in 40..158)
                    assertEquals(if(scene=="upper") -side else side,road.direction)
                }
            }
        }
    }

    @Test fun blueSpeedBarKeepsSteeringThroughNitroAndNextRound() {
        val frame=IntArray(160*348)
        val road=Road()
        fun box(x:Int,y:Int,w:Int,h:Int,c:Int) {
            for(i in x until x+w)for(j in y until y+h)frame[j*160+i]=c
        }
        for(round in 0..1) {
            val start=5000L+round*4000
            road.committed(start-380,1,380)
            repeat(4) { i ->
                frame.fill(0)
                box(25,295,2,8,0xffffff)
                box(132,295,2,8,0xffffff)
                box(67,290,24,2,0x24dafa)
                box(73,297,12,4,0x6acfff)
                box(76,170,8,18,0xfad23e)
                box(76,170,8,2,0xf02013)
                box(76,186,8,2,0xfffdff)
                box(65,250-i*7,11,15,0x366fcf)
                box(67,252-i*7,7,11,0xfefeff)
                road.update(frame,348,start+i*33,0,9)
                if(i>0) {
                    assertTrue(road.inNitro())
                    assertEquals(3,road.state)
                    assertTrue(road.frontal)
                    assertEquals(-1,road.direction)
                    assertTrue(road.duration in 40..158)
                    assertFalse(road.nitro)
                }
            }
            frame.fill(0)
            road.update(frame,348,start+170,0,9)
            assertEquals(0,road.state)
            assertEquals(0,road.direction)
        }
    }

    @Test fun approachingPursuersCanTriggerDrift() {
        val frame=IntArray(160*348)
        fun box(x:Int,y:Int,w:Int,h:Int,c:Int) {
            for(i in x until x+w)for(j in y until y+h)frame[j*160+i]=c
        }
        fun car(x:Int,y:Int) {
            box(x-5,y-7,11,15,0x366fcf)
            box(x-3,y-5,7,11,0xfefeff)
        }
        box(25,295,2,8,0xffffff)
        box(132,295,2,8,0xffffff)
        box(67,290,15,2,0xfad23e)
        box(73,297,12,4,0xffffff)
        box(76,170,8,18,0xfad23e)
        box(76,170,8,2,0xf02013)
        box(76,186,8,2,0xfffdff)
        val road=Road()
        var boost=false
        for(i in 0..15) {
            box(60,103,50,50,0)
            car(72,114+i)
            car(91,127+i)
            val now=1150L+i*33
            road.update(frame,348,now,0,9)
            if(road.nitro) {
                assertEquals(380,road.duration)
                assertFalse(boost)
                boost=true
                road.committed(now,road.direction,road.duration)
            }
        }
        assertTrue(boost)
    }

    @Test fun frontTakesPriorityAndCannotCauseEndlessCircles() {
        for(side in intArrayOf(-1,1)) {
            val road=Road()
            val frame=IntArray(160*348)
            fun box(x:Int,y:Int,w:Int,h:Int,c:Int) {
                for(i in x until x+w)for(j in y until y+h)frame[j*160+i]=c
            }
            fun car(x:Int,y:Int,color:Int) {
                box(x-5,y-7,11,15,color)
                box(x-3,y-5,7,11,0xfefeff)
            }
            var spent=0
            repeat(32) { i ->
                frame.fill(0)
                box(25,295,2,8,0xffffff)
                box(132,295,2,8,0xffffff)
                box(67,290,15,2,0xfad23e)
                box(73,297,12,4,0xffffff)
                box(76,170,9,19,0xfad23e)
                box(76,170,9,3,0xf02013)
                box(76,186,9,3,0xfffdff)
                car(80+side*10,240-i%6,0xe33666)
                car(80,137+i%6,0x366fcf)
                val now=5000L+i*33
                road.update(frame,348,now,0,9)
                if(i>0)assertTrue(road.frontal)
                assertFalse(road.nitro)
                if(i==1)assertEquals(side,road.direction)
                if(road.direction!=0){
                    assertEquals(side,road.direction)
                    assertTrue(road.duration in 40..158)
                    spent+=road.duration
                    road.committed(now,road.direction,road.duration)
                }
            }
            assertTrue(spent in 1..530)
        }
    }

    @Test fun liveNeedsApprovalAndSteersOnlyInMotion() {
        val ctx=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val code=ctx.assets.open("live.js").bufferedReader().use { it.readText() }
        assertTrue(needsDevice(code))
        val flags=mutableListOf<Boolean>()
        val frames=listOf("[]","[1,0,0,0,0,10,false,false,false]","[2,3,-1,158,2,20,true,false,false]",
            "[3,4,0,0,1,10,false,false,false]","[4,3,1,380,2,10,true,true,false]",
            "[5,3,1,380,2,10,false,true,false]","[6,3,-1,1250,1,9,false,false,false]",
            "[7,3,-1,144,2,9,false,false,true]","[8,3,1,144,2,9,true,false,true]","[9,3,1,144,1,9,false,false,true]")
        var i=0
        try {
            Engine().run(code) { name,raw ->
                when(name) {
                    "roadFrame" -> frames.getOrNull(i++) ?: throw Engine.Stop()
                    "roadHold" -> { flags.add(org.json.JSONArray(raw).getBoolean(1));"true" }
                    else -> "null"
                }
            }
        } catch (_:Engine.Stop) {}
        assertEquals(listOf(false,true,false,false,true,false,true,false,false),flags)
    }

    @Test fun blankScreensNeverSteer() {
        val road=Road()
        for(h in listOf(320,348,356)) {
            road.update(IntArray(160*h),h,1000L,0,0)
            assertEquals(0,road.state)
            assertEquals(0,road.direction)
        }
    }

    @Test fun prepareWaitsForExplicitStart() {
        var calls=0
        try {
            Runner.prepare({calls++},"Ready")
            assertEquals(0,calls)
            assertFalse(Runner.busy)
            assertTrue(Runner.startPrepared())
            assertEquals(1,calls)
            Runner.last=null
            assertFalse(Runner.startPrepared())
        } finally { Runner.last=null }
    }

    @Test fun duplicateImportPreservesProject() {
        val root=java.io.File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"import-"+System.nanoTime())
        try {
            val old=java.io.File(root,"ShabGoriz")
            assertTrue(old.mkdirs())
            val next=availableProject(root,"ShabGoriz")
            assertEquals("ShabGoriz-2",next.name)
            assertTrue(old.isDirectory)
            assertFalse(next.exists())
        } finally { root.deleteRecursively() }
    }

    @Test fun saveOnlyAfterConfirmation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val file = java.io.File.createTempFile("draft", ".js", activity.cacheDir)
                try {
                    file.writeText("one")
                    val draft = Draft()
                    draft.bind(file)
                    draft.value = androidx.compose.ui.text.input.TextFieldValue("two")
                    assertTrue(draft.dirty)
                    assertEquals("one", file.readText())
                    draft.discard()
                    assertEquals("one",draft.value.text)
                    draft.value = androidx.compose.ui.text.input.TextFieldValue("three")
                    draft.save(file)
                    assertFalse(draft.dirty)
                    assertEquals("three",file.readText())
                    file.writeText("external")
                    assertTrue(runCatching { draft.save(file) }.isFailure)
                    assertEquals("external",file.readText())
                } finally { file.delete() }
            }
        }
    }

    @Test fun liveGridsAndSteeringLimits() {
        val frame=IntArray(160*348) { it or (0xff shl 24) }
        val grids=SampleGrid.parse(org.json.JSONArray("[[2,3,2,2,4,5]]"),348)
        val data=grids.single().sample(frame)
        assertArrayEquals(intArrayOf(482,486,1282,1286),data)
        assertEquals(1286,org.json.JSONArray(data).getInt(3))
        for(spec in listOf("[[159,0,2,2,1,1]]","[[0,0,160,50,1,1]]","[[0,0,1,2,2,0]]")){
            assertTrue(runCatching { SampleGrid.parse(org.json.JSONArray(spec),348) }.isFailure)
        }
        val geo=doubleArrayOf(80.0,180.0,0.0,4.5,348.0,85.0,510.0,1.0)
        assertTrue(validStroke(geo,-1,85))
        assertFalse(validStroke(geo,-1,86))
        assertTrue(validStroke(geo,1,380))
        assertFalse(validStroke(geo,0,30))
        assertFalse(validStroke(geo,1,159))
        assertFalse(validStroke(geo,1,381))
        geo[7]=0.0
        assertFalse(validStroke(geo,1,380))
        assertFalse(validStroke(Road().geometry(0L),1,120))
        val response=org.json.JSONArray().put(7).put(org.json.JSONArray(geo)).put(org.json.JSONArray(data))
        var sent=""
        val script="var f=roadFrame('scene',[[2,3,2,2,4,5]]); if(f[2][1]===486) roadHold(f[0],true,-1,85,false);"
        assertTrue(needsDevice(script))
        Engine().run(script){ name,args ->
            if(name=="roadFrame")response.toString() else { sent=args; "true" }
        }
        assertEquals("[7,true,-1,85,false]",sent)
    }

    @Test fun preflight() {
        assertTrue(needsDevice("tap (1, 2)"))
        assertTrue(needsDevice("const frame=captureScreen()"))
        assertFalse(needsDevice("console.log(42); sleep(2)"))
    }
    @Test fun launchAndRecreate() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.recreate()
            scenario.onActivity { assertTrue(it.window.decorView.isShown) }
        }
    }
    @Test fun engineOnAndroid() {
        var result=""
        Engine().run("const a=6; log(a*7)") { _,s -> result=s; "null" }
        assertEquals("[42]",result)
    }
    @Test fun visionFixture() {
        val frame=Bitmap.createBitmap(600,180,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(frame)
        canvas.drawColor(Color.WHITE)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.BLACK; textSize=90f }
        canvas.drawText("START 123",30f,120f,paint)
        val template=Bitmap.createBitmap(frame,20,20,180,120)
        var found=false
        matches(frame,template,1.0,.98,false) { x,y,_ ->
            assertEquals(110,x)
            assertEquals(80,y)
            found=true
        }
        assertTrue(found)
        val ocr=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text=Tasks.await(ocr.process(InputImage.fromBitmap(frame,0)),30,TimeUnit.SECONDS)
            assertTrue(text.text,text.text.contains("START"))
        } finally {ocr.close()}
    }
}
