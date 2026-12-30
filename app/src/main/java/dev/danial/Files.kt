package dev.danial

import java.io.*
import java.util.zip.*

fun child(dir: File, name: String, ext: String? = null): File {
    require(name.isNotBlank() && name.length<=120 && !name.startsWith(".") &&
        '/' !in name && '\\' !in name && (ext==null || name.endsWith(".$ext")))
    return File(dir,name)
}

fun availableProject(root: File, name: String): File {
    var dest=child(root,name)
    var index=2
    while(dest.exists()) {
        val suffix="-$index"
        dest=child(root,name.take(120-suffix.length)+suffix)
        index++
    }
    return dest
}

fun pack(dir: File, stream: OutputStream) {
    ZipOutputStream(stream).use { zip ->
        dir.listFiles()!!.filter { it.isFile && it.extension in listOf("js","png") }.forEach {
            zip.putNextEntry(ZipEntry(it.name))
            it.inputStream().use { input -> input.copyTo(zip) }
            zip.closeEntry()
        }
    }
}

fun unpack(dir: File, stream: InputStream) {
    // ZipInputStream alone can silently accept a truncated archive.
    val source = File.createTempFile(".import-", ".zip", dir.parentFile)
    try {
        source.outputStream().use { output ->
            val buffer = ByteArray(8192)
            var size = 0L
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                size += n
                require(size <= 110_000_000)
                output.write(buffer, 0, n)
            }
        }
        ZipFile(source).use { archive ->
            val entries = archive.entries().asSequence().associateBy { it.name }
            require(entries.size == archive.size())
            extract(dir, source, entries)
        }
    } finally {
        source.delete()
    }
}

private fun extract(dir: File, source: File, entries: Map<String, ZipEntry>) {
    check(dir.mkdir()) { "Cannot create project folder" }
    try {
        ZipInputStream(source.inputStream().buffered()).use { zip ->
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val entry = zip.nextEntry ?: break
                val dest = child(dir,entry.name)
                val expected = requireNotNull(entries[entry.name])
                require(dest.extension in listOf("js","png") && dest.createNewFile())
                dest.outputStream().use { out ->
                    while (true) {
                        val n = zip.read(buf)
                        if (n<0) break
                        total += n
                        require(total<=100_000_000 && (dest.extension!="js" || dest.length()+n<=4_000_000))
                        out.write(buf,0,n)
                    }
                }
                require(entry.crc == expected.crc && dest.length() == expected.size)
            }
            require(dir.listFiles()!!.size == entries.size)
            require(dir.listFiles()!!.any { it.extension=="js" })
        }
    } catch (t: Throwable) {
        dir.deleteRecursively()
        throw t
    }
}
