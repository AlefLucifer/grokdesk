# پلن ساخت اپ «Nova AI» (نام موقت — قابل تغییر)

> **هدف:** یک اپ اندروید حرفه‌ای از صفر (بدون هیچ شباهتی به اپ قبلی)، با UI در سطح **arena.ai / ChatGPT / Claude**، متصل به دو ارائه‌دهندهٔ **FreeModel** و **AnyModel**، با چت، کد، ویدیو، عکس، فایل، صوتی، ایجنت + ورک‌اسپیس، کانکتورهای واقعی و صرفه‌جویی توکن — همه با تست چرخه‌ای (ساخت ← تست ← ارتقا).

---

## ۰. واقعیت‌های تحقیق‌شده (مبنای پلن)

### ارائه‌دهنده‌ها (هر دو OpenAI-compatible)

| | FreeModel | AnyModel |
|---|---|---|
| Base URL | `https://freemodel.in/v1` (OpenAI) و `https://freemodel.in` (Anthropic) | `https://anymodel.in/v1` (لینک کاربر — سند: anymodel.org/v1) |
| کلید | `fm_` + ۴۸ کاراکتر، تأیید یک‌باره تلگرام | کلید داشبورد، هدیهٔ ۵M توکن با اتصال تلگرام |
| چت | ✅ `/chat/completions` + SSE استریم + ابزار (tools) + vision + reasoning + json_mode + web_search | ✅ همان‌ها + مسیر رایگان `am/free` |
| مدل‌ها | رایگان: GPT-6.2 Astra، GPT-6 Luna، Grok 4.7، Claude Haiku 5.5، GLM-5.3 Flash، DeepSeek V4.1 (۲۶–۳۱ مدل کل) | GPT-6 Astra، GPT-5.6 Sol، Claude Opus/Sonnet، Kimi K3، Gemini، DeepSeek، GLM، Qwen، Grok |
| عکس | ✅ `/images/generations` + `/images/edits` + `/images/models` — مدل `sunburst-2.5` تا 4K، ~$0.0018/عکس | ✅ `/v1/images/generations` |
| ویدیو | ✅ «OpenAI Videos API» (سند Video Generation — مسیر دقیق در فاز ۶ استخراج می‌شود) | ⏳ بررسی در فاز ۶ |
| صوتی | ⏳ بررسی | ✅ `/v1/audio/speech` (TTS) + `/v1/audio/transcriptions` (STT) |
| Embeddings | ❌ (501) | — |

⚠️ شبکهٔ سندباکس به این دو دامنه دسترسی ندارد → **تست زنده روی گوشی کاربر**؛ تست منطق در سندباکس با **سرور فیکسچر محلی** (JDK httpserver) انجام می‌شود.

### مرجع UI
arena.ai: پلتفرم all-in-one — چت، ساخت سایت/اپ با پرامپت، **ایجنت**، عکس/ویدیو/اسلاید/سند، **کانکتورها (Vercel, Supabase, Linear, …)**، مقایسهٔ مدل‌ها. رابط تیره، مینیمال، حرفه‌ای — همان زبان بصری هدف ماست.

### ریپوهای مرجع (یافته‌شده)

| موضوع | ریپو | کاربرد |
|---|---|---|
| صرفه‌جویی توکن | `microsoft/LLMLingua` (تا ۲۰×) | الگوریتم + مقاله |
| صرفه‌جویی توکن | `hrisitamohapatra/token-trim` | **قوانین عملی قابل پورت به جاوا:** حذف کامنت/تگ/پرکننده، مینی‌فای JSON، حذف تکراری |
| صرفه‌جویی توکن | `vfalbor/TokensTransfer`، اسکیل‌های `openlark`، `memstack★434`، `refactoring-skills`، `MSApps`، `grok-skills` | نصب اسکیل (پایین) |
| ویدیوی کدی | `Ihsan113/RenderVideo` | **الگوی کلیدی:** HTML/JS → WebView → PixelCopy → MediaCodec → MP4 |
| ویدیوی کدی | `Launsha/code-video` | کامپوزیشن JS Canvas → MP4 روی دستگاه |
| ویدیوی کدی | `israel-fl/bitmap2video` | Bitmap/Canvas → MP4 (MediaCodec خام، بدون NDK) |
| ویدیوی کدی | `zxd1991/AndroidMedia` + EncodeAndMuxTest گوگل | مرجع MediaCodec/MediaMuxer |

---

## ۱. معماری

