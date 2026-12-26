package dev.danial

/** One finite stroke per accepted plan. A new frame cannot move its deadline. */
class Pulse(private val control: Control) {
    @Volatile var held=0
        private set
    @Volatile private var restUntil=0L
    private var previous=0
    private var sameAfter=0L
    fun release() {
        // An in-flight stroke already has an Android UP. Never queue another.
        if(held!=0)restUntil=Live.time()+65
    }
    fun request(side:Int,x:Float,y:Float,ms:Int,at:Long,valid:()->Boolean):Boolean {
        if(held!=0 || at<restUntil || (side==previous && at<sameAfter) || !valid())return false
        val span=ms.coerceIn(4,1850)
        held=side
        return try {
            if(!valid() || Live.current?.foreground(control)!=true || !valid())false
            else control.touch(x,y,span.toLong())
        } finally {
            val now=Live.time()
            previous=side
            restUntil=now+if(span>=380)130L else 58L
            sameAfter=now+when {
                span>=1000 -> 700L
                span>=380 -> 360L
                else -> 90L
            }
            held=0
        }
    }
}
