package dev.danial

import android.graphics.*
import org.json.*
import org.opencv.android.*
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private val reader by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
private val loaded by lazy { OpenCVLoader.initLocal() }

fun similar(a: Int,b: Int,tolerance: Int) =
    abs((a and 255)-(b and 255))<=tolerance &&
    abs(((a shr 8) and 255)-((b shr 8) and 255))<=tolerance &&
    abs(((a shr 16) and 255)-((b shr 16) and 255))<=tolerance

fun matches(frame: Bitmap, pattern: Bitmap, scale: Double, threshold: Double,
            all: Boolean, emit: (Int,Int,Double)->Unit) {
    check(loaded)
    require(scale in 0.1..5.0 && threshold in 0.0..1.0)
    val src = Mat()
    val raw = Mat()
    val tpl = Mat()
    val scores = Mat()
    try {
        Utils.bitmapToMat(frame,src)
        Utils.bitmapToMat(pattern,raw)
        if (raw.width()*scale>src.width() || raw.height()*scale>src.height()) return
        Imgproc.resize(raw,tpl,Size(),scale,scale)
        Imgproc.matchTemplate(src,tpl,scores,Imgproc.TM_SQDIFF_NORMED)
        do {
            val peak = Core.minMaxLoc(scores)
            if (1-peak.minVal<threshold) break
            val p = peak.minLoc
            val w = tpl.width()/2
            val h = tpl.height()/2
            emit(p.x.toInt()+w,p.y.toInt()+h,1-peak.minVal)
            Imgproc.rectangle(scores,org.opencv.core.Point(p.x-w,p.y-h),
                org.opencv.core.Point(p.x+w,p.y+h),Scalar(2.0),-1)
        } while (all && !Thread.currentThread().isInterrupted)
    } finally { listOf(src,raw,tpl,scores).forEach { it.release() } }
}

fun vision(s: Control,dir: File,name: String,a: JSONArray,default: Double,js: Engine): Any? {
    val wait = name.startsWith("wait")
    val opts = a.optJSONObject(if (wait) 2 else if (name=="recognizeText") 0 else 1) ?: JSONObject()
    val start = android.os.SystemClock.elapsedRealtime()
    val all = name.startsWith("findAll") || name=="recognizeText"
    while (true) {
        js.checkRun()
        val screen = s.screen()
        val region = opts.optJSONArray("region")
        val x = region?.getInt(0) ?: 0
        val y = region?.getInt(1) ?: 0
        val frame = if (region==null) screen else Bitmap.createBitmap(screen,x,y,region.getInt(2),region.getInt(3))
        val hits = JSONArray()
        fun add(i:Int,j:Int,score:Double=1.0,text:String?=null) {
            require(hits.length()<10000) { "Narrow region" }
            hits.put(JSONObject().put("x",x+i).put("y",y+j).put("confidence",score).put("text",text))
        }
        try {
            when {
                name=="captureScreen" -> {
                    val file = child(dir,a.optString(0,"screen-${System.currentTimeMillis()}.png"),"png")
                    require(file.createNewFile())
                    file.outputStream().use { check(frame.compress(Bitmap.CompressFormat.PNG,100,it)) }
                    return file.name
                }
                name=="getPixelColor" -> return "#%06X".format(screen.getPixel(a.getInt(0),a.getInt(1)) and 0xffffff)
                name.contains("Color") -> {
                    val rgb = a.optJSONArray(0)
                    val target = if (rgb==null) Color.parseColor(a.getString(0))
                        else Color.rgb(rgb.getInt(0),rgb.getInt(1),rgb.getInt(2))
                    val tolerance=opts.optInt("tolerance",0)
                    val row = IntArray(frame.width)
                    outer@ for (j in 0 until frame.height) {
                        js.checkRun()
                        frame.getPixels(row,0,row.size,0,j,row.size,1)
                        for (i in row.indices) if (similar(row[i],target,tolerance)) {
                            add(i,j)
                            if (!all) break@outer
                        }
                    }
                }
                name.contains("Image") -> {
                    val path = child(dir,a.getString(0),"png").path
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(path,bounds)
                    require(bounds.outWidth.toLong()*bounds.outHeight in 1..16000000L)
                    val template = BitmapFactory.decodeFile(path) ?: error("PNG")
                    try {
                        matches(frame,template,opts.optDouble("scale",1.0),opts.optDouble("threshold",default),all) {
                            i,j,v -> add(i,j,v)
                        }
                    } finally { template.recycle() }
                }
                else -> {
                    val text = Tasks.await(reader.process(InputImage.fromBitmap(frame,0)),15,TimeUnit.SECONDS)
                    for (block in text.textBlocks) for (line in block.lines) {
                        if (all || line.text.contains(a.getString(0),true))
                            line.boundingBox?.let { add(it.centerX(),it.centerY(),line.confidence.toDouble(),line.text) }
                    }
                }
            }
        } finally { frame.recycle(); if (frame!==screen) screen.recycle() }
        js.checkRun()
        val first = hits.optJSONObject(0)
        if (all) return hits
        if (name.startsWith("click")) return first!=null && s.touch(first.getInt("x").toFloat(),first.getInt("y").toFloat())
        val gone = name=="waitImageDisappear"
        if (gone && first==null) return true
        if (!gone && (first!=null || !wait)) return first
        if (android.os.SystemClock.elapsedRealtime()-start>=a.getLong(1)) return if (gone) false else null
        Thread.sleep(550)
    }
}
