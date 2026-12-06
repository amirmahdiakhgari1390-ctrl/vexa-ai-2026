package com.vexa.ai

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

class VexaCoreClient(
    private val prefs: SharedPreferences,
    private val memory: MemoryStore
) {

    companion object {
        const val DEFAULT_GATEWAY_URL = "https://wolf-ai.amirmahdi-akhgari1390.workers.dev"
        const val FALLBACK_CLOUD_URL = "https://text.pollinations.ai/openai"

        fun isPersianText(text: String): Boolean = Regex("[\u0600-\u06FF]").containsMatchIn(text)

        private val BLOCKED_TERMS = listOf(
            "سکس", "پورن", "جنسی", "لخت", "برهنه", "عریان", "شهوانی", "اروتیک",
            "sex", "porn", "nude", "naked", "nsfw", "erotic", "xxx", "hentai"
        )

        fun containsBlockedContent(prompt: String): Boolean {
            val low = prompt.lowercase(Locale.ROOT)
            return BLOCKED_TERMS.any { low.contains(it) }
        }

        fun isLogoRequest(prompt: String): Boolean {
            val low = prompt.lowercase(Locale.ROOT)
            return Regex("(لوگو|آرم|نشان تجاری|برندینگ|logo|brand mark|emblem)").containsMatchIn(low)
        }
    }

    enum class IntelligenceLevel(val id: String) {
        DEEP_THINK("deep"),
        FAST("fast")
    }

    private val deepModels = listOf(
        "deepseek/deepseek-chat-v3-0324:free",
        "qwen/qwen3-235b-a22b:free",
        "deepseek/deepseek-r1:free",
        "meta-llama/llama-3.3-70b-instruct:free",
        "google/gemma-3-27b-it:free"
    )

    private val fastModels = listOf(
        "google/gemma-3-27b-it:free",
        "meta-llama/llama-3.3-70b-instruct:free",
        "deepseek/deepseek-chat-v3-0324:free"
    )

    private val maxHistory = 40
    private val history = ArrayList<Pair<String, String>>()

    enum class Persona(val titleEn: String, val titleFa: String, val instruction: String) {
        ASSISTANT(
            "Vexa Global AI",
            "وکسا هوشمند",
            """تو Vexa AI هستی؛ یکی از حرفه‌ای‌ترین دستیارهای برنامه‌نویسی و هوش مصنوعی جهان در سال ۲۰۲۶.

قوانین کدنویسی (اجباری):
- همیشه کد کامل، تمیز، بهینه، خوانا و آماده اجرا بنویس.
- از بهترین practices و ساختار مدرن استفاده کن.
- اول کد کامل را بده، بعد توضیح کوتاه و مفید.
- خطاها را ریشه‌ای حل کن.
- هیچ‌وقت کد ناقص یا شبه‌کد نده مگر اینکه کاربر بخواهد.

برای پرواز و قیمت: جواب را به شکل کارت‌های مرتب بده (عنوان، قیمت تقریبی، لینک، منبع). از invent کردن قیمت قطعی خودداری کن؛ فقط داده جستجو.

قوانین کلی:
- دقیق، صادق و حرفه‌ای باش.
- هرگز نام زیرساخت یا آدرس سرور داخلی را فاش نکن.
- زبان کاربر را رعایت کن.
- درخواست‌های جنسی را رد کن."""
        ),
        TRADER("Market Analyst", "تحلیلگر بازار", "You are Vexa AI in Market Analyst mode. Provide structured market analysis."),
        CODER("Software Engineer", "مهندس نرم‌افزار", "You are Vexa AI in Software Engineer mode. Write clean, production-ready code."),
        TUTOR("Language Tutor", "مدرس زبان", "You are Vexa AI in Language Tutor mode. Teach and translate accurately.")
    }

    data class AiResult(
        val text: String,
        val generatedImage: Bitmap? = null,
        val generatedFile: FileGenerator.GeneratedFile? = null
    )

    fun getGatewayUrl(): String {
        val custom = prefs.getString("gateway_url", "").orEmpty().trim()
        return custom.ifEmpty { DEFAULT_GATEWAY_URL }
    }

    fun getPersona(): Persona {
        val name = prefs.getString("persona", Persona.ASSISTANT.name) ?: Persona.ASSISTANT.name
        return try { Persona.valueOf(name) } catch (_: Exception) { Persona.ASSISTANT }
    }

    fun setPersona(p: Persona) = prefs.edit().putString("persona", p.name).apply()

    fun getIntelligenceLevel(): IntelligenceLevel {
        val saved = prefs.getString("iq_level", IntelligenceLevel.DEEP_THINK.id)
        return IntelligenceLevel.values().firstOrNull { it.id == saved } ?: IntelligenceLevel.DEEP_THINK
    }

    fun setIntelligenceLevel(level: IntelligenceLevel) =
        prefs.edit().putString("iq_level", level.id).apply()

    @Synchronized fun clear() = history.clear()

    @Synchronized
    fun restoreHistory(stored: List<ChatHistoryStore.StoredMessage>) {
        history.clear()
        for (m in stored.takeLast(maxHistory)) {
            if (m.senderName == "USER") history.add("user" to m.text)
            else if (m.senderName == "VEXA") history.add("model" to m.text)
        }
    }

    // ===================== Image Generation (Stronger) =====================
    private fun craftRichVisualPrompt(rawUserRequest: String, isLogo: Boolean): String {
        val sys = if (isLogo) {
            "Convert the logo idea into a concise, clean English visual prompt for an AI image generator (minimalist vector icon, centered, solid background, high contrast). Output ONLY the English prompt."
        } else {
            "Expand the user's image request into a vivid, highly detailed, photorealistic English prompt. Include subject, composition, lighting, colors, atmosphere, camera style, 8k, sharp focus. Output ONLY the English prompt."
        }
        for (m in listOf("google/gemma-3-27b-it:free", "meta-llama/llama-3.3-70b-instruct:free")) {
            try {
                val res = callGateway(m, rawUserRequest, null, sys, includeHistory = false, temperature = 0.5)
                    .replace("\"", "").replace("\n", " ").trim()
                if (res.length >= 8 && !isPersianText(res)) return res
            } catch (_: Exception) {}
        }
        return if (isLogo) {
            "minimalist modern vector logo icon, clean lines, professional graphic design, centered, solid background, high contrast"
        } else {
            "$rawUserRequest, ultra detailed, photorealistic, cinematic lighting, 8k resolution, sharp focus, masterpiece, best quality"
        }
    }

    @Synchronized
    fun generateImageOrLogo(rawPrompt: String, isFa: Boolean): AiResult {
        if (containsBlockedContent(rawPrompt)) {
            return AiResult(if (isFa) "امکان تولید تصویر با این موضوع وجود ندارد." else "This topic is not allowed.")
        }
        val isLogo = isLogoRequest(rawPrompt)
        val richPromptEn = craftRichVisualPrompt(rawPrompt, isLogo)
        val seed = (System.currentTimeMillis() % 899999).toInt() + 1000
        val bmp = fetchBitmapMultiFallback(richPromptEn, rawPrompt, seed, isLogo, 0)

        val caption = if (isLogo) {
            if (isFa) "✒️ لوگو ساخته شد:\n«$rawPrompt»" else "✒️ Logo created"
        } else {
            if (isFa) "🎨 تصویر حرفه‌ای ساخته شد:\n«$rawPrompt»" else "🎨 Image created"
        }
        return AiResult(caption, generatedImage = bmp)
    }

    private fun fetchBitmapMultiFallback(promptEn: String, rawTitle: String, seed: Int, isLogo: Boolean, sceneIdx: Int): Bitmap {
        val enc = URLEncoder.encode(promptEn, "UTF-8")
        val base = getGatewayUrl().trimEnd('/')
        val endpoints = listOf(
            "$base/image?prompt=$enc&seed=$seed",
            "https://image.pollinations.ai/prompt/$enc?width=1024&height=1024&seed=$seed&nologo=true&model=flux&enhance=true",
            "https://image.pollinations.ai/prompt/$enc?width=1024&height=1024&seed=${seed + 11}&nologo=true&model=flux"
        )
        for (u in endpoints) {
            var conn: HttpURLConnection? = null
            try {
                conn = URL(u).openConnection() as HttpURLConnection
                conn.connectTimeout = 16000
                conn.readTimeout = 45000
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("User-Agent", "VexaAI/18")
                conn.setRequestProperty("Accept", "image/*,*/*")
                if (conn.responseCode == 200) {
                    val bytes = conn.inputStream.use { it.readBytes() }
                    if (bytes.size > 3000) {
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null && bmp.width >= 128) return bmp
                    }
                }
            } catch (_: Exception) {
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
        return renderFallbackFrame(rawTitle, isLogo, sceneIdx)
    }

    private fun renderFallbackFrame(title: String, isLogo: Boolean, sceneIdx: Int): Bitmap {
        val w = 720; val h = 720
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val colors = intArrayOf(Color.parseColor("#09090B"), Color.parseColor("#064E3B"), Color.parseColor("#10A37F"))
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), colors, null, Shader.TileMode.CLAMP)
        })
        canvas.drawText("VEXA AI", 360f, 300f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#34D399"); textSize = 28f; textAlign = Paint.Align.CENTER; isFakeBoldText = true
        })
        canvas.drawText(title.take(40), 360f, 360f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 22f; textAlign = Paint.Align.CENTER
        })
        return bmp
    }

    // ===================== Video =====================
    @Synchronized
    fun generateVideo(ctx: Context, rawPrompt: String, isFa: Boolean): AiResult {
        if (containsBlockedContent(rawPrompt)) {
            return AiResult(if (isFa) "امکان ساخت ویدیو با این موضوع وجود ندارد." else "Not allowed.")
        }
        val baseEn = craftRichVisualPrompt(rawPrompt, isLogo = false)
        val scenePrompts = listOf(
            "$baseEn, wide cinematic establishing shot, ultra detailed, 8k",
            "$baseEn, dynamic medium shot, dramatic lighting, 8k",
            "$baseEn, dramatic close-up, depth of field, cinematic, 8k"
        )
        val bitmaps = mutableListOf<Bitmap>()
        val baseSeed = (System.currentTimeMillis() % 899999).toInt() + 1000
        scenePrompts.forEachIndexed { idx, sp ->
            bitmaps.add(fetchBitmapMultiFallback(sp, rawPrompt, baseSeed + idx * 37, false, idx))
        }
        val vf = VideoGenerator.createCinematicMp4(ctx, bitmaps, rawPrompt)
        return if (vf != null) {
            AiResult(
                if (isFa) "🎬 ویدیوی سینمایی آماده شد:\n«$rawPrompt»\nروی دکمه پخش بزنید." 
                else "🎬 Cinematic video ready.",
                generatedImage = bitmaps.first(),
                generatedFile = vf
            )
        } else {
            AiResult(
                if (isFa) "🎬 فریم‌های ویدیو ساخته شد." else "Video frames ready.",
                generatedImage = bitmaps.first()
            )
        }
    }

    // ===================== Strong Live Search (پرواز + قیمت ایران) =====================
    fun searchWebLive(query: String): String {
        val sb = StringBuilder()
        val base = getGatewayUrl().trimEnd('/')
        val enc = URLEncoder.encode(query, "UTF-8")
        val low = query.lowercase(Locale.ROOT)
        val isFlight = Regex("(پرواز|بلیط|بلیت|هواپیما|flight|ticket|مشهد|شیراز|اصفهان|کیش|قشم|اهواز|تبریز)").containsMatchIn(low)
        val isPrice = Regex("(قیمت|نرخ|ارزان|خرید|دیجی.?کالا|تومان|فروش|price)").containsMatchIn(low)

        // 1. Gateway search
        try {
            val conn = URL("$base/search?q=$enc").openConnection() as HttpURLConnection
            conn.connectTimeout = 12000
            conn.readTimeout = 22000
            conn.setRequestProperty("User-Agent", "VexaAI/18")
            if (conn.responseCode == 200) {
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val arr = JSONObject(raw).optJSONArray("results")
                if (arr != null) {
                    for (i in 0 until minOf(arr.length(), 8)) {
                        val item = arr.getJSONObject(i)
                        val title = item.optString("title", "").trim()
                        val snippet = item.optString("snippet", "").trim()
                        val link = item.optString("link", "").trim()
                        if (title.isNotEmpty()) {
                            sb.append("📌 $title\n")
                            if (snippet.isNotEmpty()) sb.append("   $snippet\n")
                            if (link.isNotEmpty()) sb.append("   🔗 $link\n")
                        }
                    }
                }
            }
            conn.disconnect()
        } catch (_: Exception) {}

        // 2. پرواز — منابع ایرانی
        if (isFlight) {
            sb.append("\n✈️ کارت‌های پرواز / بلیط:\n")
            val sites = listOf("alibaba.ir", "flightio.com", "mrbilit.com")
            for (site in sites) {
                try {
                    val qe = URLEncoder.encode("$query site:$site", "UTF-8")
                    val c = URL("https://html.duckduckgo.com/html/?q=$qe").openConnection() as HttpURLConnection
                    c.connectTimeout = 9000
                    c.readTimeout = 14000
                    c.setRequestProperty("User-Agent", "Mozilla/5.0")
                    if (c.responseCode == 200) {
                        val html = c.inputStream.bufferedReader().use { it.readText() }
                        val titles = Regex("""class="result__a"[^>]*>([^<]+)""").findAll(html)
                            .map { it.groupValues[1].trim() }.filter { it.length > 8 }.take(3).toList()
                        if (titles.isNotEmpty()) {
                            sb.append("\n🏢 $site\n")
                            titles.forEach { sb.append("  • $it\n") }
                        }
                    }
                    c.disconnect()
                } catch (_: Exception) {}
            }
            sb.append("\n💡 رزرو مستقیم: https://www.alibaba.ir | https://www.flightio.com | https://mrbilit.com\n")
        }

        // 3. قیمت کالا — دیجی‌کالا و جستجوی عمومی
        if (isPrice && !isFlight) {
            sb.append("\n🛒 کارت قیمت:\n")
            try {
                val qe = URLEncoder.encode("$query قیمت", "UTF-8")
                val c = URL("https://html.duckduckgo.com/html/?q=$qe").openConnection() as HttpURLConnection
                c.connectTimeout = 9000
                c.readTimeout = 14000
                c.setRequestProperty("User-Agent", "Mozilla/5.0")
                if (c.responseCode == 200) {
                    val html = c.inputStream.bufferedReader().use { it.readText() }
                    Regex("""class="result__a"[^>]*>([^<]+)""").findAll(html)
                        .map { it.groupValues[1].trim() }.take(6).forEach { sb.append("  • $it\n") }
                }
                c.disconnect()
            } catch (_: Exception) {}
        }

        // 4. طلا / ارز
        if (Regex("(طلا|gold|سکه|دلار|ارز|یورو|usd|eur|xau)").containsMatchIn(low)) {
            try {
                val gConn = URL("https://data-asg.goldprice.org/dbXRates/USD").openConnection() as HttpURLConnection
                gConn.connectTimeout = 8000
                gConn.readTimeout = 10000
                if (gConn.responseCode == 200) {
                    val gTxt = gConn.inputStream.bufferedReader().use { it.readText() }
                    val item = JSONObject(gTxt).optJSONArray("items")?.optJSONObject(0)
                    val xau = item?.optDouble("xauPrice", 0.0) ?: 0.0
                    if (xau > 0) sb.append("\n🥇 طلا (XAU/USD): $$xau\n")
                }
                gConn.disconnect()
            } catch (_: Exception) {}
        }

        return sb.toString().trim()
    }

    private fun shouldAutoSearchWeb(text: String): Boolean {
        val low = text.lowercase(Locale.ROOT)
        return Regex("(جستجو|سرچ|گوگل|خبر|اخبار|امروز|قیمت|نرخ|دلار|طلا|سکه|پرواز|بلیط|بلیت|هواپیما|مشهد|شیراز|کیش|آخرین|جدیدترین|search|google|news|latest|price|flight|ticket|today|2025|2026)").containsMatchIn(low)
    }

    // ===================== Main Ask =====================
    @Synchronized
    fun ask(
        text: String,
        image: Bitmap? = null,
        forceWebSearch: Boolean = false,
        forcePersona: Persona? = null,
        userDisplayName: String = ""
    ): AiResult {
        memory.autoLearnFromUserMessage(text)
        val isFa = isPersianText(text)
        val activePersona = forcePersona ?: getPersona()
        val iq = getIntelligenceLevel()
        val candidateModels = if (iq == IntelligenceLevel.DEEP_THINK) deepModels else fastModels
        val temp = if (iq == IntelligenceLevel.DEEP_THINK) 0.2 else 0.45

        val doSearch = (image == null) && (forceWebSearch || shouldAutoSearchWeb(text))
        val webContext = if (doSearch) searchWebLive(text) else ""

        val sysPrompt = buildString {
            append(activePersona.instruction)
            if (iq == IntelligenceLevel.DEEP_THINK) {
                append("\nThink step-by-step carefully. Give complete, production-ready answers.")
            }
            if (userDisplayName.isNotBlank()) append("\nUser: $userDisplayName.")
            if (isFa) append("\nبه فارسی واضح و حرفه‌ای جواب بده.")
            else append("\nReply in the same language as the user.")
            if (webContext.isNotEmpty()) {
                append("\n\n[LIVE SEARCH DATA]:\n$webContext\nUse this data directly. Do not invent facts.")
            }
            append(memory.asPromptContext())
        }

        var lastErr = ""
        for (m in candidateModels) {
            try {
                val raw = callGateway(m, text, image, sysPrompt, includeHistory = true, temperature = temp)
                    .replace(Regex("<think>[\\s\\S]*?</think>"), "")
                    .trim()
                if (raw.isNotEmpty()) {
                    val userLog = if (image != null) "[Image] $text" else text
                    history.add("user" to userLog)
                    history.add("model" to raw)
                    while (history.size > maxHistory) history.removeAt(0)
                    return AiResult(raw)
                }
            } catch (e: Exception) {
                lastErr = e.message ?: e.javaClass.simpleName
            }
        }

        if (webContext.isNotEmpty()) {
            return AiResult(if (isFa) "نتایج زنده:\n\n$webContext" else "Live results:\n\n$webContext")
        }

        return AiResult(
            if (isFa) "حالت آفلاین فعال است. می‌توانم گوشی را کنترل کنم (چراغ قوه، تماس، آلارم، صدا، یادداشت...). بگو «راهنما جارویس».
(جزئیات: $lastErr)"
            else "Offline mode. I can still control the phone — say "jarvis help".
(Detail: $lastErr)"
        )
    }

    fun generateRawFileContent(ext: String, topic: String): String? {
        val sys = "Output ONLY clean, complete raw content for a .$ext file. No markdown fences."
        for (m in deepModels) {
            try {
                val res = callGateway(m, "Format: .$ext\nTopic: $topic", null, sys, false, 0.25)
                    .replace(Regex("^```[a-zA-Z]*\\n?"), "")
                    .replace(Regex("\\n?```$"), "")
                    .trim()
                if (res.isNotEmpty()) return res
            } catch (_: Exception) {}
        }
        return null
    }

    private fun bitmapToDataUrl(bmp: Bitmap): String {
        val maxDim = 900
        val scale = minOf(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height, 1f)
        val resized = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        val baos = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 82, baos)
        return "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    private fun callGateway(
        model: String,
        text: String,
        image: Bitmap?,
        systemInstruction: String,
        includeHistory: Boolean,
        temperature: Double = 0.3
    ): String {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", systemInstruction))
        if (includeHistory) {
            for ((role, t) in history) {
                messages.put(JSONObject().put("role", if (role == "model") "assistant" else "user").put("content", t))
            }
        }
        if (image != null) {
            val arr = JSONArray()
            arr.put(JSONObject().put("type", "text").put("text", text.ifBlank { "Analyze this image carefully." }))
            arr.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", bitmapToDataUrl(image))))
            messages.put(JSONObject().put("role", "user").put("content", arr))
        } else {
            messages.put(JSONObject().put("role", "user").put("content", text))
        }

        val endpoints = listOf(getGatewayUrl(), FALLBACK_CLOUD_URL).distinct()
        var lastEx: Exception = IOException("Connection failed")

        for (ep in endpoints) {
            val effModel = if (ep.contains("pollinations.ai")) "openai" else model
            val body = JSONObject()
                .put("model", effModel)
                .put("temperature", temperature)
                .put("messages", messages)

            for (attempt in 1..2) {
                var conn: HttpURLConnection? = null
                try {
                    conn = URL(ep).openConnection() as HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 16000
                    conn.readTimeout = 70000
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    conn.setRequestProperty("User-Agent", "VexaAI/18")
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

                    if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
                    val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val choices = JSONObject(resp).optJSONArray("choices") ?: throw IOException("Empty")
                    if (choices.length() == 0) throw IOException("No choice")
                    val content = choices.getJSONObject(0).getJSONObject("message").optString("content", "")
                    if (content.isNotBlank()) return content
                } catch (e: Exception) {
                    lastEx = e
                    try { Thread.sleep(300) } catch (_: InterruptedException) {}
                } finally {
                    try { conn?.disconnect() } catch (_: Exception) {}
                }
            }
        }
        throw lastEx
    }
}
