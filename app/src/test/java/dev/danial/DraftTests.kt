package dev.danial

import org.junit.Assert.*
import org.junit.Test
import dev.danial.DraftRules.Kind
import dev.danial.DraftRules.Label
import dev.danial.DraftRules.Field
import kotlin.math.hypot

class DraftTests {
    private val saved=listOf(Label("Избранное",.086f))
    private val chat=listOf(Field(.83f,.89f))
    private val labels=listOf(Label("Аккаунт",.09f),Label("Ваше имя",.156f),Label("Информация о Вас",.460f))
    private val fields=listOf(Field(.177f,.236f),Field(.237f,.297f),Field(.314f,.375f))
    private fun classify(t: List<Label>, f: List<Field>)=DraftRules.classify(t,f,false,false)

    @Test fun savedMessages() {
        for (t in listOf("Избранное","Saved Messages","پیام‌های ذخیره‌شده")) {
            assertEquals(Kind.SAVED,classify(listOf(Label(t,.087f)),chat))
        }
        assertNotEquals(Kind.SAVED,classify(listOf(Label("Избранное",.31f)),chat))
        assertNotEquals(Kind.SAVED,classify(listOf(Label("Saved messages",.16f)),chat))
        assertNotEquals(Kind.SAVED,classify(listOf(Label("Family",.08f)),chat))
        assertNotEquals(Kind.SAVED,classify(saved+Label("online",.10f),chat))
        assertNotEquals(Kind.SAVED,classify(saved+Label("234 members",.106f),chat))
        assertNotEquals(Kind.SAVED,classify(saved,listOf(Field(.10f,.15f))))
        assertNotEquals(Kind.SAVED,classify(saved,chat+chat))
    }

    @Test fun protectOtherScreens() {
        assertEquals(Kind.PROTECTED,DraftRules.classify(labels,fields,true,false))
        assertEquals(Kind.PROTECTED,DraftRules.classify(saved,chat,false,true))
        for (term in listOf("تأیید دعوت","انتقال FP","باشگاه فارس پریمیوم"))
            assertEquals(Kind.PROTECTED,classify(saved+Label(term,.3f),chat))
        assertEquals(Kind.FOLDER,classify(listOf(Label("Удалить папку",.6f)),chat))
        assertEquals(Kind.PICKER,classify(listOf(Label("Добавить аккаунт",.9f)),emptyList()))
    }

    @Test fun identifiedProfileOnly() {
        assertEquals(Kind.PROFILE,classify(labels,fields))
        assertEquals(Kind.AMBIGUOUS,classify(labels,fields.take(2)))
        assertEquals(Kind.AMBIGUOUS,classify(labels,fields.reversed()))
        assertEquals(Kind.AMBIGUOUS,classify(labels.dropLast(1),fields))
        assertEquals(Kind.AMBIGUOUS,classify(labels,fields.dropLast(1)+fields.last().copy(hint="Username")))
        assertEquals(Kind.PROFILE,classify(listOf(Label("Edit Profile",.08f)),
            fields.zip(listOf("First name","Last name","Bio")).map{it.first.copy(hint=it.second)}))
    }

