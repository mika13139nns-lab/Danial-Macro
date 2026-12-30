package dev.danial

import java.util.Locale

/** Classifies only the visible page. No coordinate taps, no account selection. */
internal object DraftRules {
    enum class Kind { OTHER, SAVED, PROFILE, PROTECTED, FOLDER, PICKER, AMBIGUOUS }
    data class Label(val value: String, val y: Float)
    data class Field(val top: Float, val bottom: Float, val hint: String = "") {
        val mid get() = (top + bottom) / 2f
    }
    fun norm(value: String) = value.trim().lowercase(Locale.ROOT)
        .replace('ي','ی').replace('ك','ک').replace('‌',' ')
        .replace(Regex("[\\u200e\\u200f]"), "").replace(Regex("\\s+"), " ")
    private val saved = setOf("избранное","saved messages","پیام های ذخیره شده","پیامهای ذخیره شده")
    private val chatStatus = setOf("online","в сети","آنلاین","bot","бот","ربات","last seen recently","был(а) недавно",
        "была недавно","был недавно","اخیراً آنلاین بوده است")
    private val profiles = setOf("account","edit profile","аккаунт","изменить профиль","редактировать профиль",
        "ویرایش پروفایل","حساب کاربری","ویرایش حساب")
    private val nameLabels = setOf("ваше имя","your name","نام شما")
    private val infoLabels = setOf("информация о вас","information about you","your info","اطلاعات شما","درباره شما")
    private val first = setOf("имя","first name","نام","نام کوچک")
    private val last = setOf("фамилия","last name","نام خانوادگی")
    private val bio = setOf("bio","о себе","биография","بیو","درباره من","بیوگرافی")
    private val privateLabels = setOf("تأیید دعوت","تایید دعوت","تأیید و ادامه","تایید و ادامه","انتقال fp",
        "تأیید انتقال","تایید انتقال","بررسی انتقال","باشگاه فارس پریمیوم")
    private val folders = setOf("удалить папку","delete folder","حذف پوشه","add folder","добавить папку","افزودن پوشه")
    private val picker = setOf("добавить аккаунт","add account","افزودن حساب","افزودن حساب کاربری")

    fun client(pkg: String): String? {
        val parts = pkg.lowercase(Locale.ROOT).split('.')
        return when {
            "cherrygram" in parts -> "Cherrygram"
            "nicegram" in parts -> "Nicegram"
            else -> null
        }
    }

    fun classify(labels: List<Label>, fields: List<Field>, web: Boolean, secure: Boolean): Kind {
        if (secure || web) return Kind.PROTECTED
        val words = labels.map { Label(norm(it.value), it.y) }
        fun has(values: Set<String>) = words.any { it.value in values }
        fun title(values: Set<String>) = words.any { it.y in 0f..0.17f && it.value in values }
        if (has(privateLabels)) return Kind.PROTECTED
        if (has(folders)) return Kind.FOLDER
        if (has(picker)) return Kind.PICKER
        val personal = title(profiles)
        if (title(saved)) {
            if (words.none { it.value in saved && it.y in .025f.. .12f } ||
                personal || fields.size != 1 || title(chatStatus) ||
                words.any { it.y < .14f && Regex("[0-9۰-۹]+ (members|subscribers|участник|подписчик|عضو)").containsMatchIn(it.value) })
                return Kind.AMBIGUOUS
            val field = fields.single()
            return if (field.top >= .43f && field.mid in .47f..0.97f && field.bottom <= 1f)
                Kind.SAVED else Kind.AMBIGUOUS
        }
        if (!personal) return Kind.OTHER
        if (fields.size != 3 || fields.any { it.bottom <= it.top || it.top < .095f || it.bottom > .80f } ||
            fields.zipWithNext().any { it.first.bottom > it.second.top + .005f }) return Kind.AMBIGUOUS
        val (a,b,c) = fields
        val hints = norm(a.hint) in first && norm(b.hint) in last && norm(c.hint) in bio
        // The layout seen in Nicegram groups first/last name together, then bio.
        val upper = words.singleOrNull { it.value in nameLabels }?.y
        val lower = words.singleOrNull { it.value in infoLabels }?.y
        val grouped = upper != null && lower != null && lower - upper in .20f.. .56f &&
            (a.mid - upper)/(lower - upper) in .08f.. .27f &&
            (b.mid - upper)/(lower - upper) in .30f.. .49f &&
            (c.mid - upper)/(lower - upper) in .51f.. .78f
        val conflicts = norm(a.hint) in last + bio || norm(b.hint) in first + bio || norm(c.hint) in first + last ||
            fields.any { Regex("username|имя пользователя|نام کاربری|phone|телефон|شماره").containsMatchIn(norm(it.hint)) }
        return if (!conflicts && (hints || grouped)) Kind.PROFILE else Kind.AMBIGUOUS
    }
}

/** At most two edits, scoped to a single screen snapshot. Restore on a partial failure if safe. */
internal class DraftTransaction(private val read: (Int) -> String?, private val write: (Int,String,String) -> Boolean) {
    fun apply(before: List<String>, changes: Map<Int,String>): String {
        if (changes.keys.any { it !in before.indices } || before.indices.any { read(it) != before[it] }) return "changed"
        val updated = mutableListOf<Int>()
        for ((i, next) in changes) {
            if (next == before[i]) continue
            if (write(i,before[i],next)) updated += i
            if (i !in updated || read(i) != next) {
                val restored = updated.asReversed().map { j ->
                    val old = before[j]
                    read(j) == old || (write(j,changes.getValue(j),old) && read(j) == old)
                }.all { it }
                return if (restored) "failed" else "partial"
            }
        }
        return if (updated.isEmpty()) "same" else "ready"
    }
}

internal object SavedRules {
    private val send = setOf("send", "send message", "отправить", "отправить сообщение",
        "ارسال", "ارسال پیام", "پیام را ارسال کنید")
    fun isSend(value: String) = DraftRules.norm(value) in send
    fun allowLinks(lines:List<String>):Boolean {
        if(lines.size!=3) return false
        return Regex("https://t[.]me/addlist/[A-Za-z0-9_-]{6,80}").matches(lines[0]) &&
            Regex("https://t[.]me/[a-zA-Z0-9_]{2,29}[Bb][Oo][Tt][?]start=[a-zA-Z0-9_-]{1,64}").matches(lines[1]) &&
            Regex("https://t[.]me/[a-zA-Z0-9_]{5,32}/s/[1-9][0-9]{0,9}").matches(lines[2])
    }
    fun hit(text:String,url:String):Boolean {
        if (url.startsWith("@")) return text.trim().lineSequence().firstOrNull()?.trim() == url
        val at=text.indexOf(url)
        if(at<0) return false
        val end=at+url.length
        return (at==0 || text[at-1].isWhitespace()) && (end==text.length || text[end].isWhitespace() || text[end] in ",،")
    }
    fun position(x:Float, y:Float, mid:Float) =
        (x in .835f..1f || x in 0f.. .165f) && kotlin.math.abs(y-mid)<.055f && y > .43f
}

/** A single pass. Do not retry a click when delivery is uncertain. */
internal fun postSavedItems(lines:List<String>, handle:String, visible:Set<String>, send:(String)->String):String {
    if (!SavedRules.allowLinks(lines) || !Regex("@[a-zA-Z0-9_]{5,32}").matches(handle)) return "badLinks"
    var requested=0
    for (item in lines + handle) {
        if(item in visible) continue
        when(val result=send(item)) {
            "cleared" -> requested++
            "seen" -> continue
            else -> return result
        }
    }
    return "saved.$requested"
}
