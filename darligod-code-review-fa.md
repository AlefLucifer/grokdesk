# بررسی فنی و مرور کد Darligod

**وضعیت بررسی:** نسخهٔ ثبت‌شده در commit `b2bc746` و مستقرشده روی Vercel. فایل‌ها: `darligod/worker.js`، `darligod/vercel/index.html`، `darligod/vercel/api/deploy.js`، `darligod/vercel/api/panel.js` و `darligod/vercel/api/tg.js`.

> این مرور، مسیر اجرای هر بخش و مسئولیت توابع را به‌ترتیب کد توضیح می‌دهد؛ برای کوتاه‌ماندن، هر خط منفرد جداگانه تکرار نشده است. رمزها و توکن‌ها عمداً در این سند نیامده‌اند.

## ۱) معماری و مسیر داده

```text
مرورگر → صفحهٔ استقرار Vercel → POST /api/deploy با توکن CF خود کاربر
                                      ├─ ساخت/یافتن D1 در حساب همان کاربر
                                      ├─ ارسال worker.js به Cloudflare Workers
                                      └─ تنظیم Telegram webhook در صورت وجود BOT_TOKEN

مراجع VPN → Cloudflare Worker → اعتبارسنجی VLESS/Trojan → Socket به مقصد
                                          └─ شمارش مصرف/محدودیت → D1

داشبورد Vercel → /api/panel → Cloudflare D1 REST (توکن CF در همان درخواست)
Telegram → /api/tg → API داخلی Worker با X-Bot-Token
```

## ۲) Cloudflare Worker: `darligod/worker.js` (حدود ۱۴۶۰ خط)

### خطوط ۱–۴۲ — هویت، ثابت‌ها و IPها
- نسخه و برند از `VERSION` و `BRAND` می‌آیند؛ پیشوند مسیر ورودی `/stream/dar/` است.
- `TLS_PORTS` برای تعیین پارامترهای TLS در لینک‌های تولیدی استفاده می‌شود.
- `CLEAN_IPS` فهرست IPهای ثابت برای چرخش IP در کانفیگ است؛ این‌ها در زمان اجرا اسکن یا سلامت‌سنجی نمی‌شوند.

### خطوط ۴۴–۱۲۰ — توابع کمکی و رمزنگاری
- `sha256hex` از WebCrypto برای hash رمز پنل استفاده می‌کند.
- `sha224hex` پیاده‌سازی SHA-224 خالص جاوااسکریپت است؛ برای احراز Trojan لازم است، چون WebCrypto معمولاً SHA-224 ارائه نمی‌کند.
- `uuidv4` شناسهٔ تصادفی می‌سازد؛ `json` پاسخ JSON، `readBody` خواندن امن JSON، `b64encode` خروجی اشتراک متنی و `shuffle` مخلوط‌کردن IPها را فراهم می‌کنند.
- نکتهٔ مثبت: کتابخانهٔ خارجی یا کلید ثابت رمزنگاری در این بخش لازم نیست. نکتهٔ تستی: پیاده‌سازی SHA-224 باید با بردارهای تست استاندارد سنجیده شود؛ بررسی نحوی به‌تنهایی صحت رمزنگاری را اثبات نمی‌کند.

### خطوط ۱۲۴–۱۶۵ — D1 و تنظیمات
- `ensureSchema` جدول‌های `users` و `settings` را با `CREATE TABLE IF NOT EXISTS` می‌سازد.
- `getSetting`/`setSetting` همهٔ تنظیمات را با query پارامتری می‌خوانند و می‌نویسند.
- این اسکیمای راه‌اندازی‌شده با Vercel deployer هم‌راستا است. `CREATE TABLE IF NOT EXISTS` مهاجرت ستون‌های جدید به دیتابیس قدیمی را انجام نمی‌دهد؛ اگر اسکیمای آینده تغییر کند، migration صریح لازم است.