- **زبان:** Java خالص (API 24+) — بدون Gradle، بدون کتابخانهٔ ثالث (خط لولهٔ دستی)
- **خط لولهٔ ساخت داخل ورک‌اسپیس** (`toolchain/` — این بار داخل ریپو تا با ریست سندباکس از بین نرود):
  `jdk4py` (javac/keytool) + `aaptjs3` (aapt2) + `d8.jar` + `apksigner.jar` + `zipalign` + `android.jar` + `keystore`
- **پکیج:** `ai.arena.nova`

```
nova-ai/
├── app/src/main/
│   ├── AndroidManifest.xml
│   ├── assets/skills/*.md          ← اسکیل‌های باندل‌شده داخل اپ (ویدیو/عکس/توکن/کانکتور/کد)
│   ├── assets/prompts/*.md         ← system prompt های حالت‌ها
│   └── java/ai/arena/nova/
│       ├── ui/          پوستهٔ تیره مدرن: MainActivity, theme, drawer, تب‌ها، چت، کد، ایجنت، عکس، ویدیو، فایل، کانکتور، تنظیمات
│       ├── api/         ProviderClient (OpenAI-compat), SSE, models, errors, KeyStore امن کلیدها
│       ├── agent/       حلقهٔ ایجنت (tool-calling) + ابزارها
│       ├── workspace/   فایل‌های پروژه، خواندن/نوشتن/خروجی/اشتراک
│       ├── media/       image gen (API + procedural + WebView snapshot) · video render (HTML→MP4، اسلایدشو، MediaCodec)
│       ├── voice/       STT بومی + TTS بومی + audio endpoints
│       ├── connectors/  GitHub · Notion · Linear · Supabase · Vercel · Figma (REST واقعی)
│       ├── token/       کمپرسور prompt (rule-based) + خلاصهٔ تاریخچه + کش
│       └── util/        JSON, net, storage, log
├── build.sh              ← خط لولهٔ ۸ مرحله‌ای + تست‌ها
├── toolchain/            ← باینری‌ها/جَرها ( داخل ریپو )
└── tests/                ← یونیت‌تست JVM با سرور فیکسچر (بدون نیاز به دستگاه)
```

---

## ۲. فازها — هر فاز = ساخت ← تست ← ارتقا ← تست

| فاز | محتوا | دروازهٔ تست (قبولی) |
|---|---|---|
| **F0** زیرساخت | بازسازی `toolchain/`، `build.sh`، keystore جدید (CN=Nova AI) | `aapt2 badging` ✔ + `apksigner verify` ✔ + خروجی APK |
| **F1** پوسته UI | تم تیرهٔ arena-گونه: drawer + لیست گفتگوها + تب‌های چت/کد/ایجنت/عکس/ویدیو/فایل/کانکتور + composer + تایپوگرافی | کامپیل صفر خطا + بج نسخه + اجرای بوت (کد ساختاری) — ✅ اجراشده `5ee3578` |
| **F2** لایه API | ProviderClient: `/models`، چت استریم SSE، retry/timeout، مدیریت کلید دو provider، تشخیص capability | **یونیت‌تست JVM** روی سرور فیکسچر (استریم، خطا، ابزار) — ✅ ۱۷/۱۷ سبز (`darli-ai/test.sh`) |
| **F3** چت + کد | صفحهٔ چت استریمینگ، مارک‌داون + هایلایت کد، پیوست عکس (vision)، حالت کد با system prompt ویژه، مقایسهٔ مدل | **یونیت‌تست JVM روی سرور فیکسچر (استریم، خطا، ابزار) — ✅ هستهٔ استریم زنده + مدل‌های زنده در تنظیمات + ۲۴ تست سبز؛ مارک‌داون/پیوست در F3b** |
| **F4** ایجنت + ورک‌اسپیس | حلقهٔ tool-calling (read/write/list file، fetch، generate_image، render_video، connector tools)، مدیریت فایل پروژه، export/اشتراک | تست حلقهٔ ایجنت روی فیکسچر (۳ مرحله‌ای) + فایل واقعی ساخته شود |
| **F5** عکس | API عکس هر دو provider (b64/url) + **موتور کدی روی دستگاه** (procedural Canvas-art + رندر HTML→PNG) + گالری | فیکسچر API + خروجی PNG واقعی از موتور کدی (تست JVM رندر headless) |
| **F6** ویدیو | ویدیوی provider (FreeModel) + **رندر کدی:** ایجنت HTML/JS می‌نویسد → WebView → PixelCopy → MediaCodec → MP4 + اسلایدشو از عکس‌ها | فریم‌شمار/مبدل تست‌شده در JVM + راهنمای تست دستگاه |
| **F7** صوتی | مکالمهٔ صوتی: STT بومی (SpeechRecognizer) + TTS بومی حلقهٔ گفتگو + endpoint های صوتی AnyModel | کامپیل + فیکسچر transcription/speech |
| **F8** کانکتورها | **واقعی:** GitHub (REST — قابل تست زنده در سندباکس)، Notion، Linear (GraphQL)، Supabase (REST + key)، Vercel، Figma — با صفحهٔ اتصال و auth | **GitHub زنده در سندباکس** + فیکسچر بقیه + پاسخ واقعی JSON |
| **F9** صرفه‌جویی توکن | کمپرسور rule-based (پورت token-trim)، بودجهٔ تاریخچه + خلاصه‌سازی خودکار، کش system prompt، نمایش «توکن‌های صرفه‌جویی‌شده» | تست واحد: کاهش اندازه‌گیری‌شدهٔ prompt (مثلاً −۴۰٪) بدون شکستن JSON/کد |
| **F10** اسکیل‌های داخل اپ | اسکیل‌های نصب‌شده + اختصاصی در `assets/skills/` + بارگذار در system prompt + صفحهٔ مدیریت اسکیل‌ها | تست لود: شمارش اسکیل‌ها + نمونه فراخوانی |
| **F11** پولیش + ۱.۰.۰ | آنیمیشن‌ها، گرادیان‌ها، حالت تاریک کامل، تستچرخهٔ نهایی، امضای release، APK نهایی | چک‌لیست کامل ↑ + `Verifies` + لینک دانلود در پاسخ |

