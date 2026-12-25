package dev.danial

import android.content.Intent
import android.provider.Settings
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContent { Studio() }
    }
}

@Composable fun Strip(content: @Composable RowScope.()->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement=Arrangement.spacedBy(6.dp),content=content)
}

@Composable fun Studio() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("studio",0) }
    val root = remember { File(ctx.filesDir,"studio").apply { mkdirs() } }
    var fa by remember { mutableStateOf(prefs.getBoolean("fa",true)) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark",true)) }
    var font by remember { mutableFloatStateOf(prefs.getFloat("font",15f)) }
    var delay by remember { mutableFloatStateOf(prefs.getFloat("delay",0f)) }
    var threshold by remember { mutableFloatStateOf(prefs.getFloat("score",0.9f)) }
    fun t(p:String,e:String) = if(fa) p else e
    var page by rememberSaveable { mutableIntStateOf(0) }
    var version by remember { mutableIntStateOf(0) }
    var project by remember { mutableStateOf(prefs.getString("project",null) ?: "Studio") }
    var filename by remember { mutableStateOf(prefs.getString("file",null) ?: "main.js") }
    val dir = remember(project,version) { child(root,project).apply { mkdirs() } }
    val file = remember(dir,filename,version) { child(dir,filename,"js").apply {
        if (createNewFile()) writeText("const greeting = 'makro-god';\nconsole.log(greeting);\n")
    } }
    SideEffect { Runner.selected=dir }
    var error by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf(false) }
    var control by remember { mutableStateOf(false) }
    var chat by remember { mutableStateOf(false) }
    var modules by remember {mutableStateOf(false)}
    var online by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var delete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun guard(block:()->Unit) {
        runCatching(block).onFailure { error=it.message ?: "Error" }
    }
    fun open(f:File) {
        filename=f.name
        project=f.parentFile!!.name
        prefs.edit().putString("project",project).putString("file",filename).apply()
        name=""
        page=2
        version++
        Runner.last=null
    }
    val save = rememberLauncherForActivityResult(CreateDocument("application/zip")) { uri ->
        if(uri!=null) scope.launch {
            runCatching { withContext(Dispatchers.IO) { pack(dir,ctx.contentResolver.openOutputStream(uri)!!) } }
                .onFailure { error=it.toString() }
        }
    }
    val load = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            runCatching {
                val f = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)!!.use { input ->
                        if (name.endsWith(".js") || name.endsWith(".png")) {
                            val dest=child(dir,name)
                            check(dest.createNewFile())
                            try { dest.outputStream().use { input.copyTo(it) } }
                            catch (e:Exception) { dest.delete(); throw e }
                            if(name.endsWith(".js")) dest else file
                        } else {
                            val folder=child(root,name)
                            unpack(folder,input)
                            File(folder,"main.js").takeIf { it.isFile } ?: folder.listFiles()!!.first { it.extension=="js" }
                        }
                    }
                }
                open(f)
            }.onFailure { error=it.toString() }
        }
    }
    val tabs=listOf(t("خانه","Home"),t("پروژه‌ها","Projects"),t("کدنویسی","Editor"),
        t("تصاویر","Images"),t("ضبط","Record"),t("گزارش","Activity"),t("راهنما","Guide"),t("تنظیمات","Settings"))
    LaunchedEffect(Unit) { while(true) { Runner.tick(); kotlinx.coroutines.delay(1000L) } }
    CompositionLocalProvider(LocalLayoutDirection provides if(fa) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        MaterialTheme(colorScheme=if(dark) darkColorScheme(background=Color(0xff0c1020),
            primary=Color(0xffabbaff),surface=Color(0xff151b32),secondaryContainer=Color(0xff323357))
            else lightColorScheme(primary=Color(0xff513ac8))) {
            Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal=14.dp)
                    .verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xff294ac4),
                        Color(0xff693ab8))),RoundedCornerShape(22.dp)).padding(16.dp),
                        horizontalArrangement=Arrangement.SpaceBetween) {
                        Column {
                            Text("makro-god",style=MaterialTheme.typography.titleLarge,color=Color.White)
                            Text("$project  /  $filename",color=Color.White)
                        }
                        Text("${Runner.status}  ${Runner.seconds}s",color=Color.White)
                    }
                    Strip {
                        tabs.forEachIndexed { i,label -> FilterChip(page==i,{page=i},{Text(label)}) }
                    }
                    Strip {
                        Button({control=false;online=false;modules=false;chat=false;ask=true}) { Text(t("▶ اجرا","▶ Run")) }
                        FilledTonalButton({Runner.pause()}) { Text(t("مکث / ادامه","Pause / resume")) }
                        Button({Runner.stop()},colors=ButtonDefaults.buttonColors(containerColor=Color(0xffb32c53))) { Text(t("توقف","Stop")) }
                    }
                    if(error.isNotEmpty()) TextButton({error=""}) { Text(error,color=MaterialTheme.colorScheme.error) }
                    when(page) {
                        0 -> {
                            Text(t("فضای کار","Workspace"),style=MaterialTheme.typography.headlineMedium)
                            listOf(2,1,3,4,7).forEach { n ->
                                Card(onClick={page=n},modifier=Modifier.fillMaxWidth()) {
                                    Text("0$n     "+tabs[n],Modifier.padding(20.dp),style=MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                        1 -> {
                            OutlinedTextField(name,{name=it},label={Text(t("نام جدید یا جستجو","New name or search"))})
                            Strip {
                                Button({guard { val d=child(root,name); check(d.mkdir());open(child(d,"main.js")) }}) { Text(t("پروژه جدید","New project")) }
                                Button({guard { val f=child(dir,name,"js");check(f.createNewFile());open(f) }}) { Text("+ JS") }
                                Button({guard { val d=child(root,name);check(!d.exists() && dir.renameTo(d));open(File(d,filename)) }}) { Text(t("تغییر نام","Rename")) }
                                Button({guard { val d=child(root,name);check(!d.exists() && dir.copyRecursively(d));open(File(d,filename)) }}) { Text(t("کپی","Copy")) }
                                TextButton({delete=true}) { Text(t("حذف","Delete")) }
                            }
                            Text(t("برای ورود JS یا PNG نام با پسوند و برای ZIP نام پروژه را بنویسید.","Enter a .js or .png filename, or a project name for ZIP."))
                            Strip {
                                Button({load.launch(arrayOf("*/*"))},enabled=name.isNotBlank()) { Text(t("ورود","Import")) }
                                Button({save.launch("$project.zip")}) { Text(t("خروجی ZIP","Export ZIP")) }
                            }
                            key(version) {
                                root.listFiles()?.sortedBy { it.name }?.filter { it.name.contains(name,true) }?.forEach { d ->
                                    Text(d.name,style=MaterialTheme.typography.titleMedium)
                                    Strip { d.listFiles()?.filter { it.extension=="js" }?.forEach { f ->
                                        FilledTonalButton({open(f)}) { Text(f.name) }
                                    } }
                                }
                            }
                        }
                        2 -> key(file) { Editor(file,font,fa) {error=it} }
                        3 -> Library(dir,fa)
                        4 -> Recorder(dir,fa,::open)
                        5 -> Text(Runner.history,fontFamily=FontFamily.Monospace)
                        6 -> {
                            Text(t("نمونه‌ها را در فایل جدید اجرا کنید. راهنمای کامل در README است.","Run examples in a new file. See README for contracts."))
                            listOf("console.log(getScreenSize());","sleep(3000); console.log(captureScreen());",
                                "sleep(3000); console.log(recognizeText());","sleep(3000); console.log(getPixelColor(40,100));",
                                "sleep(3000); clickText('Start');").forEach { sample ->
                                TextButton({guard {
                                    val f=child(dir,"example-${System.currentTimeMillis()}.js")
                                    f.writeText(sample); open(f)
                                }}) { Text(sample) }
                            }
                            Text(Engine.functions.replace(" ","  •  "))
                        }
                        7 -> {
                            Strip {
                                Button({fa=!fa;prefs.edit().putBoolean("fa",fa).apply()}) {Text("فارسی / EN")}
                                Button({dark=!dark;prefs.edit().putBoolean("dark",dark).apply()}) {Text(t("تغییر تم","Theme"))}
                            }
                            Text(t("دسترسی‌پذیری برای لمس، خواندن و عکس صفحه و پنل شناور است. فقط کد مطمئن اجرا کنید.","Accessibility enables gestures, reading, screenshots and the overlay. Run trusted code only."))
                            Button({ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))}) { Text(t("مجوز دسترسی‌پذیری","Accessibility")) }
                            Button({guard { checkNotNull(Control.current).panel(true) }}) { Text(t("نمایش پنل شناور","Show floating panel")) }
                            Text(t("اندازه قلم","Font")+"  ${font.toInt()}")
                            Slider(font,{font=it},valueRange=10f..26f,onValueChangeFinished={prefs.edit().putFloat("font",font).apply()})
                            Text(t("تأخیر","Delay")+"  ${delay.toInt()} ms")
                            Slider(delay,{delay=it},valueRange=0f..2000f,onValueChangeFinished={prefs.edit().putFloat("delay",delay).apply()})
                            Text(t("شباهت","Similarity")+"  ${(threshold*100).toInt()}%")
                            Slider(threshold,{threshold=it},valueRange=.5f..1f,onValueChangeFinished={prefs.edit().putFloat("score",threshold).apply()})
                            ApiSettings(fa)
                            Text("makro-god 0.1.2")
                        }
                    }
                    if(page==2 || page==5) {
                        Text(t("کنسول","Console"),color=MaterialTheme.colorScheme.primary)
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(Runner.output,fontFamily=FontFamily.Monospace,modifier=Modifier.fillMaxWidth().heightIn(80.dp,240.dp).verticalScroll(rememberScrollState()))
                        }
                    }
                }
            }
            if(ask) AlertDialog(onDismissRequest={ask=false},title={Text(filename)},text={
                Column {
                    Text(t("اجازه برای این اجرا و تکرار از پنل. کد ناشناس می‌تواند اطلاعات شما را بخواند یا ارسال کند.","Allow this run and panel replay. Untrusted code may read or send data."))
                    Row { Checkbox(control,{control=it});Text(t("کنترل و خواندن صفحه و تصاویر پروژه","Device, capture and project images")) }
                    Row { Checkbox(modules,{modules=it});Text(t("خواندن فایل‌های JS همین پروژه","Read JS modules in this project")) }
                    Row { Checkbox(online,{online=it});Text(t("ارسال داده به اینترنت","Send data via HTTPS")) }
                    if(online) Row { Checkbox(chat,{chat=it});Text(t("استفاده از کلید API","Use configured chat key")) }
                }
            },confirmButton={ Button({
                val d=control
                val n=online
                val allowRead=modules
                val vault=if(n && chat) Vault(ctx.applicationContext) else null
                val source=file.readText()
                Runner.last={ if(file.exists() && file.readText()==source) Runner.start(file,source,d,n,delay.toLong(),threshold.toDouble(),vault,allowRead) }
                Runner.last?.invoke()
                ask=false
            }) {Text(t("اجرا","Run"))} })
            if(delete) AlertDialog(onDismissRequest={delete=false},title={Text(t("حذف پروژه؟","Delete project?")+" $project")},
                confirmButton={Button({delete=false;guard {
                    check(dir.deleteRecursively())
                    open(root.listFiles()?.flatMap { it.listFiles().orEmpty().toList() }?.firstOrNull { it.extension=="js" }
                        ?: File(root,"Studio/main.js"))
                    version++
                }}) {Text(t("حذف","Delete"))}})
        }
    }
}