### خطوط ۱۶۸–۱۹۴ — ورود و محدودسازی تلاش‌ها
- `sessionOk` مقدار `panel_password` را از D1 می‌خواند؛ نبودن رمز یعنی حالت راه‌اندازی اولیه.
- کوکی `dar_session` با `HttpOnly`, `Secure`, `SameSite=Lax` تنظیم می‌شود.
- `LOGIN_FAILS`, `checkRateLimit` و `bumpFail` تلاش ورود را بر مبنای IP محدود می‌کنند.
- **ملاحظهٔ امنیتی:** کوکی فعلی برابر SHA-256 رمز است و رمز هم بدون salt به‌صورت SHA-256 ذخیره می‌شود؛ بنابراین credential عملاً reusable است و چرخش/ابطال نشست مستقل از تغییر رمز ممکن نیست. برای نسخهٔ سخت‌سازی‌شده، salt قوی برای رمز + توکن نشست تصادفی، hashشده و قابل‌ابطال در D1 مناسب‌تر است. نرخ‌محدودسازی هم در حافظهٔ isolate است و با cold start بین نمونه‌ها مشترک نیست.

### خطوط ۱۹۷–۲۵۵ — آمار ترافیک، انقضا و سقف‌ها
- `TRAFFIC` و `USER_REQ` بایت/درخواست pending را در حافظه نگه می‌دارند.
- `flushUser` هر زمان threshold یا زمان flush برسد، دادهٔ موقت را به `used_gb`, `used_req`, `last_active` در D1 اضافه می‌کند؛ در خطا مقدار pending را برمی‌گرداند.
- `liveUsedGb`/`liveUsedReq` مصرف ذخیره‌شده و pending را باهم می‌خوانند.
- `isExpired` هم انقضای از زمان ساخت و هم «شروع زمان از اولین اتصال» (`start_fc`) را می‌فهمد.
- `quotaBlocked` وضعیت غیرفعال، سقف GB، درخواست و زمان را بررسی می‌کند.
- **محدودیت مهم:** pending در حافظهٔ Worker پایدار نیست. خاموشی ناگهانی isolate پیش از flush می‌تواند بخشی از مصرف کوتاه‌مدت را از دست بدهد. برای شمارش حسابداری دقیق، ذخیرهٔ پیوسته/صف پایدار یا Durable Object لازم است.

### خطوط ۲۵۷–۳۵۰ — خروجی شبکه و پروکسی‌ها
- `connectDirect` با `cloudflare:sockets` اتصال TCP مستقیم را می‌سازد.
- `connectSocks5` handshake پروتکل SOCKS5، احراز هویت اختیاری و فرمان CONNECT را پیاده می‌کند.
- `connectHttpProxy` تونل HTTP CONNECT می‌سازد و `200` را بررسی می‌کند.
- ورودی این بخش از تنظیمات هر کاربر می‌آید؛ خطاهای پروکسی باید به قطع اتصال کنترل‌شده ختم شوند.
- **بازبینی امنیتی تکمیلی:** مقصدهای literal خصوصی/loopback در بخش parse/proxy فیلتر می‌شوند، اما نام دامنه‌ای که بعداً به آدرس خصوصی resolve شود نیازمند בדיקות/سیاست egress قوی‌تر است. اگر دسترسی به شبکهٔ داخلی Cloudflare یا سرویس‌های خصوصی حساس باشد، denylist دامنه/رزولوشن و آزمون DNS rebinding اضافه شود.

### خطوط ۳۵۱–۳۸۵ — تجزیهٔ آدرس پروتکل
- `hexToUuid` UUID را از بایت‌های VLESS می‌سازد.
- `parseAddr` آدرس IPv4/دامنه/IPv6 را از payload استخراج می‌کند و offset ادامه را برمی‌گرداند.
- offsetها و طول ورودی‌های ناقص مهم‌اند؛ تست‌های fuzz برای payloadهای بریده/طول‌های مرزی پیشنهاد می‌شود.

### خطوط ۳۸۶–۵۷۴ — مسیر WebSocket و انتقال
- `handleProxy` زوج WebSocket می‌سازد و اولین داده را buffer می‌کند تا پروتکل تشخیص داده شود.
- Trojan با ۵۶ نویسهٔ hex و `CRLF` شناسایی می‌شود؛ VLESS از UUID و ساختار header تشخیص داده می‌شود.
- برای Trojan، `sha224hex(uuid)` با credential ارسالی مقایسه می‌شود؛ برای VLESS UUID مستقیماً با رکورد D1 match می‌شود.
- نوع اتصال کاربر، مسیر شامل چهار نویسهٔ UUID، محدودیت سهمیه، تعداد IP فعال و مقصد/پورت بررسی می‌شود.
- پس از handshake، داده بین WebSocket و socket مقصد کپی و بایت‌های دریافتی/ارسالی برای حسابداری جمع می‌شوند.
- commandهای UDP/MUX در نسخهٔ جاری پشتیبانی نمی‌شوند؛ خطا به‌جای تلاش برای تفسیر ناقص بازگردانده می‌شود.