    @Test fun unsavedReplacement() {
        val old=listOf("First","old surname","old info")
        val f=old.toMutableList()
        val tx=DraftTransaction({ f[it] }) { i, expected, value ->
            check(i!=0 && f[i]==expected)
            f[i]=value; true
        }
        val updates=linkedMapOf(1 to "@Example",2 to "@Example")
        assertEquals("ready",tx.apply(old,updates))
        assertEquals(listOf("First","@Example","@Example"),f)
        assertEquals("same",tx.apply(f.toList(),updates))
        assertEquals("changed",tx.apply(old,updates))
    }
    @Test fun undoOnFailedBio() {
        val old=listOf("A","B","C")
        val f=old.toMutableList()
        val tx=DraftTransaction({ f[it] }) { i,_,v -> if(i!=2) f[i]=v; i!=2 }
        assertEquals("failed",tx.apply(old,linkedMapOf(1 to "E",2 to "E")))
        assertEquals(old,f)
    }
    @Test fun noOverwriteAfterHumanEdit() {
        val f=mutableListOf("A","B","C")
        val tx=DraftTransaction({ f[it] }) { i,expected,value ->
            if (i==2) { f[1]="changed"; false }
            else if (f[i]==expected) { f[i]=value; true } else false
        }
        assertEquals("partial",tx.apply(f.toList(),linkedMapOf(1 to "Z",2 to "Z")))
        assertEquals(listOf("A","changed","C"),f)
    }
    @Test fun recipientsAndMessageOrder() {
        val urls=listOf("https://t.me/addlist/longlist","https://t.me/ExampleBot?start=abc_123","https://t.me/example/s/1")
        assertTrue(SavedRules.allowLinks(urls))
        assertFalse(SavedRules.allowLinks(urls.reversed()))
        assertFalse(SavedRules.allowLinks(urls.drop(1)))
        assertFalse(SavedRules.allowLinks(urls.plus("https://example.org")))
        assertTrue(SavedRules.isSend("Отправить"))
        assertTrue(SavedRules.isSend("ارسال پیام"))
        assertFalse(SavedRules.isSend("Send as a file"))
        assertFalse(SavedRules.isSend("Send later"))
        assertFalse(SavedRules.position(.4f,.7f,.7f))
        assertFalse(SavedRules.position(.9f,.3f,.7f))
        assertTrue(SavedRules.position(.91f,.74f,.74f))
        assertFalse(SavedRules.hit("From @Example invites you","@Example"))
        assertTrue(SavedRules.hit("@Example","@Example"))
        assertFalse(SavedRules.hit(urls[2]+"1",urls[2]))
        assertTrue(SavedRules.hit(urls[1]+"\nSample",urls[1]))
    }
    @Test fun fourSeparateMessagesAndNoRetries() {
        val three=listOf("https://t.me/addlist/longlist","https://t.me/ExampleBot?start=abc_123","https://t.me/example/s/1")
        val name="@Example"
        val posted=mutableListOf<String>()
        assertEquals("saved.4",postSavedItems(three,name,emptySet()){ posted.add(it); "cleared" })
        assertEquals(three+name,posted)
        posted.clear()
        assertEquals("saved.2",postSavedItems(three,name,setOf(three.first(),name)){ posted.add(it); "cleared" })
        assertEquals(three.drop(1),posted)
        posted.clear()
        assertEquals("unconfirmed",postSavedItems(three,name,emptySet()){ posted.add(it); "unconfirmed" })
        assertEquals(listOf(three.first()),posted)
        posted.clear()
        assertEquals("changed",postSavedItems(three,name,emptySet()){ posted.add(it); if(posted.size==1) "cleared" else "changed" })
        assertEquals(three.take(2),posted)
        posted.clear()
        assertEquals("occupied",postSavedItems(three,name,emptySet()){ posted.add(it); "occupied" })
        assertEquals(1,posted.size)
        assertEquals("badLinks",postSavedItems(three,name+" bad",emptySet()){ error("unexpected write") })
    }

    @Test fun avoidClonesAndUnknownApps() {
        assertEquals("Nicegram",DraftRules.client("app.nicegram"))
        assertEquals("Cherrygram",DraftRules.client("uz.unnarsx.cherrygram"))
        assertNull(DraftRules.client("fake.mynicegram"))
        assertNull(DraftRules.client("com.launcher"))
    }
    @Test fun highlightedRowsOnly() {
        assertNull(AccountMark.percent("Nicegram",589,1280) { _,_ -> 0xffffff })
        for (scale in 1..2) {
            fun render(x:Int,y:Int,second:Boolean):Int {
                val dx=x.toDouble()/scale-233.0
                val dy=y.toDouble()/scale
                val r=hypot(dx,dy-828)
                val r2=hypot(dx,dy-542)
                return when {
                    r in 23.65..26.4 || (second && r2 in 23.65..26.4) -> 0x54a9e9
                    r < 21 || r2 < 21 -> 0x3299dc
                    else -> 0xffffff
                }
            }
            assertEquals(65,AccountMark.percent("Nicegram",589*scale,1280*scale){x,y->render(x,y,false)})
            assertNull(AccountMark.percent("Nicegram",589*scale,1280*scale){x,y->render(x,y,true)})
            assertEquals(43,AccountMark.percent("Cherrygram",589*scale,1280*scale) { x,y ->
                when {
                    x/scale in 480..530 && y/scale in 543..569 -> 0x45a8e8
                    x/scale in 40..546 && y/scale in 523..589 -> 0xddefff
                    else -> 0xffffff
                }
            })
        }
    }
}
