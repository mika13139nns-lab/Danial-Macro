package dev.danial

import org.json.JSONArray

/** Normalized row-major RGB samples, requested only for a live driving session. */
internal data class SampleGrid(val x:Int,val y:Int,val cols:Int,val rows:Int,val dx:Int,val dy:Int) {
    fun sample(frame:IntArray):IntArray {
        require(x+(cols-1)*dx<160 && y+(rows-1)*dy<frame.size/160) { "Grid outside frame" }
        val values=IntArray(cols*rows)
        var k=0
        for(j in 0 until rows){
            var i=(y+j*dy)*160+x
            repeat(cols){values[k++]=frame[i] and 0xffffff;i+=dx}
        }
        return values
    }
    companion object {
        fun parse(input:JSONArray?,height:Int):List<SampleGrid> {
            if(input==null)return emptyList()
            require(input.length()<=8 && height in 245..400)
            var remaining=5000
            return List(input.length()){ i ->
                val a=input.getJSONArray(i)
                require(a.length()==6)
                val g=SampleGrid(a.getInt(0),a.getInt(1),a.getInt(2),a.getInt(3),a.getInt(4),a.getInt(5))
                with(g){
                    require(x in 0..159 && y in 0 until height && cols in 1..160 && rows in 1..height &&
                        dx in 1..160 && dy in 1..height && x+(cols-1)*dx<160 && y+(rows-1)*dy<height)
                    remaining-=cols*rows
                    require(remaining>=0) { "At most 5000 samples" }
                }
                g
            }
        }
    }
}

internal fun validStroke(geometry:DoubleArray,side:Int,ms:Int):Boolean {
    if(geometry.size<8 || (side!=-1 && side!=1))return false
    if(ms !in 4..158 && !(ms==380 && geometry[7]==1.0))return false
    return geometry[if(side<0)5 else 6]>=ms
}
