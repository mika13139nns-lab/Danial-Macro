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
    private var homeRequest by mutableIntStateOf(0)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if(intent.action=="dev.danial.SHOW_HOME") homeRequest++
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val draft=androidx.lifecycle.ViewModelProvider(this)[Draft::class.java]
        setContent { Studio(draft,homeRequest) }
    }
}

@Composable fun Strip(content: @Composable RowScope.()->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement=Arrangement.spacedBy(6.dp),content=content)
}

@Composable fun Studio(draft:Draft,homeRequest:Int) {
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
    if(page==2) draft.bind(file)
    SideEffect { Runner.selected=dir }
    var error by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf(Control.connected(ctx)) }
    var showing by remember { mutableStateOf(Control.current?.showing==true) }
    var chat by remember { mutableStateOf(false) }
    var modules by remember {mutableStateOf(false)}
    var online by remember { mutableStateOf(false) }
    var liveRequested by remember { mutableStateOf(false) }
    var required by remember { mutableStateOf(false) }
    var localAssistant by remember { mutableStateOf(false) }
    var control by remember { mutableStateOf(false) }
    var saveDialog by remember { mutableStateOf(false) }
    var pending by remember { mutableIntStateOf(-1) }
    var more by rememberSaveable { mutableStateOf(false) }
    var permissions by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    fun refresh() {
        connected=Control.connected(ctx)
        showing=Control.current?.showing==true
    }
    fun settings() {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .onFailure { error=it.toString() }
    }
    fun togglePanel() {
        refresh()
        if(!connected) { showSettings=true;return }
        runCatching { checkNotNull(Control.current).panel(!showing);refresh() }
            .onFailure { error=it.toString() }
    }
    fun review(target:File) {
        refresh()
        val script=target.readText()
        liveRequested=script.contains("roadFrame")
        localAssistant=script.contains("draftAssistant")
        required=liveRequested || localAssistant || needsDevice(script)
        control=false
        permissions=false;modules=false;online=false;chat=false
        ask=true
    }
    fun navigate(next:Int) {
        if(page==2 && draft.dirty) { pending=next;saveDialog=true;return }
        if(next>=0) page=next
        if(next == -2) review(file)
    }
    BackHandler(enabled=page!=0) { navigate(0) }
    LaunchedEffect(homeRequest) {
        if(homeRequest>0) { ask=false; navigate(0) }
    }
    DisposableEffect(ctx) {
        val life=(ctx as ComponentActivity).lifecycle
        val observer=androidx.lifecycle.LifecycleEventObserver { _,event ->
            if(event==androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh()
        }
        life.addObserver(observer)
        onDispose { life.removeObserver(observer) }
    }
    var name by remember { mutableStateOf("") }
    var delete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun guard(block:()->Unit) {
        error=""
        runCatching(block).onFailure { error=it.message ?: "Error" }
    }
    fun open(f:File) {
        if(!Runner.busy) Live.end()
        error=""
        draft.bind(f)
        filename=f.name
        project=f.parentFile!!.name
        prefs.edit().putString("project",project).putString("file",filename).apply()
        name=""
        page=2
        version++
        Runner.last=null
    }
    var waiting by remember { mutableStateOf<(() -> Unit)?>(null) }
    val capturePermission=rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val action=waiting
        waiting=null
        val data=result.data
        if(result.resultCode==android.app.Activity.RESULT_OK && data!=null && action!=null && Control.connected(ctx)) {
            guard {
                Runner.prepare(action,t("در بازی «شروع اسکریپت» را بزنید.","Tap Start script inside the target app."))
                try {
                    checkNotNull(ctx.startForegroundService(Intent(ctx,Live::class.java).putExtra("grant",data)))
                } catch(e:Exception) {
                    Runner.last=null
                    throw e
                }
            }
        } else error=t("تصویر فعال نشد. دسترسی‌پذیری و مجوز تصویر را بررسی کنید.","Check screen consent and accessibility.")
    }
    val save = rememberLauncherForActivityResult(CreateDocument("application/zip")) { uri ->
        if(uri!=null) scope.launch {
            runCatching { withContext(Dispatchers.IO) { pack(dir,ctx.contentResolver.openOutputStream(uri)!!) } }
                .onFailure { error=it.toString() }
        }
    }
    var quick by rememberSaveable { mutableStateOf(false) }
    val load = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            val fast=quick
            val chosen=if(fast) "Import" else name
            quick=false
            runCatching {
                val f = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)!!.use { input ->
                        if (chosen.endsWith(".js") || chosen.endsWith(".png")) {
                            val dest=child(dir,chosen)
                            check(dest.createNewFile()) { t("اسم فایل تکراری است. نام دیگری بدهید.","File exists. Choose a different name.") }
                            try { dest.outputStream().use { input.copyTo(it) } }
                            catch (e:Exception) { dest.delete(); throw e }
                            if(chosen.endsWith(".js")) dest else file
                        } else {
                            val folder=availableProject(root,chosen.trim())
                            unpack(folder,input)
                            File(folder,"main.js").takeIf { it.isFile } ?: folder.listFiles()!!.first { it.extension=="js" }
                        }
                    }
                }
                open(f)
                if(fast) review(f)
            }.onFailure { error=it.toString() }
        }
    }
    val tabs=listOf(t("خانه","Home"),t("پروژه‌ها","Projects"),t("کدنویسی","Editor"),
        t("تصاویر","Images"),t("ضبط","Record"),t("گزارش","Activity"),t("راهنما","Guide"),t("تنظیمات","Settings"))
    LaunchedEffect(Unit) { while(true) { Runner.tick(); refresh(); kotlinx.coroutines.delay(900L) } }
    CompositionLocalProvider(LocalLayoutDirection provides if(fa) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        MaterialTheme(colorScheme=if(dark) darkColorScheme(background=Color(0xff0c1020),
            primary=Color(0xffabbaff),surface=Color(0xff151b32),secondaryContainer=Color(0xff323357))
            else lightColorScheme(primary=Color(0xff513ac8))) {
            Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal=14.dp)
                    .verticalScroll(key(page) { rememberScrollState() }),verticalArrangement=Arrangement.spacedBy(8.dp)) {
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
                    if(page!=0) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        TextButton({navigate(0)}) {Text("⌂  "+tabs[0])}
                        Text(tabs[page],Modifier.padding(top=10.dp),style=MaterialTheme.typography.titleMedium)
                        if(page==2) Button({ pending=-1;saveDialog=true },enabled=draft.dirty) {
                            Text(if(draft.dirty)t("ذخیره","Save") else t("ذخیره شد","Saved"))
                        }
                    }
                    if(Runner.busy) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({Runner.pause()},Modifier.weight(1f)) {
                            Text(if(Runner.status=="Paused")t("ادامه","Resume") else t("مکث","Pause"))
                        }
                        Button({Runner.stop()},Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=Color(0xffb32c53))) { Text(if(Live.current!=null)t("قطع اشتراک","End sharing") else t("توقف","Stop")) }
                    } else if(page==0 || page==2 || page==5) {
                        Button({guard { navigate(-2) }},Modifier.fillMaxWidth()) { Text(t("آماده‌سازی / اجرا","Prepare / run")) }
                    }
                    if(!Runner.busy && Runner.last!=null) {
                        Text(t("در برنامهٔ مقصد، ☰ و بعد «شروع اسکریپت» را بزنید.",
                            "In the target app, tap ☰ then Start script."),color=MaterialTheme.colorScheme.primary)
                    }
                    if(error.isNotEmpty()) TextButton({error=""}) { Text(error,color=MaterialTheme.colorScheme.error) }
                    when(page) {
                        0 -> {
                            FilledTonalButton({
                                quick=true
                                load.launch(arrayOf("*/*"))
                            },Modifier.fillMaxWidth(),enabled=!Runner.busy) {
                                Text(t("ورود سریع ZIP و آماده‌سازی","Import ZIP and prepare"))
                            }
                            Button({ guard {
                                val code=ctx.assets.open("live.js").bufferedReader().use{it.readText()}
                                val existing=File(root,"Live/main.js")
                                val target=if(existing.isFile && existing.readText()==code) existing else {
                                    val folder=availableProject(root,"Live")
                                    check(folder.mkdir())
                                    File(folder,"main.js").apply { writeText(code) }
                                }
                                open(target)
                            } },Modifier.fillMaxWidth(),enabled=!Runner.busy) { Text(t("رانندگی زنده","Live driving")) }
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp)) {
                                    Text(if(connected)t("✓  دسترسی‌پذیری متصل است","✓ Accessibility connected")
                                        else t("دسترسی‌پذیری قطع است","Accessibility disconnected"),
                                        color=if(connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                                    TextButton({settings()}) { Text(t("تنظیمات دسترسی‌پذیری","Accessibility settings")) }
                                    FilledTonalButton({togglePanel()},Modifier.fillMaxWidth()) {
                                        Text(if(showing)t("بستن منوی شناور","Hide floating menu") else t("نمایش منوی شناور","Show floating menu"))
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                for(n in listOf(2,1)) FilledTonalButton({navigate(n)},Modifier.weight(1f)) { Text(tabs[n]) }
                            }
                            OutlinedButton({more=!more},Modifier.fillMaxWidth()) {
                                Text(if(more)t("بستن ابزارها","Hide tools") else t("ابزارها و تنظیمات","Tools and settings"))
                            }
                            if(more) for(n in listOf(3,4,5,6,7)) {
                                TextButton({navigate(n)},Modifier.fillMaxWidth()) {Text(tabs[n])}
                            }
                        }
                        1 -> {
                            OutlinedTextField(name,{name=it},label={Text(t("نام جدید یا جستجو","New name or search"))})
                            Strip {
                                Button({guard { val d=child(root,name); check(d.mkdir()) { t("نام پروژه قبلاً استفاده شده یا معتبر نیست","Project name already used or invalid") };open(child(d,"main.js")) }}) { Text(t("پروژه جدید","New project")) }
                                Button({guard { val f=child(dir,name,"js");check(f.createNewFile()) { t("نام فایل تکراری است","File already exists") };open(f) }}) { Text("+ JS") }
                                Button({guard { val d=child(root,name);check(!d.exists() && dir.renameTo(d)) { t("تغییر نام ممکن نیست","Cannot rename project") };open(File(d,filename)) }}) { Text(t("تغییر نام","Rename")) }
                                Button({guard { val d=child(root,name);check(!d.exists() && dir.copyRecursively(d)) { t("کپی ممکن نیست","Cannot copy project") };open(File(d,filename)) }}) { Text(t("کپی","Copy")) }
                                TextButton({delete=true}) { Text(t("حذف","Delete")) }
                            }
                            Text(t("برای ورود JS یا PNG نام با پسوند و برای ZIP نام پروژه را بنویسید.","Enter a .js or .png filename, or a project name for ZIP."))
                            Strip {
                                Button({quick=false;load.launch(arrayOf("*/*"))},enabled=name.isNotBlank()) { Text(t("ورود","Import")) }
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
                        2 -> key(file) { Editor(draft,font,fa) }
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
                            Button({settings()}) { Text(t("مجوز دسترسی‌پذیری","Accessibility")) }
                            Button({togglePanel()}) { Text(if(showing)t("بستن پنل","Hide panel") else t("نمایش پنل","Show panel")) }
                            Text(t("اندازه قلم","Font")+"  ${font.toInt()}")
                            Slider(font,{font=it},valueRange=10f..26f,onValueChangeFinished={prefs.edit().putFloat("font",font).apply()})
                            Text(t("تأخیر","Delay")+"  ${delay.toInt()} ms")
                            Slider(delay,{delay=it},valueRange=0f..2000f,onValueChangeFinished={prefs.edit().putFloat("delay",delay).apply()})
                            Text(t("شباهت","Similarity")+"  ${(threshold*100).toInt()}%")
                            Slider(threshold,{threshold=it},valueRange=.5f..1f,onValueChangeFinished={prefs.edit().putFloat("score",threshold).apply()})
                            ApiSettings(fa)
                            Text("makro-god 0.1.14")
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
            if(saveDialog) AlertDialog(onDismissRequest={saveDialog=false},
                title={Text(t("تغییرات ذخیره شود؟","Save changes?"))},
                text={Text("$project / $filename")},
                confirmButton={Button({guard {
                    draft.save(file)
                    saveDialog=false
                    navigate(pending)
                }}) {Text(t("تأیید و ذخیره","Confirm save"))}},
                dismissButton={Row {
                    if(pending>=0) TextButton({draft.discard();saveDialog=false;navigate(pending)}) {
                        Text(t("ذخیره نکن","Discard"))
                    }
                    TextButton({saveDialog=false}) {Text(t("لغو","Cancel"))}
                }})
            if(showSettings) AlertDialog(onDismissRequest={showSettings=false},
                title={Text(t("اتصال سرویس لازم است","Service required"))},
                text={Text(t("در دسترسی‌پذیری، سرویس makro-god 0.1.14 را فعال کنید. این سرویس می‌تواند صفحه را بخواند و لمس کند.",
                    "Enable makro-god 0.1.14 in Accessibility. It can read and control your screen."))},
                confirmButton={Button({showSettings=false;settings()}) {Text(t("باز کردن تنظیمات","Open settings"))}},
                dismissButton={TextButton({showSettings=false}) { Text(t("لغو","Cancel")) }})
            if(ask) AlertDialog(onDismissRequest={ask=false},title={Text(filename)},text={
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(if(connected)t("✓  سرویس متصل است","✓ Service connected") else t("سرویس متصل نیست","Service disconnected"))
                    if(!connected) TextButton({settings()}) {Text(t("رفتن به دسترسی‌پذیری","Open Accessibility settings"))}
                    Text(t("فقط برای کد مطمئن اجازه بده. مجوزها برای این اجرا و تکرار از منوست.",
                        "Allow trusted code only. Applies to this run and panel replay."))
                    if(liveRequested) Text(t("اندروید برای اشتراک کل صفحه اجازه می‌گیرد. نمونهٔ رانندگی تصویر را روی گوشی تحلیل می‌کند. «پایان دست» پردازش را مکث می‌کند و اشتراک فعال می‌ماند. برای اتمام، «قطع اشتراک» را بزنید.",
                        "Share the entire screen via Android. The driving sample analyzes it locally. End round pauses analysis but keeps sharing active. End sharing closes the session."))
                    if(localAssistant)
                        Text(t("شروع را فقط داخل پیام‌های ذخیره‌شدهٔ خودت بزن. سه لینک و یک شناسه در چهار پیام جدا ارسال می‌شوند. در صفحهٔ ویرایش، نام خانوادگی و بیو جایگزین می‌شوند. ذخیره با خودت است.",
                            "Start in your own Saved Messages to send three links and a handle as four separate messages. In the profile editor this replaces last name and bio. Review before saving."))
                    if(required) Text(t("اجرا فقط با «شروع اسکریپت» در منوی شناور آغاز می‌شود.","Run only starts from Start script in the floating menu."),style=MaterialTheme.typography.bodySmall)
                    if(required) {
                        Text(t("با تأیید، این کد می‌تواند صفحه را بخواند، عکس بگیرد و لمس کند.",
                            "Confirming allows screen reading, capture and gestures."))
                    }
                    if(!localAssistant) TextButton({permissions=!permissions}) {Text(t("مجوزهای بیشتر","More permissions"))}
                    if(permissions && !localAssistant) Column {
                    if(!required) Row { Checkbox(control,{control=it});Text(t("اجازهٔ کنترل و خواندن صفحه","Allow screen control and capture")) }
                    Row { Checkbox(modules,{modules=it});Text(t("خواندن فایل‌های JS پروژه","Read project JS modules")) }
                    Row { Checkbox(online,{online=it});Text(t("ارسال داده به اینترنت","Send data via HTTPS")) }
                    if(online) Row { Checkbox(chat,{chat=it});Text(t("استفاده از کلید API","Use chat key")) }
                    }
                }
            },confirmButton={ Button({
                refresh()
                if((required || control) && !connected) settings() else guard {
                    val d=required || control
                    val n=online
                    val allowRead=modules
                    val vault=if(n && chat) Vault(ctx.applicationContext) else null
                    val approved=file
                    val source=approved.readText()
                    val waitMs=delay.toLong()
                    val score=threshold.toDouble()
                    check(Live.current==null) { t("ابتدا در منوی شناور توقف را بزنید.","Stop the live session first.") }
                    if(d && !liveRequested) checkNotNull(Control.current).panel(true)
                    val run: () -> Unit = {
                        check(approved.isFile && approved.readText()==source) { "Script changed. Confirm again." }
                        Runner.start(approved,source,d,n,waitMs,score,vault,allowRead)
                    }
                    if(liveRequested) {
                        Control.current?.panel(false)
                        Runner.last=null
                        waiting=run
                        val mgr=ctx.getSystemService(android.media.projection.MediaProjectionManager::class.java)
                        val prompt=if(android.os.Build.VERSION.SDK_INT>=34)
                            mgr.createScreenCaptureIntent(android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay())
                        else mgr.createScreenCaptureIntent()
                        capturePermission.launch(prompt)
                    } else if(d) {
                        val msg=t("آماده است. در برنامهٔ مقصد منوی شناور را باز کنید و «شروع اسکریپت» را بزنید.",
                            "Ready. Open the floating menu in the game and tap Start script.")
                        Runner.prepare(run,msg)
                        android.widget.Toast.makeText(ctx,msg,android.widget.Toast.LENGTH_LONG).show()
                    } else {
                        Runner.last=null
                        run()
                    }
                    error=""
                    ask=false
                    if(page==0 && !d) page=5
                }
            }) {Text(when {
                (control || required) && !connected -> t("تنظیمات","Settings")
                liveRequested -> t("اجازهٔ تصویر زنده","Allow live capture")
                control || required -> t("اجازه و آماده‌سازی","Allow and prepare")
                else -> t("تأیید و اجرا","Confirm run")
            })} },
                dismissButton={TextButton({ask=false}) {Text(t("لغو","Cancel"))}})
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
