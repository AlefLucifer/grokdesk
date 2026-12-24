# گزارش: بهترین پروژه‌های GitHub برای طراحی UI اندروید + نصب اسکیل‌های حرفه‌ای

تاریخ: ۲۰۲۶-۱۲-۲۴ · برای اپلیکیشن **Malibu AI** (اپ چت فارسی، Kotlin دست‌ساز بدون Gradle، UI شیشه‌ای/گلس، راست‌چین)

---

## خلاصه اجرایی

| آیتم | نتیجه |
|---|---|
| جستجوهای GitHub | ۷ جستجوی مخزن + ۶ جستجوی کد (SKILL.md) + بررسی ساختار ۱۲ مخزن |
| اسکیل نصب‌شده | **۹ مخزن → ۷۷ اسکیل جدید** |
| مجموع اسکیل‌های پروژه | **۱۶۰** در `.agents/skills/` (+ ۱۶۰ لینک در `.claude/skills/`) |
| مراجع نصب‌شده | ۳ مخزن در `design-refs/` (۲۷MB، فقط کد/مستندات، بدون اسکرین‌شات) |
| فایل راهنما | `AGENTS.md` → خط جدید برای کارهای UI |

**نکته مهم:** اپ ما بدون Gradle ساخته می‌شود، یعنی **کتابخانه‌های AAR/Compose قابل استفاده مستقیم نیستند**. به همین دلیل به جای نصب لایبرری، **«دانش طراحی»** نصب شد: اسکیل‌هایی که به ایجنت می‌گویند UI را چطور طراحی، نقد و اجرا کند + مستندات و نمونه‌کد مرجع.

---

## بخش ۱ — پروژه‌های برتر اندروید/UI که پیدا شد

### نصب‌شده (مرجع در `design-refs/`)

| پروژه | ⭐ | چیست | سرنوشت |
|---|---|---|---|
| `wasabeef/awesome-android-ui` | **59,116** | فهرست طلایی UI/UX اندروید (صدها لایبرری و ایده) | ✅ کل README در `design-refs/awesome-android-ui.md` |
| `material-components/material-components-android` | **17,510** | کامپوننت‌های رسمی Google Material + مستندات مشخصات | ✅ فقط پوشه `docs/` (۶۰ سند Markdown) |
| `android/animation-samples` | **2,595** | ۱۱ نمونه رسمی انیمیشن اندروید (ترنزیشن، Motion، Reveal…) | ✅ فقط کد `app`/`Application` (۱۷۱ فایل جاوا/کاتلین) |

### فهرست‌های معتبر دیگر (مطالعه‌شده، بدون کلون برای صرفه‌جویی)

| پروژه | ⭐ | توضیح |
|---|---|---|
| `JStumpp/awesome-android` | 12,564 | فهرست کلی پکیج‌ها و منابع اندروید |
| `snowdream/awesome-android` | 5,896 | لیست لایبرری‌های گیت‌هاب |
| `topendigg/awesome-github-android-ui` | 5,803 | مجموعه پروژه‌های UI اندروید (چینی) |
| `wasabeef/awesome-android-libraries` | 5,530 | لیست الفبایی لایبرری‌ها |
| `navasmdc/MaterialDesignLibrary` | 8,900 | کتابخانه Material قدیمی ❌ منسوخ |
| `rey5137/material` | 5,925 | کامپوننت‌های متحرک قدیمی ❌ منسوخ |
| `toddway/MaterialTransitions` | 1,218 | نمونه ترنزیشن Material |
| `pchmn/MaterialChipsInput` | 2,602 | کامپوننت چیپ ❌ نیازمند Gradle |

**چرا کتابخانه‌ها نصب نشدند؟** همهٔ این‌ها AAR/Gradle می‌خواهند. APK ما با ابزار دستی (aapt2 + d8 + apksigner) ساخته می‌شود؛ پس **کد نمونه + مشخصات + اسکیل** برد دارد، کتابخانه نه.

### مخزن‌های «اسکیل» که بررسی شد ولی یکجا نصب نشدند

| مخزن | ⭐ | دلیل |
|---|---|---|
| `thesreallyhim/awesome-claude-code` | 60,682 | فقط فهرست لینک |
| `sickn33/agentic-awesome-skills` | 54,900 | ۳٬۹۴۶ اسکیل → خیلی زیاد؛ به‌جایش ۹ مخزن هدفمند انتخاب شد |
| `bergside/awesome-design-skills` | 4,169 | فهرست ۶۷ اسکیل طراحی → از دل آن‌ها بهترین‌ها انتخاب شد |
| `theilcheng/awesome-agent-skills` | 6,532 | فهرست/آموزش |

---

## بخش ۲ — اسکیل‌های حرفه‌ای نصب‌شده (۹ مخزن، ۷۷ اسکیل)

همه در `.agents/skills/` کپی شدند و از طریق `.claude/skills/` هم در دسترس‌اند.

### ۱) `piyushverma0/android-agent-skills` ⭐15 — **۲۷ اسکیل** ✅
`android-architecture` · `android-setup` · `android-testing` · `compose-ui` · `compose-animation` · `compose-navigation` · `design-tokens` · `design-system` · `material3` · `kotlin-patterns` · `gradle` · `hilt-di` · `retrofit` · `room-database` · `datastore` · `offline-first` · `firebase` · `supabase-android` · `notifications` · `permissions` · `biometrics` · `security` · `performance` · `adaptive-ui` · `accessibility` · `ci-cd-android` · `play-store-release`
**کاربرد:** مهندسی درست اندروید — معماری، دسترس‌پذیری (A11y)، توکن‌های طراحی، انتشار در پلی‌استور.