### خطوط ۵۷۵–۷۱۷ — تولید اشتراک و کانفیگ
- `resolveIps` IPهای دستی کاربر یا host به‌همراه مجموعهٔ چرخشی IPهای تمیز را برمی‌گرداند.
- `remarkFor` نام/حجم/روز/درخواست باقیمانده را برای remark می‌سازد.
- `buildLinks` برای هر IP و پورت و پروتکل مجاز لینک VLESS و/یا Trojan می‌سازد؛ path شامل `/stream/dar/<چهار نویسهٔ UUID>` است.
- پورت‌هایی مثل `443`، `2053` و `8443` به‌عنوان TLS تشخیص داده می‌شوند؛ `fp` و fragment هم طبق تنظیم کاربر درج می‌شوند.
- `generateText` لینک‌ها را Base64 می‌کند و headerهای اشتراک شامل مصرف/انقضا را می‌فرستد.
- `generateYaml` خروجی Clash/meta را با proxy group و rule می‌سازد.
- نمونهٔ منطقی کاربر: نام `ali_01`، VLESS، پورت `443`, سقف `20 GB`, مدت `30 روز`, شروع مدت از اولین اتصال، IP خودکار روشن با ۶ IP چرخشی. خروجی دارای چند `vless://…` برای IPها و یک URL اشتراک `/sub/ali_01` خواهد بود؛ UUID و host واقعی به هر استقرار اختصاصی‌اند و اینجا عمداً نمونهٔ ساختگی کامل داده نشده است.

### خطوط ۷۱۸–۷۵۱ — مصرف اکانت Cloudflare
- `getCfUsage` فقط در صورت ذخیره‌شدن `cf_token` تلاش می‌کند usage را از API/GraphQL بگیرد؛ خطای این قابلیت اختیاری به‌صورت null مدیریت می‌شود.
- این توکن در D1 Worker settings ذخیره می‌شود؛ محدودکردن scope توکن در Cloudflare و پاک‌کردن آن از تنظیمات پنل پس از نیاز توصیه می‌شود.

### خطوط ۷۵۲–۹۵۵ — API مدیریت و اعتبارسنجی
- `handleApi` ابتدا cookie نشست یا `X-Bot-Token` ذخیره‌شده را می‌سنجد.
- مسیرهای setup/login/logout و `/api/me`، CRUD کاربران، settings، stats و اتصال ربات در همین dispatcher هستند.
- queryهای D1 عمدتاً placeholder و `bind` دارند؛ نام کاربری با regex محدود می‌شود.
- مسیر `PUT /api/users/:name` از `toggle`, `set_active`, reset و ویرایش کامل پشتیبانی می‌کند. `set_active` باعث می‌شود فرمان‌های `/on` و `/off` اثر idempotent داشته باشند.
- عملیات reset ابتدا ترافیک معلق را flush می‌کند؛ حذف کاربر هم پیش از پاک‌سازی رکورد flush انجام می‌دهد.
- API ربات با secret header از پنل مدیریت جدا شده است؛ token در queryهای داخلی config نیز بررسی می‌شود، پس باید فقط روی HTTPS باشد و در logهای اپلیکیشن/پلتفرم ثبت نشود.

### خطوط ۹۵۶–۱۰۳۳ — صفحات عمومی
- `page` پاسخ HTML با `no-store` می‌سازد.
- `LANDING` صفحهٔ معرفی فارسی، `STATUS_PAGE` وضعیت اشتراک و مصرف/انقضا را می‌سازند.
- مسیرهای اشتراک و وضعیت فقط username را می‌گیرند؛ config تولیدشده حاوی UUID است و باید مانند رمز دسترسی کاربر تلقی شود.

