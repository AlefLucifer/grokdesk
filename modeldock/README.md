# مدل‌یار · MODELDOCK

اپ اندرویدی فارسی برای کشف مدل‌های وزن‌باز، بررسی مجوز و حجم، دانلود از مخزن اصلی و اجرای محلیِ مدل‌های چت سازگار.

## دانلود APK آزمایشی

[دانلود مستقیم ModelDock 0.2.0-preview برای Android arm64](https://github.com/AlefLucifer/grokdesk/releases/download/modeldock-v0.2.0-preview/modeldock-0.2.0-preview.apk) · [صفحهٔ انتشار و SHA-256](https://github.com/AlefLucifer/grokdesk/releases/tag/modeldock-v0.2.0-preview)

APK با کلید debug امضا شده و برای آزمایش است، نه انتشار Play Store. فقط روی دستگاهی نصب کن که به ساخت آزمایشی آن اعتماد داری.

## قابلیت‌ها

- چهار کاتالوگ جدا: **گفت‌وگو، تصویر، ویدیو و پژوهش**؛ جست‌وجو، جزئیات فایل و مجوز و فهرست آفلاین.
- خواندن محلی RAM آزاد، RAM کل و فضای ذخیره‌سازی آزاد؛ دریافت و اجرای مدل پیش از شروع دوباره بررسی می‌شود.
- دانلود با Android DownloadManager در `Download/ModelDock`، اعلان سیستم، نمایش پیشرفت و Wi-Fi به‌عنوان انتخاب پیش‌فرض.
- **گفت‌وگوی محلی در خود ModelDock:** بارگذاری فایل کامل GGUF، چت تعاملی با خروجی زنده، توقف تولید، پاک‌کردن مکالمه و آزادکردن RAM.
- موتور `llama.cpp` با backend CPU بومی، مخصوص `arm64-v8a`. APK به‌صورت عمدی مدلِ ازپیش‌نصب‌شده ندارد.
- گزینهٔ انتقال به برنامهٔ Android دیگر برای فایل‌هایی که این موتور اجرا نمی‌کند.

## دامنهٔ اجرای مدل در این پیش‌نمایش

اجرای داخلی در حال حاضر فقط برای **مدل گفت‌وگوی متنیِ تک‌فایلی با پسوند `.gguf`** است؛ فایل Safetensors، shardهای چندفایلی، و مدل تصویر، ویدیو یا embedding در این نسخه اجرا نمی‌شوند. گوشی آزمایشی مشخصی در دسترس نبوده؛ بنابراین هیچ ادعایی دربارهٔ سرعت، دما یا اجرای موفق روی همهٔ دستگاه‌ها نمی‌کنیم. پشتیبانی runtime به ABI `arm64-v8a` محدود است.

مدل بدون کپی دوم از فایل DownloadManager باز می‌شود. برای جلوگیری از فشار بی‌رویه، پیش از بارگذاری حداقل RAM آزاد تخمینی با قاعدهٔ `max(768 MiB, 1.2 × حجم فایل + 384 MiB)` سنجیده می‌شود؛ در زمان دانلود نیز حداقل 128 MiB فضای حاشیه و هنگام اجرا حداقل 256 MiB فضای آزاد لازم است. این اعداد **محافظه‌کارانه و تقریبی‌اند، نه تضمین اجرا**: حافظهٔ واقعی مدل به معماری، quantization، context و Android بستگی دارد و سیستم‌عامل ممکن است برنامه را متوقف کند. بستن برنامه‌های دیگر و انتخاب GGUF کم‌حجم‌تر می‌تواند کمک کند.

فایل‌های gated، توکن‌ها و محدودیت‌های ناشر دور زده نمی‌شوند. دانلود تک shard به‌عنوان مدل کامل معرفی نمی‌شود.

## ساخت APK

نیاز: JDK 17، Gradle 8.13، Android SDK platform 36، NDK `29.0.13113456` و CMake `3.31.6`. Gradle برای build بومی، منبع llama.cpp را از commit ثابت دریافت و SHA-256 آن را بررسی می‌کند؛ اتصال به GitHub/codeload در مرحلهٔ build لازم است.

```bash
cd modeldock
gradle assembleDebug
# app/build/outputs/apk/debug/app-debug.apk
```

بررسی‌های مستقل از Android SDK:

```bash
python3 tools/check_sources.py
node --check app/src/main/assets/www/app.js
```

CI علاوه بر build و امضای APK، وجود `lib/arm64-v8a/libmodeldock_runtime.so` در APK را کنترل می‌کند و پس از push همین شاخه، APK و SHA-256 را در GitHub Release منتشر می‌کند.

## Runtime و مجوز

Runtime بر پایهٔ مثال Android پروژهٔ [`ggml-org/llama.cpp`](https://github.com/ggml-org/llama.cpp) در commit `7b923e60af99239b876f33c192b736623ab573cf` است؛ منبع با SHA-256 ثابت در CMake پین شده و مجوز MIT آن در [`third_party/LLAMA_CPP_LICENSE`](third_party/LLAMA_CPP_LICENSE) آمده است. فایل JNI از مثال رسمی اقتباس شده و به کد chat/template و sampling همان نسخه لینک می‌شود.

## حریم خصوصی

- دانلود مدل و درخواست کاتالوگ مستقیماً با Hugging Face انجام می‌شود؛ حساب، کلید API، backend، analytics یا Supabase لازم نیست.
- پیام‌های چت به API شبکه فرستاده نمی‌شوند؛ استنتاج توسط runtime محلی روی CPU انجام می‌شود.
- مشخصات دستگاه فقط برای نمایش سازگاری و کنترل RAM/فضای آزاد روی همان گوشی خوانده می‌شوند.
- مدل‌یار هیچ وزن مدلی را در APK قرار نمی‌دهد و مجوز مخزن gated را دور نمی‌زند.

## پیش‌نمایش رابط وب

رابط از فایل‌های HTML/CSS/JS محلی بارگذاری می‌شود. پیش‌نمایش وب کاتالوگ را نمایش می‌دهد، اما به JNI دسترسی ندارد و نمی‌تواند مدل اجرا کند:

```bash
python3 -m http.server 4173 --bind 0.0.0.0 --directory app/src/main/assets/www
```
