package dev.danial

import kotlin.math.*

/** A read-only position hint. Never use a color match as authorization to change an account. */
internal object AccountMark {
    private fun blue(c:Int):Boolean {
        val r=c shr 16 and 255; val g=c shr 8 and 255; val b=c and 255
        return r in 12..162 && g in 106..210 && b in 186..255 && g-r>37 && b-g>21
    }
    private fun white(c:Int) = (c shr 16 and 255)>224 && (c shr 8 and 255)>224 && (c and 255)>224
    private fun light(c:Int):Boolean {
        val r=c shr 16 and 255; val g=c shr 8 and 255; val b=c and 255
        return r in 188..237 && g in 214..249 && b>=243 && g-r>=8 && b-g>=5
    }
    private fun cherry(h:Int, sample:(Int,Int)->Int):Int? {
        val runs=mutableListOf<Int>()
        var first=-1
        for (y in 85..h-54) {
            val tinted = listOf(112,122,450,464,478).count { light(sample(it,y)) } >= 3
            if (tinted && first<0) first=y
            if (!tinted && first>=0) {
                if (y-first in 38..80) {
                    val mid=(first+y)/2
                    if ((37..54).any { light(sample(it,mid)) || blue(sample(it,mid)) } &&
                        (490..530).count { blue(sample(it,mid)) } >= 6) runs+=mid
                }
                first=-1
            }
        }
        return runs.singleOrNull()
    }

    private val circle=List(32) { i -> cos(PI*i/16) to sin(PI*i/16) }
    private fun nice(h:Int,sample:(Int,Int)->Int):Int? {
        val hits=mutableListOf<Int>()
        // Width and offsets are relative to the reference portrait, not physical tap coordinates.
        for (y in 92..h-85 step 2) {
            for (x in 211..251 step 2) {
                if (!white(sample(x+32,y)) || !white(sample(x-32,y))) continue
                for (radius in 22..28) {
                    if (!blue(sample(x-radius,y)) || !blue(sample(x+radius,y))) continue
                    var rim=0; var gap=0; var outside=0
                    for ((dx,dy) in circle) {
                        fun at(r:Int)=sample(x+(dx*r).roundToInt(),y+(dy*r).roundToInt())
                        if (blue(at(radius)) || blue(at(radius+1))) rim++
                        if (white(at(radius-2)) || white(at(radius-3))) gap++
                        if (white(at(radius+4))) outside++
                    }
                    if(rim>=23 && gap>=21 && outside>=23) {
                        if (hits.isNotEmpty() && abs(hits.first()-y)>15) return null
                        hits+=y
                    }
                }
            }
        }
        return if (hits.isEmpty()) null else hits.average().roundToInt()
    }
    fun percent(client:String,w:Int,h:Int,read:(Int,Int)->Int):Int? {
        if(w<300 || h.toDouble()/w !in 1.65..2.55) return null
        val scale=w/589.0
        val height=(h/scale).toInt()
        fun sample(x:Int,y:Int)=read((x*scale).roundToInt(),(y*scale).roundToInt())
        val y = when(client) {
            "Nicegram" -> nice(height,::sample)
            "Cherrygram" -> cherry(height,::sample)
            else -> null
        } ?: return null
        return (y*100.0/height).roundToInt()
    }
}

internal fun currentMark(service:Control):Int? {
    val root=service.rootInActiveWindow ?: return null
    val pkg=root.packageName?.toString() ?: return null
    val client=DraftRules.client(pkg) ?: return null
    val frame=service.screen()
    try {
        val fresh=service.rootInActiveWindow ?: return null
        if(fresh.windowId!=root.windowId || fresh.packageName?.toString()!=pkg) return null
        return AccountMark.percent(client,frame.width,frame.height,frame::getPixel)
    } finally { frame.recycle() }
}
