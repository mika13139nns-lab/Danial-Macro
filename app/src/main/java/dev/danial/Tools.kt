package dev.danial

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import android.graphics.BitmapFactory
import java.io.File

private val keywords = Regex("//[^\n]*|\\b(let|const|var|function|for|while|if|else|return|try|catch|true|false)\\b|\\w+(?=\\()")
class Draft : androidx.lifecycle.ViewModel() {
    private var target: File? = null
    private var saved by mutableStateOf("")
    var value by mutableStateOf(TextFieldValue(""))
    val dirty get() = value.text != saved
    fun bind(file: File) {
        if (target == file) return
        saved = file.readText()
        value = TextFieldValue(saved)
        target = file
    }
    fun discard() { value = TextFieldValue(saved) }
    fun save(file: File) {
        check(target == file && file.readText() == saved) { "File changed on disk" }
        val temp = File.createTempFile(".draft-", ".tmp", file.parentFile)
        try {
            temp.writeText(value.text)
            check(temp.renameTo(file)) { "Cannot replace file" }
            saved = value.text
            Runner.last = null
        } finally { temp.delete() }
    }
}

@Composable fun Editor(draft:Draft,font:Float,fa:Boolean) {
    var value by draft::value
    var extra by remember { mutableStateOf(false) }
    val undo = remember { ArrayDeque<TextFieldValue>() }
    val redo = remember { ArrayDeque<TextFieldValue>() }
    var search by remember { mutableStateOf("") }
    var change by remember { mutableStateOf("") }
    fun edit(v:TextFieldValue,record:Boolean=true) {
        if (value.text!=v.text) {
            Runner.last=null
            if(record) {
                undo.addLast(value)
                if (undo.size>50) undo.removeFirst()
                redo.clear()
            }
        }
        value=v
    }
    fun insert(s:String,replace:Int=0) {
        val start=value.selection.min-replace
        edit(TextFieldValue(value.text.replaceRange(start,value.selection.max,s),TextRange(start+s.length)))
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Strip {
            TextButton({undo.removeLastOrNull()?.let {redo.addLast(value);edit(it,false)}}) {Text("↶")}
            TextButton({redo.removeLastOrNull()?.let {undo.addLast(value);edit(it,false)}}) {Text("↷")}
            TextButton({edit(value.copy(selection=TextRange(0,value.text.length)))}) { Text(if(fa)"انتخاب همه" else "Select all") }
            TextButton({extra=!extra}) { Text(if(fa)"ابزار" else "Tools") }
        }
        if(extra) Strip {
            listOf("()","{}","[]",";","=",".","'","\"","=>","  ").forEach { token ->
                TextButton({insert(token)}) { Text(if(token=="  ") "Tab" else token) }
            }
        }
        val prefix=value.text.take(value.selection.min).takeLastWhile { it.isLetter() }
        if(extra || prefix.length>=2) Strip {
            Engine.functions.split(" ").filter { it.startsWith(prefix,true) }.forEach { fn ->
                SuggestionChip({insert("$fn(",prefix.length)},{Text(fn)})
            }
        }
        val scroll=rememberScrollState()
        val style=TextStyle(fontSize=font.sp,lineHeight=(font+6).sp,fontFamily=FontFamily.Monospace)
        Row(Modifier.fillMaxWidth().height(315.dp).background(MaterialTheme.colorScheme.surface)
            .verticalScroll(scroll).horizontalScroll(rememberScrollState()).padding(8.dp)) {
            Text((1..value.text.count {it=='\n'}+1).joinToString("\n"),style=style,color=MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            androidx.compose.foundation.text.BasicTextField(value,{next ->
                if(next.text.length==value.text.length+1 && next.selection.start>0 &&
                    next.text.getOrNull(next.selection.start-1)=='\n') {
                    val line=value.text.take(value.selection.start).substringAfterLast('\n')
                    insert("\n"+line.takeWhile {it==' '}+if(line.trimEnd().endsWith("{")) "  " else "")
                } else edit(next)
            },Modifier.widthIn(min=300.dp),textStyle=style.copy(color=MaterialTheme.colorScheme.onSurface),
                cursorBrush=SolidColor(MaterialTheme.colorScheme.primary),
                visualTransformation=VisualTransformation { raw ->
                    TransformedText(buildAnnotatedString {
                        append(raw)
                        keywords.findAll(raw.text).forEach { m ->
                            addStyle(SpanStyle(color=if(m.value.startsWith("//")) Color(0xff38ae97) else Color(0xff9674fa)),m.range.first,m.range.last+1)
                        }
                    },OffsetMapping.Identity)
                })
        }
        if(extra) Strip {
            OutlinedTextField(search,{search=it},Modifier.width(120.dp),label={Text(if(fa)"جستجو" else "Find")})
            OutlinedTextField(change,{change=it},Modifier.width(120.dp),label={Text(if(fa)"جایگزین" else "Replace")})
            TextButton({
                val i=value.text.indexOf(search,value.selection.max).takeIf {it>=0} ?: value.text.indexOf(search)
                if(i>=0)value=value.copy(selection=TextRange(i,i+search.length))
            }) {Text("→")}
            TextButton({edit(TextFieldValue(value.text.replace(search,change)))},enabled=search.isNotEmpty()) {Text(if(fa)"همه" else "All")}
        }
    }
}

@Composable fun Library(dir:File,fa:Boolean) {
    var chosen by remember(dir) { mutableStateOf<File?>(null) }
    var point by remember { mutableStateOf("") }
    Text(if(fa)"برای رنگ و مختصات، تصویر را لمس کنید." else "Tap an image to sample coordinates and color.")
    Strip {
        dir.listFiles()?.filter {it.extension=="png"}?.forEach { f ->
            TextButton({chosen=f}) {Text(f.name)}
        }
    }
    chosen?.let { f ->
        val image=remember(f) {
            val options=BitmapFactory.Options().apply {inJustDecodeBounds=true}
            BitmapFactory.decodeFile(f.path,options)
            if(options.outWidth.toLong()*options.outHeight in 1..16000000L) BitmapFactory.decodeFile(f.path) else null
        }
        Text(point)
        if(image!=null) Image(image.asImageBitmap(),f.name,Modifier.fillMaxWidth()
            .aspectRatio(image.width.toFloat()/image.height).pointerInput(image) {
                detectTapGestures {
                    val x=(it.x*image.width/size.width).toInt().coerceIn(0,image.width-1)
                    val y=(it.y*image.height/size.height).toInt().coerceIn(0,image.height-1)
                    point="$x, $y  •  #%06X".format(image.getPixel(x,y) and 0xffffff)
                }
            })
    }
}

@Composable fun Recorder(dir:File,fa:Boolean,open:(File)->Unit) {
    var code by remember {mutableStateOf("")}
    var speed by remember {mutableFloatStateOf(1f)}
    Text(if(fa)"لمس‌ها فقط داخل این کادر ثبت می‌شوند. مختصات نسبت به کادر است." else "Record only in this pad. Uses pad coordinates.")
    Text("× $speed")
    Slider(speed,{speed=it},valueRange=.5f..3f,steps=4)
    Box(Modifier.fillMaxWidth().height(280.dp).background(MaterialTheme.colorScheme.secondaryContainer)
        .pointerInput(speed) {
            var last=0L
            awaitPointerEventScope {
                while(true) {
                    val start=awaitPointerEvent().changes.first()
                    if(!start.changedToDownIgnoreConsumed())continue
                    val origin=start.position
                    start.consume()
                    var end:PointerInputChange
                    do {end=awaitPointerEvent().changes.first();end.consume()} while(end.pressed)
                    val ms=((end.uptimeMillis-start.uptimeMillis)/speed).toLong().coerceAtLeast(1)
                    val xy="${origin.x.toInt()},${origin.y.toInt()}"
                    if(last>0) code+="sleep(${((start.uptimeMillis-last)/speed).toLong()});\n"
                    code+=when {
                        (origin-end.position).getDistance()>12 -> "swipe($xy,${end.position.x.toInt()},${end.position.y.toInt()},$ms);\n"
                        ms>400 -> "longPress($xy,$ms);\n"
                        else -> "tap($xy);\n"
                    }
                    last=end.uptimeMillis
                }
            }
        })
    Button({
        val f=child(dir,"record-${System.currentTimeMillis()}.js")
        f.writeText(code)
        open(f)
    },enabled=code.isNotEmpty()) {Text(if(fa)"ذخیره و ویرایش" else "Save & edit")}
    Text(code)
}
