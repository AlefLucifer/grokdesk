# 🏎️ Neon Racer — بازی مسابقه‌ای اندروید

بازی مسابقه‌ای حرفه‌ای سبک **Need for Speed** برای موبایل — کاملاً بومی اندروید (Java + SurfaceView)،
**بدون وب‌اپ**، خروجی: یک فایل APK قابل نصب.

## ⬇️ دانلود و نصب

1. فایل APK را از **GitHub Releases** دانلود کنید:
   **[NeonRacer-v1.0.0.apk](https://github.com/AlefLucifer/grokdesk/releases/download/v1.0.0/NeonRacer-v1.0.0.apk)**
2. روی گوشی Android 7 (API 24) به بالا فایل را باز کنید.
3. اگر پیام «نصب از منبع ناشناس» را دید، گزینهٔ مجاز بودن نصب برای مرورگور/فایل‌منیجر را روشن کنید.
4. نصب → بازی کنید. نیازی به اینترنت ندارد (به‌جز رتبه‌بندی آنلاین).

## 🎮 امکانات بازی

| بخش | جزئیات |
|---|---|
| گرافیک | جادهٔ پرسپکتیو سه‌بعدی (pseudo-3D)، شهر شب نئونی، تابلوهای تبلیغاتی، چراغ خیابانی، مه، خطوط سرعت، لرزش دوربین |
| حالت‌ها | **QUICK RACE** (چک‌پوینت + تایمر) و **WANTED** (فرار از پلیس، گرید ۱ تا ۵، ۳ ضربه زره = دستگیری) |
| ماشین‌ها | ۳ ماشین با آمار متفاوت (SPEED / ACCEL / GRIP) که با امتیاز باز می‌شوند — گاراژ |
| گیم‌پلی | نیترو (N2O)، نزدیک‌شدن خطرناک (NEAR MISS)، سبقت، دیوارهای کنار جاده، ترافیک زنده |
| کنترل | دکمه‌های لمسی چندلمسی (چپ/راست/گاز/ترمز/نیترو/مکث) + پشتیبانی کیبورد |
| صدا | ۱۰ افکت صوتی سنتزشده در کد (موتور با دور موتور متغیر، آژیر پلیس، نیترو، تصادف…) + لرزش گوشی |
| آنلاین | رتبه‌بندی جهانی روی **Supabase** — امتیاز بعد از هر مسابقه خودکار ارسال می‌شود |
| ذخیره | بهترین امتیاز، امتیاز بانک، ماشین‌های بازشده، نام بازیکن (SharedPreferences) |

## 🛠️ ساخت محلی APK

نیاز: JDK 17 + Android SDK (platform 34) + Gradle 8.7

```bash
cd neon-racer
gradle assembleRelease
# خروجی: app/build/outputs/apk/release/app-release.apk
```

ساخت امضای انتشار (یک بار):

```bash
keytool -genkeypair -keystore release.p12 -storetype PKCS12 -alias neonracer \
  -keyalg RSA -keysize 2048 -validity 36500 \
  -storepass <PASSWORD> -keypass <PASSWORD> \
  -dname "CN=Neon Racer, O=AlefLucifer, C=FI"
```

## 🧩 معماری کد (صفر تا صد، بدون کتابخانهٔ ثالث)

```
neon-racer/
├── app/src/main/java/ai/arena/neonracer/
│   ├── MainActivity.java          # اکتیویتی تمام‌صفحه، افقی، immersive
│   ├── GameView.java              # حلقهٔ رندر ۶۰fps، ورودی لمسی، منوها، ذخیره‌سازی
│   ├── core/                      # ✅ خالص جاوا (قابل تست بدون اندروید)
│   │   ├── Track.java             # مدل جاده: segment، منحنی، تپه، پروجکشن
│   │   ├── GameCore.java          # فیزیک، ترافیک، پلیس، امتیاز، ذرات، چک‌پوینت
│   │   ├── CarSpec.java           # آمار ۳ ماشین
│   │   ├── Leaderboard.java       # کلاینت Supabase REST (async، fail-soft)
│   │   ├── Input.java / Config.java
│   ├── render/Renderer.java       # رندر Canvas: آسمان، اسکای‌لاین، جاده، ماشین‌ها، HUD، منوها
│   ├── audio/SoundManager.java    # سنتز WAV در حافظه + SoundPool (لوپ موتور/آژیر)
│   └── ui/Controls.java           # چیدمان دکمه‌ها و hit-test
├── tools/SimTest.java             # تست شبیه‌سازی بدون گرافیک (سراسر منطق)
└── .github/workflows/neon-racer-apk.yml  # ساخت و انتشار خودکار APK
```

**نکتهٔ معماری:** `core/` هیچ وابستگی به اندروید ندارد و با `javac/ecj` خالص کامپایل و تست می‌شود؛
لایهٔ گرافیک/صدا/ورودی فقط در `render`، `audio` و `GameView` است.

## 🔗 ابزارهای پروژه (کانکتورها)

- **GitHub Actions** — ساخت و انتشار خودکار APK روی هر تگ `v*`
- **Supabase** — پروژهٔ `neon-racer` (eu-west-1) با جدول `leaderboard` و RLS عمومی (insert+select)
- **Linear** — پروژهٔ «Neon Racer — NFS-style Android Game» و تسک‌های پیشرفت
- **Notion** — صفحهٔ داکیومنت دیزاین و پیشرفت بازی

## 📜 لایسنس

MIT —见 [LICENSE](../LICENSE).
