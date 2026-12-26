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