### خطوط ۱۰۳۴–۱۴۱۶ — پنل RTL درون Worker
- HTML/CSS پنل به‌صورت یک رشتهٔ template داخلی است؛ خطاهای backtick تودرتو هنگام ساخت باید با `node --check` گرفته شوند.
- UI حالت setup اولیه، login، صفحهٔ آمار، جدول کاربران، فرم ساخت/ویرایش، modal اشتراک و تنظیمات را دارد.
- `API` درخواست‌های same-origin را می‌فرستد؛ `esc` متن‌های جدول را HTML-escape می‌کند.
- `loadAll`, `renderUsers`, `saveUser`, `toggleUser`, `delUser` و `showSub` رفتارهای UI را به API متصل می‌کنند.
- پنل قابلیت تعیین UUID، نوع VLESS/Trojan، پورت، سقف حجم/روز/درخواست/IP، IP دستی/خودکار، fingerprint، SOCKS5، fragment و note را ارائه می‌دهد.

### خطوط ۱۴۱۷–پایان — Router Worker
- `fetch` ابتدا binding `DB` و schema را آماده می‌کند.
- WebSocket به `handleProxy`، مسیرهای `/sub/`, `/feed/`, `/yaml/` به generator، `/status/` به صفحه وضعیت، `/api/*` به dispatcher و `/`, `/panel`, `/login` به صفحات مربوطه می‌روند.
- این Worker روی Cloudflare اجرا می‌شود؛ Vercel فقط استقراردهنده و webhook/broker مدیریتی است.

## ۳) Vercel deployer: `api/deploy.js`

- فقط `POST` را می‌پذیرد؛ `cf_token` را از بدنه می‌گیرد و نام Worker را به حروف کوچک/عدد/خط تیره محدود می‌کند.
- `cf()` درخواست‌های Cloudflare را با `Authorization: Bearer` و timeout انجام می‌دهد.
- گام‌ها: verify token → گرفتن اکانت → پیدا/ساخت workers.dev subdomain → ساخت یا استفاده از D1 به نام `darligod-db` → ساخت جدول‌ها → خواندن `/worker.js` از همان deploy → upload ماژول Worker با binding به نام `DB` → setWebhook در صورت وجود `BOT_TOKEN`.
- پاسخ، `panel_url`, نام DB، وضعیت webhook و log گام‌ها را برمی‌گرداند.
- وابستگی عملی: کاربر باید دسترسی Account-level برای D1 و Workers Scripts داشته باشد. `ADMIN_CHAT_ID` در محیط Vercel اختیاری است و هنگام deploy به settings کپی می‌شود. UI فعلی مسیر ویرایش آن را ندارد؛ برای محدودیت مدیر، این env را در Vercel پیش از استقرار (یا با redeploy پس از اضافه‌کردن) تنظیم کنید. اگر خالی بماند، محدودیت مدیر بر اساس شناسهٔ چت اعمال نمی‌شود.

## ۴) داشبورد Vercel: `api/panel.js` و `index.html`

- `index.html` دو بخش دارد: فرم deploy و داشبورد مدیریتی. توکن CF به‌صورت `localStorage` ذخیره نمی‌شود؛ متغیر JS در همان صفحه نگهداری و برای هر درخواست POST به `/api/panel` فرستاده می‌شود.
- `api/panel.js` درخواست را به Cloudflare D1 REST می‌برد، اکانت و دیتابیس را با نام حل می‌کند و عملیات stats/users/create/toggle/delete/reset را با SQL پارامتری اجرا می‌کند.
- create کاربر `randomUUID()` تولید می‌کند؛ token فقط در همان درخواست استفاده می‌شود و سرور آن را به‌عنوان env نگه نمی‌دارد.
- پاسخ API حاوی UUID و لینک اشتراک است؛ URLها و UUIDها را عمومی نکنید.
- UI برای مقادیر متنی escape انجام می‌دهد؛ نام کاربری به regex محدود شده است. همچنان هرگونه تغییر آینده در HTML پویا باید escape را حفظ کند.

## ۵) Telegram webhook: `api/tg.js`

