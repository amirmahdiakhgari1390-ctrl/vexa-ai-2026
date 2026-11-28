# Vexa AI & Wolf AI Full Repository Package

این بسته ساختار کامل مخزن را برای آپلود مستقیم در **GitHub** و استقرار روی **Cloudflare Workers (`wolf-ai`)** و **Android (`Vexa AI`)** فراهم می‌کند.

## ساختار پوشه‌ها و فایل‌ها
- `.github/workflows/deploy-worker.yml`: استقرار خودکار ورکر `wolf-ai` در کلودفلر هنگام Push به شاخه `main`
- `.gitignore`: نادیده گرفتن فایل‌های موقت و بیلد
- `wolf-ai/package.json`: اسکریپت‌های Wrangler
- `wolf-ai/wrangler.toml`: پیکربندی ورکر `wolf-ai` و اتصال `AI`
- `wolf-ai/src/index.js`: کد کامل ورکر شامل چت، جست‌وجوی عمیق (`/search`)، اسکن تصویر (`OCR`)، ساخت/اصلاح تصویر (`/image`)، ویدیو (`/video` و `/video/status`) و تولید ساختار پاورپوینت/ورد/اکسل (`/doc` و تشخیص در چت)
- `android/app/src/main/java/com/vexa/ai/office/VexaOfficeExporter.kt`: ساخت فایل‌های `.pptx`، `.docx` و `.xlsx` و اشتراک‌گذاری آن‌ها
- `android/app/src/main/java/com/vexa/ai/ui/GenerationAndTypingUi.kt`: کنترلر توقف و شروع مجدد (`GenerationController`)، دکمه مکث (`SendOrPauseButton`) و انیمیشن حرفه‌ای (`ProThinkingAnimationBubble`)
- `android/app/src/main/res/xml/vexa_file_paths.xml`: مسیر `FileProvider` برای اشتراک‌گذاری فایل‌های خروجی
