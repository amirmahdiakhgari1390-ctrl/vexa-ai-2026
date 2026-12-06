package com.vexa.ai

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/** کنترل گوشی به سبک جارویس — همه دستورات محلی و آفلاین */
class PhoneActions(private val ctx: Context) {

    private var torchOn = false
    private data class AppInfo(val label: String, val pkg: String)

    private fun fold(s: String) =
        s.lowercase(Locale.ROOT).replace('\u200c', ' ').replace('ي', 'ی').replace('ك', 'ک').trim()

    private fun launch(intent: Intent): Boolean = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        true
    } catch (_: Exception) { false }

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    private fun installedApps(): List<AppInfo> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0).map {
            AppInfo(fold(it.loadLabel(pm).toString()), it.activityInfo.packageName)
        }
    }

    fun openApp(name: String, isFa: Boolean): String {
        val n = fold(name)
        val app = installedApps().firstOrNull { it.label == n || it.label.contains(n) }
            ?: return if (isFa) "برنامه‌ای با نام «$name» پیدا نشد." else "App \"$name\" not found."
        val intent = ctx.packageManager.getLaunchIntentForPackage(app.pkg)
            ?: return if (isFa) "امکان اجرای «${app.label}» وجود ندارد." else "Cannot launch ${app.label}."
        return if (launch(intent)) {
            if (isFa) "در حال باز کردن ${app.label}..." else "Opening ${app.label}..."
        } else if (isFa) "خطا در باز کردن ${app.label}." else "Failed to open ${app.label}."
    }

    fun listApps(isFa: Boolean): String {
        val apps = installedApps().map { it.label }.sorted().take(40)
        return if (isFa) "برنامه‌های نصب‌شده:\n" + apps.joinToString("، ")
        else "Installed apps:\n" + apps.joinToString(", ")
    }

    fun torch(on: Boolean?, isFa: Boolean): String = try {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return if (isFa) "این دستگاه چراغ قوه ندارد." else "No flashlight."
        torchOn = on ?: !torchOn
        cm.setTorchMode(id, torchOn)
        if (torchOn) (if (isFa) "چراغ قوه روشن شد." else "Flashlight on.")
        else (if (isFa) "چراغ قوه خاموش شد." else "Flashlight off.")
    } catch (_: Exception) {
        if (isFa) "خطا در کنترل چراغ قوه." else "Flashlight error."
    }

    fun volume(direction: Int, isFa: Boolean): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return when (direction) {
            1 -> {
                repeat(3) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI) }
                if (isFa) "صدا زیاد شد." else "Volume up."
            }
            -1 -> {
                repeat(3) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
                if (isFa) "صدا کم شد." else "Volume down."
            }
            2 -> {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), AudioManager.FLAG_SHOW_UI)
                if (isFa) "صدا حداکثر شد." else "Volume max."
            }
            else -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                if (isFa) "صدا قطع شد." else "Muted."
            }
        }
    }

    fun setRingerMode(silent: Boolean, isFa: Boolean): String = try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.ringerMode = if (silent) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
        if (silent) (if (isFa) "حالت ویبره فعال شد." else "Vibrate mode.")
        else (if (isFa) "حالت عادی صدا فعال شد." else "Normal ringer.")
    } catch (_: Exception) {
        if (isFa) "مجوز لازم است." else "Permission required."
    }

    fun mediaControl(action: String, isFa: Boolean): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return try {
            val key = when (action) {
                "next" -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                "prev" -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
                else -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            }
            am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, key))
            am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, key))
            when (action) {
                "next" -> if (isFa) "آهنگ بعدی." else "Next track."
                "prev" -> if (isFa) "آهنگ قبلی." else "Previous track."
                else -> if (isFa) "پخش/توقف." else "Play/Pause."
            }
        } catch (_: Exception) {
            if (isFa) "کنترل مدیا پشتیبانی نمی‌شود." else "Media control unsupported."
        }
    }

    fun battery(isFa: Boolean): String {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        if (level < 0) return if (isFa) "وضعیت باتری در دسترس نیست." else "Battery unavailable."
        val pct = level * 100 / scale
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return if (isFa) "شارژ باتری $pct٪" + if (charging) " (در حال شارژ)" else ""
        else "Battery $pct%" + if (charging) " (Charging)" else ""
    }

    fun deviceInfo(isFa: Boolean): String {
        return if (isFa) "دستگاه: ${Build.BRAND} ${Build.MODEL}\nاندروید: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        else "Device: ${Build.BRAND} ${Build.MODEL}\nAndroid: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    }

    fun currentTime(isFa: Boolean): String {
        val cal = Calendar.getInstance()
        val h = cal.get(Calendar.HOUR_OF_DAY)
        val m = cal.get(Calendar.MINUTE)
        val date = SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date())
        return if (isFa) "ساعت $h:${m.toString().padStart(2,'0')} — $date" else "Time $h:${m.toString().padStart(2,'0')} — $date"
    }

    fun openWifiPanel(isFa: Boolean): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && launch(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)))
            if (isFa) "پنل اینترنت باز شد." else "Internet panel opened."
        else if (launch(Intent(Settings.ACTION_WIFI_SETTINGS)))
            if (isFa) "تنظیمات وای‌فای باز شد." else "Wi-Fi settings opened."
        else if (isFa) "خطا." else "Failed."

    fun openBluetoothSettings(isFa: Boolean): String =
        if (launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
            if (isFa) "تنظیمات بلوتوث باز شد." else "Bluetooth settings opened."
        else if (isFa) "خطا." else "Failed."

    fun openDisplaySettings(isFa: Boolean): String =
        if (launch(Intent(Settings.ACTION_DISPLAY_SETTINGS)))
            if (isFa) "تنظیمات نمایش باز شد." else "Display settings opened."
        else if (isFa) "خطا." else "Failed."

    fun openLocationSettings(isFa: Boolean): String =
        if (launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
            if (isFa) "تنظیمات موقعیت باز شد." else "Location settings opened."
        else if (isFa) "خطا." else "Failed."

    fun openSoundSettings(isFa: Boolean): String =
        if (launch(Intent(Settings.ACTION_SOUND_SETTINGS)))
            if (isFa) "تنظیمات صدا باز شد." else "Sound settings opened."
        else if (isFa) "خطا." else "Failed."

    private fun resolveTarget(target: String): Pair<String, String>? {
        val t = target.trim()
        if (t.matches(Regex("^[+\\d\\s\\-()]{5,}$"))) return t.filter { it.isDigit() || it == '+' } to t
        if (!granted(Manifest.permission.READ_CONTACTS)) return null
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        ctx.contentResolver.query(uri, projection, null, null, null)?.use { c ->
            val ni = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val pi = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) {
                val name = c.getString(ni) ?: continue
                if (fold(name).contains(fold(t))) return (c.getString(pi) ?: continue) to name
            }
        }
        return null
    }

    fun call(target: String, isFa: Boolean): String {
        if (!granted(Manifest.permission.CALL_PHONE))
            return if (isFa) "مجوز تماس لازم است." else "Call permission required."
        val resolved = resolveTarget(target)
            ?: return if (isFa) "مخاطب یا شماره پیدا نشد." else "Contact/number not found."
        return if (launch(Intent(Intent.ACTION_CALL, Uri.parse("tel:${resolved.first}"))))
            if (isFa) "در حال تماس با ${resolved.second}..." else "Calling ${resolved.second}..."
        else if (isFa) "خطا در تماس." else "Call failed."
    }

    fun sendSms(target: String, message: String, isFa: Boolean): String {
        if (!granted(Manifest.permission.SEND_SMS))
            return if (isFa) "مجوز پیامک لازم است." else "SMS permission required."
        val resolved = resolveTarget(target)
            ?: return if (isFa) "گیرنده پیدا نشد." else "Recipient not found."
        return try {
            SmsManager.getDefault().sendTextMessage(resolved.first, null, message, null, null)
            if (isFa) "پیامک به ${resolved.second} ارسال شد." else "SMS sent to ${resolved.second}."
        } catch (_: Exception) {
            if (isFa) "خطا در ارسال پیامک." else "SMS failed."
        }
    }

    fun sendWhatsApp(target: String, message: String, isFa: Boolean): String {
        val number = resolveTarget(target)?.first?.filter { it.isDigit() || it == '+' }
            ?: target.filter { it.isDigit() || it == '+' }
        if (number.length < 8) return if (isFa) "شماره معتبر نیست." else "Invalid number."
        val url = "https://wa.me/$number?text=" + Uri.encode(message)
        return if (launch(Intent(Intent.ACTION_VIEW, Uri.parse(url))))
            if (isFa) "واتساپ باز شد." else "WhatsApp opened."
        else if (isFa) "واتساپ پیدا نشد." else "WhatsApp not found."
    }

    fun navigateTo(destination: String, isFa: Boolean): String {
        val gmm = Uri.parse("google.navigation:q=" + Uri.encode(destination))
        if (launch(Intent(Intent.ACTION_VIEW, gmm).setPackage("com.google.android.apps.maps")))
            return if (isFa) "مسیریابی شروع شد." else "Navigation started."
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(destination)))
        return if (launch(web)) if (isFa) "نقشه باز شد." else "Maps opened."
        else if (isFa) "خطا." else "Failed."
    }

    fun playYouTube(query: String, isFa: Boolean): String {
        if (launch(Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube://results?search_query=" + Uri.encode(query)))))
            return if (isFa) "یوتیوب باز شد." else "YouTube opened."
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query)))
        return if (launch(web)) if (isFa) "یوتیوب در مرورگر باز شد." else "YouTube in browser."
        else if (isFa) "خطا." else "Failed."
    }

    fun openUrl(url: String, isFa: Boolean): String {
        var u = url.trim()
        if (!u.startsWith("http")) u = "https://$u"
        return if (launch(Intent(Intent.ACTION_VIEW, Uri.parse(u))))
            if (isFa) "لینک باز شد." else "Link opened."
        else if (isFa) "خطا." else "Failed."
    }

    fun searchWeb(query: String, isFa: Boolean): String {
        if (launch(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", query)))
            return if (isFa) "جستجو باز شد." else "Search opened."
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query)))
        return if (launch(web)) if (isFa) "گوگل باز شد." else "Google opened."
        else if (isFa) "خطا." else "Failed."
    }

    fun openCamera(isFa: Boolean): String =
        if (launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)))
            if (isFa) "دوربین باز شد." else "Camera opened."
        else if (isFa) "خطا." else "Failed."

    fun openGallery(isFa: Boolean): String =
        if (launch(Intent(Intent.ACTION_VIEW).setType("image/*")))
            if (isFa) "گالری باز شد." else "Gallery opened."
        else if (isFa) "خطا." else "Failed."

    fun readClipboard(isFa: Boolean): String {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()
        return if (text.isNullOrEmpty()) if (isFa) "کلیپ‌بورد خالی است." else "Clipboard empty."
        else if (isFa) "کلیپ‌بورد:\n$text" else "Clipboard:\n$text"
    }

    fun copyToClipboard(text: String, isFa: Boolean): String {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Vexa", text))
        return if (isFa) "کپی شد." else "Copied."
    }

    fun flipCoin(isFa: Boolean): String {
        val r = if (Random.nextBoolean()) if (isFa) "شیر" else "Heads" else if (isFa) "خط" else "Tails"
        return if (isFa) "سکه: $r" else "Coin: $r"
    }

    fun rollDice(isFa: Boolean): String {
        val n = Random.nextInt(1, 7)
        return if (isFa) "تاس: $n" else "Dice: $n"
    }

    fun randomPassword(len: Int = 12, isFa: Boolean): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789@#%&*"
        val pass = (1..len.coerceIn(6, 32)).map { chars[Random.nextInt(chars.length)] }.joinToString("")
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("Vexa Password", pass))
        return if (isFa) "رمز ساخته و کپی شد: $pass" else "Password: $pass"
    }

    fun calculate(expr: String, isFa: Boolean): String = try {
        val clean = expr.replace("×", "*").replace("÷", "/").replace(" ", "")
        val result = Calc.eval(clean)
        if (isFa) "نتیجه: $result" else "Result: $result"
    } catch (_: Exception) {
        if (isFa) "عبارت قابل محاسبه نیست." else "Cannot calculate."
    }

    fun timer(seconds: Int, isFa: Boolean): String {
        val i = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceIn(1, 86400))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return if (launch(i)) if (isFa) "تایمر ${seconds}ث تنظیم شد." else "Timer: ${seconds}s"
        else if (isFa) "خطا." else "Failed."
    }

    fun alarm(hour: Int, minute: Int, isFa: Boolean): String {
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            .putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return if (launch(i))
            if (isFa) "آلارم $hour:${minute.toString().padStart(2,'0')}" else "Alarm %02d:%02d".format(hour, minute)
        else if (isFa) "خطا." else "Failed."
    }

    private val notesFile get() = File(ctx.filesDir, "vexa_notes.txt")

    fun saveNote(text: String, isFa: Boolean): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        notesFile.appendText("[$stamp] $text\n")
        return if (isFa) "یادداشت ذخیره شد." else "Note saved."
    }

    fun readNotes(isFa: Boolean): String {
        if (!notesFile.exists()) return if (isFa) "یادداشتی نیست." else "No notes."
        val last = notesFile.readLines().filter { it.isNotBlank() }.takeLast(8)
        if (last.isEmpty()) return if (isFa) "یادداشتی نیست." else "No notes."
        return if (isFa) "یادداشت‌ها:\n" + last.joinToString("\n") { "• " + it.substringAfter("] ") }
        else "Notes:\n" + last.joinToString("\n") { "• " + it.substringAfter("] ") }
    }

    fun clearNotes(isFa: Boolean): String {
        if (notesFile.exists()) notesFile.delete()
        return if (isFa) "یادداشت‌ها پاک شدند." else "Notes cleared."
    }

    fun jarvisHelp(isFa: Boolean): String = if (isFa) {
        """دستورات کنترل گوشی (آفلاین — مثل جارویس):
• اپ: «اینستاگرام را باز کن»
• چراغ قوه روشن/خاموش
• صدا زیاد/کم/قطع | ویبره
• تماس: «به مامان زنگ بزن»
• پیامک: «به علی بگو فردا میام»
• آلارم ساعت ۷:۳۰ | تایمر ۱۰ دقیقه
• باتری | ساعت | اطلاعات گوشی
• وای‌فای | بلوتوث | موقعیت
• دوربین | گالری
• پخش/توقف/بعدی موسیقی
• یادداشت ذخیره کن
• محاسبه: ۲۵۰×۱۲
• مسیریابی | یوتیوب | جستجو
• راهنما جارویس"""
    } else {
        """Phone control (offline Jarvis-style):
• Open apps, flashlight, volume, vibrate
• Call / SMS / WhatsApp
• Alarm / timer
• Battery, time, device info
• Wi-Fi, Bluetooth, location panels
• Camera, gallery, media controls
• Notes, calculator
• Navigate, YouTube, web search
• Say: jarvis help"""
    }
}