- `BOT_TOKEN` فقط از محیط Vercel خوانده می‌شود؛ token در سورس قرار نگرفته است.
- `panelCall` درخواست را به Worker با `X-Bot-Token` می‌فرستد.
- دستورها: `/start`, `/help`, `/ping`, `/stats`, `/users`, `/new`, `/sub`, `/on`, `/off`, `/del`.
- `/on` و `/off` اکنون مقدار فعال‌بودن را صریح تنظیم می‌کنند؛ اجرای دوبارهٔ `/on` کاربر فعال را ناخواسته خاموش نمی‌کند.
- پیش از ثبت مدیر، فقط `/start`, `/help`, `/id` مجازند؛ سایر فرمان‌ها fail-closed پاسخ می‌گیرند. مدیر با `/id` شناسهٔ عددی خودش را می‌گیرد، آن را به‌عنوان `ADMIN_CHAT_ID` در env پروژهٔ Vercel ثبت می‌کند و deploy را دوباره اجرا می‌کند تا مقدار در D1 کپی شود. بعد از آن فرمان‌های مدیریتی فقط برای همان شناسه فعال می‌شوند.

## ۶) مثال‌های عملی کانفیگ

فرض کنیم Worker کاربر روی `darligod.<subdomain>.workers.dev` باشد و کاربر `ali_01` با UUID فرضی `11111111-2222-4333-8444-555555555555` ساخته شده باشد:

- اشتراک متن: `https://darligod.<subdomain>.workers.dev/sub/ali_01`
- YAML: `https://darligod.<subdomain>.workers.dev/yaml/ali_01`
- وضعیت: `https://darligod.<subdomain>.workers.dev/status/ali_01`
- VLESS نمونهٔ قالبی (IP/host و پارامترها با تنظیمات واقعی تولید می‌شوند):

```text
vless://11111111-2222-4333-8444-555555555555@<CF-IP>:443?encryption=none&type=ws&host=<WORKER-HOST>&path=%2Fstream%2Fdar%2F5555&security=tls&sni=<WORKER-HOST>&fp=chrome&allowInsecure=0#Darligod%20%7C%20ali_01
```

- Trojan همان کاربر با همان UUID به‌شکل `trojan://<UUID>@<CF-IP>:443?...` تولید می‌شود؛ Worker آن را با `SHA-224(UUID)` احراز می‌کند.
- در YAML، برای هر IP/پورت/پروتکل entry ساخته می‌شود و `proxy-groups` انتخابی شامل نام‌های تولیدی است؛ گروه rule نمونه به Darligod اشاره می‌کند.
- این‌ها **نمونهٔ ساختاری** هستند؛ `<CF-IP>`, `<WORKER-HOST>`, UUID و path واقعی را از subscription همان کاربر بردارید.

## ۷) نتیجهٔ بازبینی و موارد پیشنهادی پیش از استفادهٔ حساس

1. **نشست پنل:** جایگزینی hash رمز به‌عنوان cookie با نشست تصادفی server-side؛ ذخیرهٔ password hash با KDF مقاوم (Argon2id/scrypt/PBKDF2 با پارامتر مناسب).
2. **مصرف:** برای حذف احتمال افت مقدار pending در crash، شمارندهٔ پایدارتر (Durable Object یا flush کوتاه‌تر/صف پایدار) طراحی شود.
3. **Rate limit:** محدودیت login از Map isolate به KV/Durable Object یا لایهٔ WAF منتقل شود.
4. **Egress:** resolve و ردکردن IPv4/IPv6 خصوصی، link-local و loopback پس از DNS؛ آزمون DNS rebinding و مقصدهای IPv4-mapped IPv6.
5. **Migration:** migration شماره‌دار برای تغییر اسکیمای D1 به‌جای تکیه بر `CREATE TABLE IF NOT EXISTS`.
6. **تست پروتکل:** تست برداری SHA-224، نمونه‌های VLESS/Trojan سالم/خراب، fragmentation payload، پورت، quota و disconnect؛ تست end-to-end روی Workers واقعی لازم است.
7. **رازها:** توکن CF فقط با scope حداقلی، BOT_TOKEN در env رمزگذاری‌شده، و `admin_chat_id` محدود به مدیر واقعی نگهداری شود.

## ۸) وضعیت آزمون

- `node --check` برای Worker و سه API سرورلس: موفق.
- Vercel production: READY/PROMOTED؛ صفحهٔ اصلی و پاسخ GET webhook (`ok`) بررسی شدند.
- آزمون end-to-end استقرار Cloudflare، اتصال واقعی Telegram و handshake VPN به حساب کاربر وابسته است و با توکن Cloudflare/Telegram کاربر از این sandbox اجرا نشده است.
