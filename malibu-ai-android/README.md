# Malibu AI — اپلیکیشن اندروید 🤖

کلاینت بومی اندروید برای روتر هوش مصنوعی **Malibu** (`https://api.malibu.tech/v1`) با پشتیبانی کامل از مدل‌های **GLM-5.3 Flash** (و ۵۰+ مدل دیگر).

## امکانات

- 🔑 **ورود با کلید API** — کلید `mp_` را در صفحه اول وارد کنید و با `GET /v1/usage` اعتبارسنجی می‌شود
- 💬 **چت زنده (Streaming/SSE)** — نمایش تدریجی پاسخ، دکمه توقف، تلاش مجدد خطا
- 🧠 **انتخاب مدل** — دریافت زنده فهرست مدل‌ها از `GET /v1/models` + پیش‌فرض‌ها
- 📊 **بخش اطلاعات سیستم** — سقف روزانه ۱ میلیون توکن، باقی‌مانده، مصرف، شمارش معکوس بازنشانی UTC، هدرهای `X-RateLimit-*`، شناسه آخرین درخواست، Provider و تأخیر
- ⚙️ **تنظیمات کامل** — کلید، آدرس API، مدل، پرامپت سیستم، دما، حداکثر توکن، استریم، تست اتصال
- 💾 **گفتگوهای چندگانه** — ذخیره خودکار، تاریخچه، حذف با لمس بلند
- 🎨 **UI مدرن تیره** با پالت برند Malibu (سرمه‌ای `#143A45` + مرجانی `#F76B57`)، راست‌به‌چپ (RTL)
- 📝 **رندر مارک‌داون** — کد، بولد، آیتم‌ها، نقل‌قول + کپی با لمس بلند

## نصب

```bash
# فایل نهایی:
dist/MalibuAI-1.0.0.apk
```

روی دستگاه اندروید ۷ (API ۲۴) به بالا نصب کنید (امضای v2/v3).

## ساخت مجدد

زنجیره بیلد کاملاً آفلاین است و به هیچ سرور گوگل/مبن نیاز ندارد:

```bash
bash malibu-ai-android/build.sh
```

ابزارها (در `~/toolchain`):

| ابزار | منبع |
|---|---|
| JRE 21 (`java`, `keytool`) | pypi `jdk4py` |
| Kotlin 2.5.0 compiler | npm `kotlin-compiler` |
| `aapt2` | npm `aaptjs3` |
| `d8`/`R8` 8.2.2 | GitHub (build-tools 34.0.4 `lib/d8.jar`) |
| `android.jar` 34 | github `Sable/android-platforms` |
| `zipalign` + `libc++.so` | github `lipeedev/gendroid` build-tools |
| `apksigner.jar` | github `kansas1295/optapp` build-tools |

## ساختار

```
malibu-ai-android/
├── AndroidManifest.xml
├── build.sh                 # زنجیره بیلد ۸ مرحله‌ای
├── res/                     # آیکون‌های تولیدشده با Pillow + strings
├── tools/gen_icons.py
└── src/tech/malibu/assistant/
    ├── MainActivity.kt      # ناوبری تب‌ها
    ├── KeyActivity.kt       # صفحه ورود کلید API
    ├── ChatScreen.kt        # چت استریم + مارک‌داون
    ├── HistoryScreen.kt     # تاریخچه گفتگوها
    ├── SystemScreen.kt      # اطلاعات سیستم / سقف مصرف
    ├── SettingsScreen.kt    # تنظیمات
    ├── Api.kt               # کلاینت OpenAI-compatible (SSE)
    ├── Store.kt             # ذخیره‌سازی
    ├── Markdown.kt          # رندرگر مارک‌داون
    └── Ui.kt                # تم و ویجت‌ها
```

## نکته امنیتی

کلید API فقط در `SharedPreferences` دستگاه نگهداری می‌شود و مستقیماً به `api.malibu.tech` ارسال می‌گردد. اپ از `usesCleartextTraffic=false` استفاده می‌کند (فقط HTTPS).
