package dev.danial

import org.junit.Test
import org.junit.Assert.*
import java.io.*
import java.util.concurrent.*
import kotlin.concurrent.thread
import java.util.zip.*

class CoreTest {
    @Test fun language() {
        var out = ""
        Engine().run("const a=[1,2,3]; let n=0; for(let i=0;i<a.length;i++) n+=a[i]; console.log(n,typeof java,typeof Packages)") { _,args -> out=args; "null" }
        assertEquals("""[6,"undefined","undefined"]""",out)
    }
    @Test fun errors() {
        val e = assertThrows(org.mozilla.javascript.RhinoException::class.java) {
            Engine().run("\nthrow Error('bad')") { _,_ -> "null" }
        }
        assertEquals(2,e.lineNumber())
    }
    @Test fun interrupt() {
        val ready = CountDownLatch(1)
        val js = Engine()
        val done = CountDownLatch(1)
        val worker = thread(isDaemon=true) {
            try { js.run("log(1); while(true){}") { _,_ -> ready.countDown(); "null" } }
            catch (e: Engine.Stop) { done.countDown() }
        }
        assertTrue(ready.await(3,TimeUnit.SECONDS))
        Thread.sleep(80)
        js.stop()
        worker.join(1000)
        assertEquals(0L,done.count)
    }
    @Test fun colors() {
        assertTrue(similar(0xff0000,0xfe0101,1))
        assertFalse(similar(0xff0000,0xfe0101,0))
    }
    @Test fun incompleteZipIsRejected() {
        val root = kotlin.io.path.createTempDirectory().toFile()
        try {
            child(root,"main.js").writeText("log(1)")
            val bytes = ByteArrayOutputStream()
            pack(root,bytes)
            val copy = File(root,"copy")
            val truncated = bytes.toByteArray().copyOf(bytes.size()-22)
            assertThrows(IOException::class.java) { unpack(copy,truncated.inputStream()) }
            assertFalse(copy.exists())
            assertEquals(listOf("main.js"), root.list()!!.toList())
        } finally { root.deleteRecursively() }
    }
    @Test fun archive() {
        val root = kotlin.io.path.createTempDirectory().toFile()
        child(root,"main.js").writeText("home()")
        child(root,"lib.js").writeText("module.exports=42")
        val bytes = ByteArrayOutputStream()
        pack(root,bytes)
        val copy = File(root,"copy")
        unpack(copy,bytes.toByteArray().inputStream())
        assertEquals("home()",File(copy,"main.js").readText())
        assertEquals("module.exports=42", File(copy,"lib.js").readText())
        val bad = ByteArrayOutputStream()
        ZipOutputStream(bad).use { it.putNextEntry(ZipEntry("../main.js")) }
        assertThrows(IllegalArgumentException::class.java) { unpack(File(root,"bad"),bad.toByteArray().inputStream()) }
        assertEquals("home()",File(root,"main.js").readText())
        root.deleteRecursively()
    }
}