### ۲) `plugin87/ux-ui-agent-skills` ⭐3,348 — **۲۴ اسکیل جدید** ✅ (حرفه‌ای‌ترین بسته)
`ux-writing` · `brandkit` · `critique` · `design-review` · `design-qa` · `design-code` · `design-component` · `design-doctrine` · `design-screen` · `a11y-audit` · `apply-aesthetic` · `redesign` · `prototype` · `token-build` · `migrate-design-system` · `figma-integration` · `image-to-code` · `data-dashboard` · `gate` · `governance` · `grill-me` · `observe` · `scaffold-project` · `ship` (+ دو اسکیل مشترک `design-tokens` و `performance`)
**کاربرد:** نقد و بازطراحی UI، ممیزی دسترس‌پذیری، یکدستی برند (مثل اپ رسمی GLM)، متن رابط کاربری.

### ۳) `skydashnet/material-design-3-ui-skill` ⭐512 — **۱ اسکیل** ✅
`material-design-3-ui`
**کاربرد:** مشخصات کامل Material 3 — پالت رنگ (tonal)، تایپوگرافی، شکل‌ها، کامپوننت‌ها، حالت‌ها. مرجع اصلی برای «حرفه‌ای‌تر از اپ رسمی GLM».

### ۴) `SAeedajf/ui-ux-skill` ⭐1 — **۱۵ اسکیل** ✅
`persian-rtl-localization` · `color-systems` · `design-systems` · `visual-hierarchy` · `forms-input` · `navigation-controls` · `interaction-patterns` · `interface-layout` · `information-architecture` · `responsive-design` · `accessibility-inclusive-design` · `ui-ux-review` · `ux-discovery` · `journey-mapping` · `ethical-persuasion`
**کاربرد:** **فارسی و راست‌چین** + سلسله‌مراتب بصری و رنگ — مستقیم روی چت فارسی ما.

### ۵) `theSURENA/PatoghBot-2` ⭐0 — **۴ اسکیل** ✅
`persian-rtl-ui` · `patoghbot-rules` · `builder-prompt-checklist` · `verify-fix-on-live-state`
**کاربرد:** `persian-rtl-ui` = اصول UI راست‌چین فارسی (آینه‌سازی، جهت متن، آیکون‌ها). بقیه قواعد کمکی تأیید تغییرات.

### ۶) `xenitV1/liquid-glass-skill` ⭐39 — **۱ اسکیل** ✅
`apple-liquid-glass`
**کاربرد:** سبک گلس/شیشه‌ای مایع — دقیقاً همان هویت بصری فعلی Malibu (`Glass.kt`، حباب‌ها، aurora).

### ۷) `Moddingflow/better-design` ⭐133 — **۱ اسکیل** ✅
`better-design`
**کاربرد:** جهت‌دهی هنری (art direction) — ترکیب‌بندی، فضای خالی، ضرباهنگ بصری تا UI «زیبا» شود نه فقط «درست».

### ۸) `MoonlightByte/kiln` ⭐4 — **۲ اسکیل** ✅
`android-design` · `ios-design`
**کاربرد:** قواعد طراحی بومی هر پلتفرم (Android vs iOS) — از اشتباهات رایج در اپ‌های وب‌نما جلوگیری می‌کند.

### ۹) `touchine-ojo/OJO-Design-Skills` ⭐235 — **۲ اسکیل** ✅
`app-ui-ux-best-practices` · `pixel-paper-editorial`
**کاربرد:** بهترین شیوه‌های UI/UX اپلیکیشن + سبک ادیتوریال (چیدمان مجله‌ای برای صفحات مثل بازار/استودیو).

---

## بخش ۳ — مراجع نصب‌شده در `design-refs/`

```
design-refs/
├── awesome-android-ui.md          # فهرست ۵۹هزار ستاره‌ای UI اندروید (۶۴KB متن خالص)
├── animation-samples/             # نمونه‌های رسمی گوگل: ترنزیشن، Motion، Reveal، Interpolator…
│   └── */app|Application/src/...  # ۱۷۱ فایل جاوا/کاتلین قابل کپی
└── material-components-android/   # فقط docs/: ۶۰ سند مشخصات رسمی Material
```

(کلون‌ها با `--filter=blob:none --sparse` فقط-کد/مستندات انجام شدند تا حجم کل ۲۷MB بماند.)

---

## بخش ۴ — نحوه استفاده

1. **خودکار:** خط زیر به `AGENTS.md` اضافه شد؛ هر ایجنتی که روی این ریپو کار کند، قبل از کار UI اسکیل‌های درست را لود می‌کند:
   > For any UI / design task on the MalibuAI Android app, load the relevant design skills from `.agents/skills/` first — start with `material-design-3-ui`, `persian-rtl-ui`, `persian-rtl-localization`, `apple-liquid-glass`, `better-design`, `app-ui-ux-best-practices`, `ux-writing`, `brandkit`, `design-tokens`, `design-system` …
2. **لیست کامل:** `npx skills list` یا نگاه به `.agents/skills/`
3. **در عمل:** کافی بگویی «UI صفحه چت را حرفه‌ای‌تر کن» — ایجنت اسکیل‌های `material-design-3-ui` + `persian-rtl-ui` + `better-design` را می‌خواند و با همان الگوهای `design-refs/` کد Kotlin می‌نویسد.
4. **نصب مجدد/افزودن:** `CI=1 npx -y skills add <owner/repo> -y`

---

## آمار نهایی

| | قبل | بعد |
|---|---|---|
| اسکیل‌های پروژه | 83 (بازی) | **160** (بازی 83 + UI/اندروید 77) |
| مراجع UI | — | ۳ مخزن در `design-refs/` (۲۷MB) |
| خط راهنما در AGENTS.md | ۱ (بازی) | **۲ (بازی + UI)** |
