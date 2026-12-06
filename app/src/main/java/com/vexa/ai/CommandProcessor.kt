package com.vexa.ai

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors

/**
 * پردازش دستورات:
 * ۱) کنترل گوشی آفلاین (جارویس)
 * ۲) ابزارهای محلی (فایل، حافظه، ماشین‌حساب)
 * ۳) آنلاین (عکس، ویدیو، جستجو، چت)
 * اگر اینترنت قطع باشد، تا حد ممکن آفلاین جواب می‌دهد.
 */
class CommandProcessor(
    private val ctx: Context,
    private val phone: PhoneActions,
    private val vexaCore: VexaCoreClient,
    private val memory: MemoryStore,
    private val accounts: AccountManager
) {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    enum class ToolMode { AUTO, IMAGE, VIDEO, SEARCH }

    data class ProcessResponse(
        val text: String,
        val generatedImage: Bitmap? = null,
        val generatedFile: FileGenerator.GeneratedFile? = null
    )

    fun norm(s: String): String {
        val sb = StringBuilder()
        for (c in s.lowercase(Locale.ROOT)) {
            sb.append(
                when (c) {
                    'ي' -> 'ی'
                    'ك' -> 'ک'
                    '\u200c' -> ' '
                    in '۰'..'۹' -> '0' + (c - '۰')
                    in '٠'..'٩' -> '0' + (c - '٠')
                    else -> c
                }
            )
        }
        return sb.toString().replace(Regex("[؟?!،؛,]"), " ").replace(Regex("\\s+"), " ").trim().trim('.', ' ')
    }

    private fun has(cmd: String, vararg keys: String) = keys.any { cmd.contains(norm(it)) }

    fun process(
        raw: String,
        image: Bitmap? = null,
        toolMode: ToolMode = ToolMode.AUTO,
        onReply: (ProcessResponse) -> Unit
    ) {
        val isFa = VexaCoreClient.isPersianText(raw)
        val cmd = norm(raw)

        // تصویر → همیشه آنلاین (Vision)
        if (image != null) {
            io.execute {
                val res = vexaCore.ask(
                    raw,
                    image = image,
                    userDisplayName = accounts.getCurrentUser()?.fullName.orEmpty()
                )
                main.post { onReply(ProcessResponse(res.text)) }
            }
            return
        }

        if (cmd.isBlank()) {
            onReply(ProcessResponse(""))
            return
        }

        // ========== لایه ۱: کنترل گوشی آفلاین (جارویس) ==========
        val local = tryLocalControl(cmd, raw, isFa)
        if (local != null) {
            onReply(ProcessResponse(local))
            return
        }

        // ========== لایه ۲: ویدیو / عکس / فایل / جستجوی اجباری ==========
        val vidRegex = Regex("(تولید ویدیو|ساخت ویدیو|ویدیو بساز|فیلم بساز|کلیپ بساز|generate video|create video|make a video)")
        if (toolMode == ToolMode.VIDEO || vidRegex.containsMatchIn(cmd)) {
            val topic = raw.replace(
                Regex("(لطفاً|لطفا|یک|یه|تولید ویدیو از|ساخت ویدیو|ویدیو بساز|generate video of|create video of|make a video of)", RegexOption.IGNORE_CASE),
                " "
            ).replace(Regex("\\s+"), " ").trim().ifEmpty { raw }
            io.execute {
                val aiRes = vexaCore.generateVideo(ctx, topic, isFa)
                main.post { onReply(ProcessResponse(aiRes.text, aiRes.generatedImage, aiRes.generatedFile)) }
            }
            return
        }

        val imgRegex = Regex("(تولید عکس|ساخت عکس|عکس بساز|تصویر بساز|نقاشی بکش|لوگو بساز|generate image|create image|draw a|create logo)")
        if (toolMode == ToolMode.IMAGE || imgRegex.containsMatchIn(cmd)) {
            val desc = raw.replace(
                Regex("(لطفاً|لطفا|یک|یه|تولید عکس از|ساخت عکس|عکس بساز|generate image of|create image of)", RegexOption.IGNORE_CASE),
                " "
            ).replace(Regex("\\s+"), " ").trim().ifEmpty { raw }
            io.execute {
                val aiRes = vexaCore.generateImageOrLogo(desc, isFa)
                main.post { onReply(ProcessResponse(aiRes.text, aiRes.generatedImage)) }
            }
            return
        }

        val wantsFile = (has(cmd, "فایل") && has(cmd, "بساز", "تولید", "درست کن", "ایجاد")) ||
            (has(cmd, "file") && has(cmd, "create", "generate", "make"))
        if (wantsFile) {
            val ext = detectExt(cmd) ?: "txt"
            io.execute {
                val content = vexaCore.generateRawFileContent(ext, raw)
                if (content.isNullOrBlank()) {
                    main.post { onReply(ProcessResponse(if (isFa) "تولید فایل ناموفق بود." else "File generation failed.")) }
                } else {
                    val gf = FileGenerator.createFile(ctx, ext, "Vexa_${ext.uppercase()}", content)
                    main.post {
                        onReply(ProcessResponse(
                            if (isFa) "فایل ${gf.displayName} ساخته شد." else "File ${gf.displayName} created.",
                            generatedFile = gf
                        ))
                    }
                }
            }
            return
        }

        // پرواز / بلیط → جستجوی اجباری
        if (has(cmd, "پرواز", "بلیط", "بلیت", "هواپیما", "flight", "ticket") &&
            has(cmd, "پیدا", "بگرد", "جستجو", "ارزان", "قیمت", "مشهد", "تهران", "شیراز", "کیش", "find", "search", "to ")) {
            io.execute {
                try {
                    val res = vexaCore.ask(raw, forceWebSearch = true, userDisplayName = accounts.getCurrentUser()?.fullName.orEmpty())
                    main.post { onReply(ProcessResponse(res.text)) }
                } catch (_: Exception) {
                    main.post { onReply(ProcessResponse(if (isFa) "جستجوی پرواز الان در دسترس نیست." else "Flight search unavailable.")) }
                }
            }
            return
        }

        // ========== لایه ۳: چت آنلاین + جستجو ==========
        io.execute {
            try {
                val res = vexaCore.ask(
                    raw,
                    forceWebSearch = (toolMode == ToolMode.SEARCH),
                    userDisplayName = accounts.getCurrentUser()?.fullName.orEmpty()
                )
                main.post { onReply(ProcessResponse(res.text)) }
            } catch (e: Exception) {
                // آفلاین فallback
                val offline = offlineReply(cmd, isFa)
                main.post {
                    onReply(ProcessResponse(
                        offline ?: if (isFa)
                            "اینترنت قطع است. می‌توانم گوشی را کنترل کنم (چراغ قوه، تماس، آلارم، صدا...). بگو «راهنما جارویس»."
                        else
                            "Offline. I can still control the phone. Say \"jarvis help\"."
                    ))
                }
            }
        }
    }

    /** تشخیص و اجرای دستورات کنترل گوشی — کاملاً آفلاین */
    private fun tryLocalControl(cmd: String, raw: String, isFa: Boolean): String? {
        // راهنما
        if (has(cmd, "راهنما جارویس", "دستورات جارویس", "jarvis help", "کمک جارویس", "چه کارهایی میتونی بکنی با گوشی"))
            return phone.jarvisHelp(isFa)

        // حافظه
        if (has(cmd, "حافظه بلندمدت را پاک کن", "حافظه رو پاک کن", "clear memory"))
            return memory.clearAll(isFa)
        if (has(cmd, "چی یادته", "چی به خاطر داری", "what do you remember")) {
            val facts = memory.listFacts()
            return if (facts.isEmpty()) {
                if (isFa) "چیزی در حافظه بلندمدت نیست." else "Nothing in long-term memory."
            } else facts.joinToString("\n") { "• $it" }
        }
        listOf("یادت باشه", "به خاطر بسپار", "remember that", "remember this").firstOrNull { has(cmd, it) }?.let { key ->
            val fact = raw.substringAfter(key, "").trim().ifEmpty { cmd.substringAfter(norm(key)).trim() }
            if (fact.isNotEmpty()) return memory.remember(fact, isFa)
        }

        // واتساپ / پیامک / تماس
        if (has(cmd, "واتساپ", "whatsapp") && has(cmd, "پیام", "بفرست", "send", "message")) {
            val parts = raw.split(Regex("(?i)(بگو|بفرست|که|بگو که|message|say|text)"), 2)
            if (parts.size >= 2) {
                val target = parts[0].replace(Regex("(?i)(واتساپ|whatsapp|به|برای|پیام|بفرست)"), " ").trim()
                return phone.sendWhatsApp(target, parts[1].trim(), isFa)
            }
        }
        listOf("پیامک بده به", "اس ام اس بده به", "پیام بده به", "send sms to", "text").firstOrNull { has(cmd, it) }?.let { key ->
            val rest = raw.substringAfter(key, "").trim()
            val tokens = rest.split(" ", limit = 2)
            if (tokens.isNotEmpty()) {
                val msg = if (tokens.size > 1) tokens[1] else "سلام"
                return phone.sendSms(tokens[0], msg, isFa)
            }
        }
        if (has(cmd, "زنگ بزن", "تماس بگیر", "تماس با", "call")) {
            val target = raw.replace(Regex("(?i)(لطفاً|لطفا|زنگ بزن به|زنگ بزن|تماس بگیر با|تماس بگیر|تماس با|call)"), " ").trim()
            if (target.isNotEmpty()) return phone.call(target, isFa)
        }

        // اپ‌ها
        if (has(cmd, "باز کن", "بازکن", "اجرا کن", "open", "launch")) {
            val name = raw.replace(Regex("(?i)(لطفاً|لطفا|برنامه|اپ|اپلیکیشن|را|رو|باز کن|بازکن|اجرا کن|open|launch|app)"), " ").trim()
            if (name.length in 2..40) return phone.openApp(name, isFa)
        }
        if (has(cmd, "لیست برنامه", "برنامه های نصب", "list apps")) return phone.listApps(isFa)

        // چراغ قوه
        if (has(cmd, "چراغ قوه", "فلاش", "flashlight", "torch")) {
            return when {
                has(cmd, "خاموش", "off", "کون") -> phone.torch(false, isFa)
                has(cmd, "روشن", "on") -> phone.torch(true, isFa)
                else -> phone.torch(null, isFa)
            }
        }

        // صدا
        if (has(cmd, "صدا", "volume")) {
            return when {
                has(cmd, "زیاد", "بالا", "up", "+") -> phone.volume(1, isFa)
                has(cmd, "کم", "پایین", "down", "-") -> phone.volume(-1, isFa)
                has(cmd, "حداکثر", "max", "فول") -> phone.volume(2, isFa)
                has(cmd, "قطع", "میوت", "mute", "بیصدا") -> phone.volume(0, isFa)
                else -> phone.openSoundSettings(isFa)
            }
        }
        if (has(cmd, "ویبره", "سایلنت", "بی صدا", "vibrate", "silent"))
            return phone.setRingerMode(true, isFa)
        if (has(cmd, "حالت عادی صدا", "ringer normal"))
            return phone.setRingerMode(false, isFa)

        // مدیا
        if (has(cmd, "آهنگ بعدی", "next track", "next song")) return phone.mediaControl("next", isFa)
        if (has(cmd, "آهنگ قبلی", "previous track", "prev")) return phone.mediaControl("prev", isFa)
        if (has(cmd, "پخش", "توقف", "pause", "play", "موزیک")) return phone.mediaControl("playpause", isFa)

        // وضعیت
        if (has(cmd, "باتری", "شارژ", "battery")) return phone.battery(isFa)
        if (has(cmd, "ساعت چند", "زمان", "what time", "time now") && !has(cmd, "آلارم")) return phone.currentTime(isFa)
        if (has(cmd, "اطلاعات گوشی", "مدل گوشی", "device info", "phone info")) return phone.deviceInfo(isFa)

        // پنل تنظیمات
        if (has(cmd, "وای فای", "وایفای", "wifi", "wi-fi")) return phone.openWifiPanel(isFa)
        if (has(cmd, "بلوتوث", "bluetooth")) return phone.openBluetoothSettings(isFa)
        if (has(cmd, "روشنایی", "نمایشگر", "brightness", "display")) return phone.openDisplaySettings(isFa)
        if (has(cmd, "موقعیت مکانی", "لوکیشن", "gps", "location")) return phone.openLocationSettings(isFa)

        // دوربین / گالری
        if (has(cmd, "دوربین", "عکس بگیر", "camera")) return phone.openCamera(isFa)
        if (has(cmd, "گالری", "gallery", "photos")) return phone.openGallery(isFa)

        // کلیپ‌بورد
        if (has(cmd, "کلیپ بورد", "کلیپ‌بورد", "clipboard")) return phone.readClipboard(isFa)

        // ابزار تصادفی
        if (has(cmd, "شیر یا خط", "سکه بنداز", "flip a coin", "coin flip")) return phone.flipCoin(isFa)
        if (has(cmd, "تاس بنداز", "roll dice", "roll a dice")) return phone.rollDice(isFa)
        if (has(cmd, "رمز عبور بساز", "generate password", "password")) return phone.randomPassword(12, isFa)

        // ماشین‌حساب ساده
        if (has(cmd, "حساب کن", "محاسبه", "calculate") || cmd.matches(Regex(".*\\d+\\s*[+\\-×÷*/]\\s*\\d+.*"))) {
            val expr = raw.replace(Regex("(?i)(حساب کن|محاسبه کن|calculate|equals)"), " ").trim()
            if (expr.any { it.isDigit() }) return phone.calculate(expr, isFa)
        }

        // آلارم
        Regex("""(?:آلارم|alarm)\s*(?:ساعت)?\s*(\d{1,2})(?:[:\s]+(\d{1,2}))?""").find(cmd)?.let { m ->
            val h = m.groupValues[1].toIntOrNull() ?: return@let
            val min = m.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
            return phone.alarm(h, min, isFa)
        }
        if (has(cmd, "آلارم", "alarm") && has(cmd, "ساعت")) {
            Regex("""(\d{1,2})""").findAll(cmd).mapNotNull { it.value.toIntOrNull() }.toList().let { nums ->
                if (nums.isNotEmpty()) return phone.alarm(nums[0], nums.getOrElse(1) { 0 }, isFa)
            }
        }

        // تایمر
        Regex("""(?:تایمر|timer)\s*(\d+)\s*(دقیقه|ثانیه|min|minute|sec|second)?""").find(cmd)?.let { m ->
            var sec = m.groupValues[1].toIntOrNull() ?: return@let
            val unit = m.groupValues.getOrNull(2) ?: ""
            if (unit.contains("دقیقه") || unit.contains("min")) sec *= 60
            return phone.timer(sec, isFa)
        }
        if (has(cmd, "تایمر", "timer")) {
            Regex("""(\d+)""").find(cmd)?.value?.toIntOrNull()?.let { n ->
                val sec = if (has(cmd, "دقیقه", "minute")) n * 60 else n
                return phone.timer(sec, isFa)
            }
        }

        // یادداشت
        if (has(cmd, "یادداشت ذخیره", "یادداشت کن", "save note", "note that")) {
            val text = raw.replace(Regex("(?i)(یادداشت ذخیره کن|یادداشت کن|save note|note that)"), " ").trim()
            if (text.isNotEmpty()) return phone.saveNote(text, isFa)
        }
        if (has(cmd, "یادداشت ها", "یادداشت‌ها", "read notes", "show notes")) return phone.readNotes(isFa)
        if (has(cmd, "پاک کردن یادداشت", "clear notes")) return phone.clearNotes(isFa)

        // ناوبری / یوتیوب / جستجوی سیستمی
        listOf("مسیریابی به", "مسیر به", "navigate to", "directions to").firstOrNull { has(cmd, it) }?.let { key ->
            val dest = raw.substringAfter(key, "").trim()
            if (dest.isNotEmpty()) return phone.navigateTo(dest, isFa)
        }
        if (has(cmd, "یوتیوب", "youtube")) {
            val q = raw.replace(Regex("(?i)(یوتیوب|youtube|پخش|بگرد|جستجو|play|search)"), " ").trim()
            if (q.isNotEmpty()) return phone.playYouTube(q, isFa)
        }

        return null
    }

    private fun detectExt(cmd: String): String? = when {
        has(cmd, "pdf", "پی دی اف") -> "pdf"
        has(cmd, "python", "پایتون", "py") -> "py"
        has(cmd, "csv", "اکسل") -> "csv"
        has(cmd, "html", "سایت") -> "html"
        has(cmd, "kotlin", "کاتلین", "kt") -> "kt"
        has(cmd, "json") -> "json"
        has(cmd, "md", "مارک داون") -> "md"
        has(cmd, "txt", "متنی") -> "txt"
        else -> null
    }

    /** پاسخ‌های ساده آفلاین وقتی اینترنت نیست */
    private fun offlineReply(cmd: String, isFa: Boolean): String? {
        if (has(cmd, "سلام", "hello", "hi", "درود"))
            return if (isFa) "سلام! اینترنت قطع است اما می‌توانم گوشی را کنترل کنم. بگو «راهنما جارویس»."
            else "Hi! Offline mode — I can still control your phone. Say \"jarvis help\"."
        if (has(cmd, "خوبی", "حالت چطور", "how are you"))
            return if (isFa) "در حالت آفلاین هستم و آماده‌ام گوشی را کنترل کنم." else "Running offline and ready to control the phone."
        if (has(cmd, "کمک", "help", "چه کار میتونی"))
            return phone.jarvisHelp(isFa)
        if (has(cmd, "تاریخ", "امروز چندمه", "date")) {
            val cal = Calendar.getInstance()
            return if (isFa) "امروز: ${cal.get(Calendar.YEAR)}/${cal.get(Calendar.MONTH)+1}/${cal.get(Calendar.DAY_OF_MONTH)}"
            else "Date: ${cal.get(Calendar.YEAR)}-${cal.get(Calendar.MONTH)+1}-${cal.get(Calendar.DAY_OF_MONTH)}"
        }
        return null
    }
}
