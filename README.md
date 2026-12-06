# Vexa AI Android - نسخه ۱۸ Pro

## ویژگی‌های این نسخه

- **کدنویسی حرفه‌ای**: سیستم پرامپت بسیار قوی + اولویت مدل‌های DeepSeek و Qwen
- **ساخت عکس قوی‌تر**: پرامپت‌های غنی‌شده + چند منبع (Worker + Flux + Pollinations)
- **جستجوی زنده قوی**: استفاده از Worker /search + قیمت طلا و منابع دیگر
- **ساخت ویدیو سینمایی**: تولید چند فریم باکیفیت و تبدیل به MP4
- **تحلیل تصویر (Vision)**
- **تاریخچه گفتگو، حافظه، تم‌ها، چندزبانه‌گی**
- تمام قابلیت‌های قبلی (تماس، پیامک، آلارم، فایل و...)

## نحوه ساخت APK

1. Android Studio را باز کنید
2. پوشه VexaAI-Android را Import کنید
3. صبر کنید Gradle Sync انجام شود
4. Build > Build Bundle(s) / APK(s) > Build APK(s)

یا با دستور:
```bash
./gradlew assembleDebug
```

APK در مسیر زیر ساخته می‌شود:
`app/build/outputs/apk/debug/app-debug.apk`

## تنظیم آدرس Worker

در تنظیمات اپ (آیکون تنظیمات) می‌توانید آدرس Cloudflare Worker را تغییر دهید.