---

## ۳. اسکیل‌هایی که نصب می‌شوند (علاوه بر ۱۶۰ اسکیل فعلی)

**صرفه‌جویی توکن (نصب در `.agents/skills/` + باندل در اپ):**
1. `openlark/skills` → `token-cost-optimization`
2. `cwinvestments/memstack` ★434 → `token-optimization`
3. `mickeyyaya/refactoring-skills` → `agent-token-optimization-patterns`
4. `MSApps-Mobile/claude-plugins` → `token-efficiency-audit`
5. `luckyseoul/grok-skills` → `agent-cost-optimization`

**ویدیو/عکس (نصب + باندل):**
6. `bytedance/deer-flow` ★86k → `video-generation`
7. `majiayu000/claude-skill-registry` ★779 → `video-generator`
8. `peterkrueck/Claude-Code-Development-Kit` ★1392 → `image-gen`

> نصب «جراحی‌شده» (فقط پوشه‌های هدف، نه کل ریپو) تا از شلوغی جلوگیری شود. همین‌ها در فاز F10 به `assets/skills/` اپ کپی می‌شوند.

---

## ۴. ریسک‌ها و راه‌حل‌ها

| ریسک | راه‌حل |
|---|---|
| سندباکس به freemodel/anymodel دسترسی ندارد | تست با سرور فیکسچر JVM؛ تست زنده = گوشی کاربر (کلید را خودش در تنظیمات وارد می‌کند) |
| کلید API نداریم | اپ با onboarding کلید ( fm_… / anymodel key ) عرضه می‌شود؛ بدون کلید = حالت نمایشی با پیام راهنما |
| دانلود Gradle/SDK مسدود | خط لولهٔ دستی + `toolchain/` داخل ریپو |
| نبود kotlin compiler | **Java خالص** (javac از jdk4py) |
| `anymodel.in` در سندباکس resolve نشد | base URL در تنظیمات ویرایش‌پذیر؛ preset های `anymodel.in/v1` و `anymodel.org/v1` هر دو موجود |
| حجم اسکیل‌ها/ریپوها | نصب جراحی‌شده + `--depth 1` + حذف `.git` داخلی |

---

## ۵. معیار کلی پذیرش نسخهٔ ۱.۰.۰

- [x] پلن (این فایل)
- [ ] APK امضاشده با badging درست
- [ ] UI تیرهٔ مدرن در سطح arena.ai (بدون هیچ کد اپ قبلی)
- [ ] چت استریمینگ از هر دو provider + لیست زندهٔ مدل‌ها
- [ ] حالت کد + ایجنت + ورک‌اسپیس با فایل واقعی
- [ ] عکس: API + کد روی دستگاه
- [ ] ویدیو: API + رندر کدی MP4
- [ ] صوتی: مکالمهٔ STT/TTS
- [ ] ۶ کانکتور واقعی (بدون mock الکی)
- [ ] صرفه‌جویی توکن فعال پیش‌فرض + نمایش صرفه‌جویی
- [ ] اسکیل‌های ویدیو/عکس/توکن داخل خود اپ
- [ ] لینک دانلود در پاسخ نهایی
