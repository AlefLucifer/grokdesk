# 🔱 تحقیق صفر تا صد: پنل کانفیگ ZEUS روی Cloudflare و اپلیکیشن ArasClient

> تاریخ تحقیق: ۲۰۲۶-۱۲-۲۲ | منبع اصلی: مخزن `panel-zeus/Z-E-U-S` (خواندن کامل سورس ~۱ مگابایتی)، `ArasTey/ArasClient`، `panel-zeus/IP-scanner` و صفحات وب مرتبط

---

## فهرست

1. [ZEUS چیست و از کجا آمد؟](#۱)
2. [آمار و ارقام مخزن](#۲)
3. [معماری کلی چطور کار می‌کند](#۳)
4. [دیپلوی: از توکن کلودفلر تا پنل آماده (صفر تا صد)](#۴)
5. [ساختار دیتابیس D1](#۵)
6. [هسته پروکسی: پروتکل‌ها و فرمول‌ها](#۶)
7. [فرمول تولید کانفیگ و ساب‌لینک](#۷)
8. [سیستم سهمیه و کنترل کاربر](#۸)
9. [سیستم آیپی تمیز، چرخش و چندلوکیشن](#۹)
10. [ابزارهای عبور از فیلترینگ (در کانفیگ)](#۱۰)
11. [بلاک محتوا با DoH](#۱۱)
12. [پروکسی تلگرام روی خود ورکر (MTProto)](#۱۲)
13. [API پنل و احراز هویت](#۱۳)
14. [ربات تلگرام، مینی‌اپ و OTA](#۱۴)
15. [ابزارهای جانبی: اسکنر آیپی و رله GOST](#۱۵)
16. [ArasClient (آراز کلاینت) از صفر تا صد](#۱۶)
17. [ارتباط زئوس و آراز + پروژه‌های اکوسیستم](#۱۷)
18. [مقایسه با پنل‌های مشابه](#۱۸)
19. [ملاحظات امنیتی، لایسنس و محدودیت‌ها](#۱۹)
20. [نقشه راه یادگیری صفر تا صد](#۲۰)

---

<a name="۱"></a>
## ۱. ZEUS چیست و از کجا آمد؟

**ZEUS PANEL** یک پنل مدیریت کانفیگ/اشتراک VPN است که **کاملاً روی زیرساخت سرورلس کلودفلر** اجرا می‌شود:

- **Cloudflare Workers یا Pages** → هاست پنل + هسته پروکسی (بدون هیچ VPS)
- **Cloudflare D1** (SQLite سرورلس) → دیتابیس کاربران
- **Cloudflare API** → مدیریت خودکار استقرار، ریجن خروجی و آمار مصرف
- **ربات تلگرام** → دیپلوی یک‌کلیکی بدون کدنویسی

### تاریخچه و خویشاوندی

| نقش | هویت |
|---|---|
| مفهوم‌سازان اولیه | **AG-Morgan** و **aradava** (ریپو اصلی‌شان حذف شده) |
| نگهدارنده فعلی | **PANEL_ZEUS** — کانال تلگرام `t.me/PANEL_ZEUS` |
| ربات دیپلوی | `@ZEUS_PANEL_BOT` |
| مخزن اصلی | `github.com/panel-zeus/Z-E-U-S` (حساب `panel-zeus` در آگوست ۲۰۲۶ ساخته شده) |

نسخه فعلی: **v2.4.5** — طبق README نسخه‌های ۲٫۴.x پشتیبانی می‌شوند.

---

<a name="۲"></a>
## ۲. آمار و ارقام مخزن

| شاخص | مقدار |
|---|---|
| ستاره | ~۱۷۵۷ |
| فورک | ~۴۵۹ |
| تاریخ ساخت | ۹ آگوست ۲۰۲۶ |
| آخرین آپدیت | ۲۱ دسامبر ۲۰۲۶ (تقریباً روزانه) |
| تعداد کامیت | ۱۹۳ (عموماً "Add files via upload" — یعنی آپلود فایل از داشبورد گیت‌هاب) |
| فایل اصلی | `Source.js` — **۱٬۰۵۹٬۲۰۵ بایت / ۱۶٬۸۱۰ خط** (تک‌فایل!) |
| زبان | JavaScript (Worker + HTML/CSS/JS درون‌کاشت‌شده با Tailwind CDN) |
| لایسنس | **Proprietary — فقط استفاده شخصی و غیرتجاری؛ تغییر، مشتق و بازتوزیع ممنوع** |

**نکته مهم:** کل پنل (هسته پروکسی + UI + API + پروکسی تلگرام) در **یک فایل** `Source.js` است. فایل‌های جانبی: `ips.txt` (~۳۹٬۷۲۹ آیپی تمیز IPv4)، `ip6.txt` (۷۰۸)، `dom.txt` (۹۵۹ دامنه)، `ech-*.txt` (سه لیست ~۹۶۱ تایی)، `proxy/` و `proxy_vip/` (صدها فایل پروکسی به تفکیک کد کشور)، `zeus-scanner.txt`، `zeus-relay.sh`.

---

<a name="۳"></a>
## ۳. معماری کلی چطور کار می‌کند

### ۳.۱ مسیریابی درخواست‌ها (`export default { fetch }`)

هر درخواست HTTP به Worker ابتدا چند چک انجام می‌دهد (وجود `env.DB`، چک‌های یکپارچگی داخلی، اجرای `ensureSchema` و شمارنده درخواست‌ها)، بعد:

```
درخواست ورودی
│
├─ Upgrade: websocket  ──────────────► handlevIees()   هسته VLESS/Trojan/SS
│
├─ /sub/<user> , /feed/<user> , /yaml/<user>  ──► SubscriptionService
│       (ساب متنی base64 / YAML برای کلاینت‌ها)
│
├─ /api/v1/ws , /api/v1/session , /healthz
│       (فقط اگر پروکسی تلگرام فعال باشد) ──► هسته MTProto تلگرام
│
├─ /panel , /login ───────────────────► صفحه UI پنل (setup/login/panel)
├─ /status/<user> ────────────────────► صفحه وضعیت کاربر (با QR و ساب)
├─ /api/* ────────────────────────────► Router.handleApi (مدیریت کاربران، آپدیت، ...)
├─ /manifest.json , /sw.js , /icon.svg ──► PWA
└─ بقیه ──────────────────────────────► صفحه کاملاً معمولی (صفحه پوششی/decoy شبیه nginx)
```

### ۳.۲ لایه‌های منطقی داخل فایل

| لایه | نقش |
|---|---|
| `Router` | مسیریابی HTTP، تشخیص Workers/Pages، مدیریت استقرار Pages با Cloudflare API |
| `DbService` | اسکیما، مهاجرت ستون‌ها، پسورد پنل (SHA-256)، کوکی session |
| `SubscriptionService` | تولید لینک‌های `vless://` `trojan://` `ss://` و YAML و هدرهای ساب |
| `handlevIees` | هسته واقعی پروکسی: پارس هدر، احراز هویت، کوئوتا، اتصال خروجی |
| `SSCrypto` | رمزنگاری Shadowsocks (EVP_BytesToKey با MD5 + HKDF-SHA1) |
| `TgRelaySession` / `WebProxySession` | پروکسی MTProto تلگرام روی WebSocket |
| `PLACEMENT_DATA` | کاتالوگ ریجن‌های AWS/Azure/GCP برای Smart Placement کلودفلر |
| `HTML_TEMPLATES` | کل UI پنل، لاگین، setup، وضعیت کاربر (در قالب template) |

### ۳.۳ فلوی یک اتصال کلاینت

```
کلاینت (v2rayNG / ArasClient / ...)
   │  WebSocket (TLS روی پورت‌های 443/2053/2083/2087/2096/8443)
   ▼
Cloudflare Edge (SNI = دامنه پنل)
   │  هدر اول WS حاوی پروتکل است
   ▼
Worker: handlevIees
   ├─ تشخیص پروتکل از بایت‌های اول
   ├─ احراز هویت (UUID / SHA-224 تروجان / کلید SS)
   ├─ چک سهمیه (حجم، ریکوئست، انقضا، دستگاه همزمان)
   ├─ پارس آدرس مقصد + پورت + CMD
   ├─ تصمیم اتصال: مستقیم یا از طریق پروکسی SOCKS کاربر
   ├─ fallback: proxyip.cmliussss.net ← پروکسی‌های VIP
   └─ دوطرفه relay بین WebSocket و سوکت خروجی (cloudflare:sockets)
```

---

<a name="۴"></a>
## ۴. دیپلوی: از توکن کلودفلر تا پنل آماده (صفر تا صد)

### ۴.۱ روش اصلی: ربات تلگرام (بدون کدنویسی)

1. ربات `@ZEUS_PANEL_BOT` → Start
2. «Register Cloudflare Account» → دکمه «Get Cloudflare Token» → هدایت به صفحه ساخت توکن کلودفلر با **تمپلیت از پیش‌تنظیم‌شده** (شامل Workers Scripts: edit، Workers KV، Pages، DNS و User Details: read)
3. «Continue to summary» → «Create Token» → کپی → **ارسال توکن در چت ربات**
4. «Build New Panel» → انتخاب اکانت → ربات خودش:
   - یک **D1 database** می‌سازد
   - **subdomain ورکر** را فعال/می‌سازد
   - **سورس پنل را دیپلوی** می‌کند
   - لینک پنل را می‌فرستد
5. اولین ورود به پنل → **تنظیم رمز عبور مدیریت** (در SHA-256 در D1 ذخیره می‌شود)

> ربات چنداتکانته هم هست: چند حساب کلودفلر همزمان، آپدیت پنل، بازیابی رمز.

### ۴.۲ روش دستی

- **Workers:** Workers & Pages → Create Worker → جایگزینی کد با `Source.js` → Deploy
- **Pages (Git):** اتصال مخزن → بدون build command (کلودفلر `_worker.js` را full-stack تشخیص می‌دهد)

### ۴.۳ چطور پنل خودش با API کلودفلر کار می‌کند (بدون افشای توکن در مرورگر)

توکن CF به دو شکل ذخیره می‌شود: `env.CF_API_API_TOKEN` یا در جدول `settings` کلید `cf_token`. پنل با آن:

- `GET /user/tokens/verify` — اعتبارسنجی توکن (در `/api/recover` و `/api/telegram-proxy/save-token`)
- `GET /accounts` — پیدا کردن اکانت مالک پنل (`resolveCloudflareAccount`)
- `GET/POST/PATCH /pages/projects/...` — استقرار و تنظیم ریجن (Smart Placement)
- `POST /pages/projects/{p}/deployments` — آپلود `_worker.js` به‌صورت **FormData** همراه `_routes.json` و `manifest`
- `POST /graphql` — خواندن آمار مصرف Workers/D1 (`workersInvocationsAdaptive`, `d1AnalyticsAdaptiveGroups`)

**چالش CORS:** تماس مستقیم مرورگر به API کلودفلر ممکن نیست؛ بنابراین همهٔ این فراخوانی‌ها **از داخل خود Worker** انجام می‌شود.

### ۴.۴ آپدیت خودکار (OTA)

`POST /api/update-panel`:
1. دریافت `Source.js` از مخزن رسمی با `fetchWithFallback` (دو آینه: یک ورکر CDN + raw.githubusercontent)
2. اجرای `obfuscateSourceForUpdate` — تبدیل سورس به payload فشرده‌شده (base64 + کلیدهای XOR نسخه) که قابل دیپلوی است
3. ارسال به API کلودفلر (Workers یا Pages) — **دیتابیس و کاربران دست‌نخورده می‌مانند** چون D1 جداست

### ۴.۵ Sub-Relay (نکته ظریف)

اگر پنل روی `*.pages.dev` باشد، لینک‌های ساب از طریق یک ورکر رلهٔ ثانویه (`relay.txt` ← `f3858...workers.dev`) سرو می‌شوند:
`SUB_RELAY_ORIGIN + '/' + hostname + '/feed/' + username` — دلیل: یکپارچه‌سازی لینک ساب و دور زدن محدودیت‌های احتمالی پیش‌نمایش Pages.

---

<a name="۵"></a>
## ۵. ساختار دیتابیس D1

### جدول `users` (با مهاجرت خودکار ستون در هر بوت)

ستون‌های اولیه:
`id, username (UNIQUE), uuid, limit_gb, expiry_days, ips, connection_type, tls, port, used_gb, is_active, last_active, created_at`

ستون‌هایی که در طول زمان با `PRAGMA table_info` + `ALTER TABLE ADD COLUMN` اضافه شده‌اند (نمونه کامل):

| دسته | ستون‌ها |
|---|---|
| سهمیه | `limit_req`, `used_req`, `lifetime_used_gb`, `auto_reset_vol_days`, `auto_reset_req_days`, `last_reset_vol_time`, `last_reset_req_time` |
| دستگاه همزمان | `ip_limit`, `max_connections`, `active_ips` (JSON ریزرف شده با timestamp) |
| فیلتر محتوا | `block_porn`, `block_ads` |
| ضدفیلتر کلاینت | `frag_len` (پیش‌فرض `200-3000`), `frag_int` (پیش‌فرض `1-2`), `advanced_frag`, `cipher_suites`, `tls_mask`, `ech`, `fingerprint` (پیش‌فرض `chrome`), `dial_mode` |
| خروجی/پروکسی | `user_proxy_ip`, `user_proxy_iata`, `user_socks5` (JSON آرایهٔ چندلوکیشن), `auto_rotate_ip`, `rotate_time`, `ip_operator`, `ip_count`, `last_rotate_time`, `auto_rotate_user_proxy`, `enable_direct` |
| رفتار اشتراک | `start_on_first_connect`, `first_connection_time`, `trojan_hash` (SHA-224) |

### جدول `settings` (کلید/مقدار)

`panel_password`, `cf_token`, `cf_account_id`, `req_total`, `req_today`, `req_last_date`, `tg_proxy_*` (secret/name/enabled/status/traffic/req...), `gfx_enabled`, `panel_theme`, `auto_update`, `last_auto_reset_check`, `deleted_users_gb`, ...

---

<a name="۶"></a>
## ۶. هسته پروکسی: پروتکل‌ها و فرمول‌ها

### ۶.۱ تشخیص خودکار پروتکل از هدر اول (Triple-Protocol Engine)

هیچ پارامتر جداگانه‌ای نیست؛ پروتکل از **بایت‌های اول پیام WebSocket** استخراج می‌شود:

```
شرط تروجان: طول ≥ 58 و بایت‌های 0..55 دقیقاً یک رشته hex 56 کاراکتری و بایت‌های 56..57 == 0x0D 0x0A (\r\n)
شرط Shadowsocks: بایت اول ∉ {0x00, 0x01, 0x02, 0x03}
بقیه: VLESS
```

سپس با `connection_type` کاربر تطبیق داده می‌شود (اگر کاربر فقط vless باشد و هدر تروجان بیاید، سوکت بسته می‌شود).

### ۶.۲ VLESS

- پارس: `version | optLen | options | cmd | port | addrType | addr`
- `addrType`: 1 = IPv4، 2 = دامنه، 3 = IPv6
- احراز هویت: `uuid` با lookup در D1 (`WHERE uuid = ? COLLATE NOCASE`)
- پاسخ اول: بایت version + 0x00

### ۶.۳ Trojan

- هش کاربر: **`sha224Pure(uuid)`** — در ستون `trojan_hash` (با مهاجرت خودکار: اگر هش نبود، بین همهٔ کاربران فعال محاسبه و ذخیره می‌شود)
- احراز: `WHERE trojan_hash = ? OR uuid = ?`

### ۶.۴ Shadowsocks (پیاده‌سازی اختصاصی)

- **کلید اصلی:** تابع `EVP_BytesToKey` شبیه‌سازی‌شده با MD5 در حلقه تا ۳۲ بایت
- **زیرکلید:** `HKDF-SHA1(info="ss-subkey", salt=32-byte salt)` → AES-256-GCM
- هدر: `salt(32) | lenAEAD(18) | payloadAEAD(2+16)` — nonce با افزایش بلوکی بعد از هر chunk
- کاربر از طریق **مسیر URL** پیدا می‌شود: `/stream/PANEL_ZEUS/<بخش چهارم UUID>` با `uuid LIKE '%key'`
- `v2ray-plugin` روی WebSocket: `pluginOpts = v2ray-plugin;mode=websocket;mux=0;host=...;path=...[;tls]`

### ۶.۵ مسیر اتصال (path) — فرمول

```
path = /stream/PANEL_ZEUS/<uuid.split('-')[4]>            ← لوکیشن مستقیم/اولیه
path = /stream/PANEL_ZEUS/<uuid.split('-')[4]>/loc-<i>    ← لوکیشن شماره i (پروکسی)
```

سرور هدر path را چک می‌کند؛ پس **هر لوکیشن یک اتصال WS جدا با همان UUID** است.

### ۶.۶ تصمیم اتصال خروجی (در connectTCP)

```
۱) اگر مقصد خود پنل/ workers.dev/ pages.dev باشد (حلقه):
      → race بین ۴ پروکسی VIP تصادفی (Promise.any) چون connect مستقیم CF→CF ممکن نیست
۲) اگر پروکسی SOCKS کاربر (user_socks5) تعریف شده:
      → connectProxy (SOCKS4 / SOCKS5 / HTTP)
      → در صورت خطا و auto_rotate_user_proxy=1 → replaceBrokenProxy (جایگزینی خودکار)
۳) حالت مستقیم:
      → connectDirect (API سرورهای cloudflare:sockets)
      → در صورت شکست: fallback به <iata>.proxyip.cmliussss.net (لیست ۵۱ IATA بین‌المللی)
      → بعد: race بین ۳ پروکسی VIP
```

### ۶.۷ UDP و DNS

- `forwardvIeesUDP` / `forwardTrojanUDP`: تونل DNS روی پورت 53 (cmd=2/3)
- مقصد DNS: `8.8.4.4` یا DoH `https://cloudflare-dns.com/dns-query` (با حالت‌های بلاک)

### ۶.۸ جلوگیری از سوءاستفاده

- بستن اتصال به `port 25` (SMTP) و آدرس‌های داخلی (`127.`, `10.`, `192.168.`, `172.16-31.`, `fd..`, `fe80:` و ...)
- نرمال‌سازی IP کلاینت: IPv4 به شبکه `/24` و IPv6 به `/64` (برای شمارش دستگاه همزمان)

---

<a name="۷"></a>
## ۷. فرمول تولید کانفیگ و ساب‌لینک

### ۷.۱ فرمول رسمی تعداد کانفیگ‌ها (در خود پنل هم هست)

```
تعداد کل کانفیگ = ۳ + (تعداد لوکیشن‌ها) × (تعداد آی‌پی تمیز) × (تعداد پورت) × (تعداد پروتکل) × (تعداد ECH)
```

- **۳ کانفیگ اول جعلی/هشداری هستند:** یک لینک با `@0.0.0.0:1` حاوی اطلاعات باقی‌مانده + دو لینک با remark هشدار («پنل رایگان و غیرقابل فروش» و «ساخت رایگان @ZEUS_PANEL_BOT») — عمداً ابتدای ساب قرار می‌گیرند.
- **لوکیشن‌ها** = پروکسی‌های `user_socks5` (+ یکی برای direct اگر `enable_direct=1`)
- **آیپی تمیز** = از `ips.txt`/`ip6.txt`/`dom.txt` با `auto_rotate_ip` و `ip_count` (پیش‌فرض ۱۵–۲۰)
- **پورت‌ها** = لیست جدا با `,` (پورت‌های TLS: `443,2053,2083,2087,2096,8443` → `security=tls`، بقیه → `none`)
- **پروتکل‌ها** = `vless,trojan,shadowsocks` (ترکیبی با `,`)
- **ECH** = لیست جدا با `,` و پسوند پروتکل resolver: `+udp://`, `+tcp://`, `+https://dns-query`

### ۷.۲ شکل لینک‌های خروجی

```text
vless://<uuid>@<ip>:<port>?path=/stream/PANEL_ZEUS/<uuid4>/loc-<i>&security=tls|none
     &encryption=none&host=<panel-host>&type=ws
     &insecure=0&fp=<chrome|safari|...>&allowInsecure=0&sni=<panel-host>
     &fragment=<frag_len>,<frag_int>[,tlshello]
     #<remark با پرچم کشور + اطلاعات باقی‌مانده>

trojan://<uuid>@<ip>:<port>?... (مشابه)

ss://<uuid>@<ip>:<port>?...&plugin=v2ray-plugin%3Bmode%3Dwebsocket%3B... (Shadowsocks)
```

- **remark** شامل: پرچم ایموجی کشور لوکیشن (`user_proxy_iata` یا geo از `ip-api.com`) + حجم/زمان/ریکوئست باقی‌مانده
- **هدر ساب:** `Subscription-Userinfo: upload=0; download=<bytes>; total=<limit>; expire=<timestamp>` + `Profile-Title`, `Support-Url`, `Profile-Update-Interval: 12`

### ۷.۳ خروجی‌ها

| مسیر | خروجی |
|---|---|
| `/sub/<user>` | base64 یک‌خطی (v2rayNG/Xray) |
| `/feed/<user>` | همان متنی (برای لینک مستقیم) |
| `/yaml/<user>` | YAML سازگار Clash / sing-box |
| `/status/<user>` | صفحه HTML وضعیت کاربر + QR + لینک‌های کپی (هدرهای ساب هم دارد) |

---

<a name="۸"></a>
## ۸. سیستم سهمیه و کنترل کاربر

### ۸.۱ چهار محور محدودیت

1. **حجم** (`limit_gb` / `used_gb` / `lifetime_used_gb`)
2. **ریکوئست** (`limit_req` / `used_req`) — تقریباً هر اتصال/درخواست
3. **زمان** (`expiry_days` + حالت `start_on_first_connect` — شمارش از اولین اتصال واقعی)
4. **دستگاه همزمان** (`ip_limit` + `active_ips` با پنجره ۳ دقیقه‌ای)

### ۸.۲ مکانیزم شمارش ترافیک (بهینه‌سازی برای D1)

```
بایت‌ها اول در حافظه Worker (Map) جمع می‌شوند
  → flush هر ۲۵۶KB به کش محلی
  → نوشتن در D1 فقط وقتی:
        • ۵۰۰MB انباشته شده (و آخرین نوشتن > ۳ دقیقه پیش)، یا
        • ۱۵ دقیقه گذشته، یا
        • اتصال کاربر قطع شده (≥20MB یا ≥10 دقیقه یا ≥20 ریکوئست)
  → با قفل نوشتن per-user تا UPDATE همزمان نشود
```

- **Heartbeat:** هر ~۲۰–۲۵ ثانیه وضعیت کاربر (فعال، حجم، انقضا، IPهای فعال) چک می‌شود؛ در صورت اتمام → `is_active=0` و بستن سوکت.
- **شمارنده درخواست کل پنل** (`trackRequest`): هر ۱۵ دقیقه یا ۵۰۰۰ درخواست در `settings` ذخیره می‌شود — برای نمایش سهمیه ۱۰۰K روزانهٔ Cloudflare.
- **ریست خودکار:** `checkAutoResets` (حداکثر ساعتی یک بار، با کش Cache API بین نمونه‌های Worker) حجم/ریکوئست را بر اساس `auto_reset_vol_days` / `auto_reset_req_days` صفر و کاربر را فعال می‌کند.
- **UI:** نوارهای پیشرفت مصرف Workers و D1 (خواندن GraphQL کلودفلر).

---

<a name="۹"></a>
## ۹. سیستم آیپی تمیز، چرخش و چندلوکیشن

### ۹.۱ منابع IP (از خود مخزن، با کش ۲۴ ساعته)

| فایل | محتوا |
|---|---|
| `ips.txt` | ~۳۹٬۷۲۹ آیپی تمیز IPv4 (بیشتر زیرشبکه‌های کلودفلر مثل 103.11.212.x) |
| `ip6.txt` | ۷۰۸ آیپی IPv6 |
| `dom.txt` | ۹۵۹ دامنه (برای حالت domain-fronting/DIY) |

### ۹.۲ فرمول انتخاب (`getRandomIps`)

```
نوع (ip_operator): ipv4 | ipv6 | domain | mixed | ipv4+ipv6 ...
تعداد: ip_count (پیش‌فرض ۱۵-۲۰)
توزیع: round-robin بین استخرهای فعال (demands) تا سهم هر نوع عادلانه شود
سپس pickRandom بدون تکرار اندیس
خروجی: [host_اصلی, ...ipهای تصادفی]
```

اگر `auto_rotate_ip=0` باشد، فقط لیست دستی `ips` (جداکننده newline) استفاده می‌شود.

### ۹.۳ چندلوکیشن (Multi-Location تا ۸ پروکسی)

`user_socks5` به‌صورت JSON:
```json
[{"proxy":"socks5://user:pass@ip:port","country":"DE"}, {"proxy":"...","country":"US"}]
```

- هر آیتم یک **لوکیشن** است → در ساب تبدیل به `/loc-i` می‌شود
- `enable_direct` → افزودن مسیر مستقیم (پرچم 🌐)
- geoIP پروکسی نامشخص با `ip-api.com` تعیین می‌شود
- **«راکت»:** تست پینگ موازی همهٔ پروکسی‌های VIP یک کشور و ساخت فوری سریع‌ترین (`Promise.any`)

### ۹.۴ خودترمیمی پروکسی (`replaceBrokenProxy`)

هنگام خطای اتصال (اگر `auto_rotate_user_proxy=1`):
1. تعیین کشور پروکسی خراب (اگر نامشخص → تلاش از طریق خود پروکسی به ip-api)
2. ساخت صف منابع: `proxy_vip/<کشور>` ← بقیهٔ کشورهای VIP (تصادفی) ← `proxy/<کشور>` ← `proxy/ALL.txt`
3. Shuffle → تست دسته‌ای (۱۵ تا از کشور خودش، ۳ تا از بقیه) به‌صورت موازی با timeout ثانیه‌ای
4. اولین پاسخ‌دهنده جایگزین و در D1 ذخیره می‌شود (با قفل per-user)

### ۹.۵ اسکنرها

- **`zeus-scanner.txt`**: یک فایل سه‌بخشی (`---HTML---`, `---PYTHON---`, `---POWERSHELL---`) — اجرا با یک خط در Pydroid یا CMD → سرور لوکال `127.0.0.1:8000` با UI فارسی RTL (اسکنر SNI با TLS handshake و بررسی هدر cf-ray)
- **ریپو `panel-zeus/IP-scanner`** (فورک از `vantablack-0/CF-Scanner`): نمونه‌برداری تصادفی offline از CIDRهای رسمی کلودفلر، نمره‌دهی وزنی ping/jitter/loss، تست واقعی با **هسته Xray** داخل تونل و speedtest از speed.cloudflare.com

---

<a name="۱۰"></a>
## ۱۰. ابزارهای عبور از فیلترینگ (تنظیمات روی کانفیگ)

> نکته: این قابلیت‌ها عمدتاً **سمت کلاینت** اعمال می‌شوند؛ پنل فقط پارامترها را در لینک/یوآرآی‌ال قرار می‌دهد.

| قابلیت | پارامتر در کانفیگ | جزئیات |
|---|---|---|
| **TLS Fragmentation** | `&fragment=<len>,<int>[,tlshello]` | پیش‌فرض `200-3000` و `1-2` — تکه‌تکه کردن ClientHello |
| **Fingerprint مرورگر** | `&fp=chrome\|safari\|ios\|android\|edge` | شبیه‌سازی اثر انگشت TLS |
| **ECH** | لیست کامایی در `user.ech` | فایل‌های `ech-doh.txt`/`ech-tcp.txt`/`ech-udp.txt` (~۹۶۱ رکورد هر کدام)، `ech_dom.txt` (دامنه‌های ECH مثل cloudflare-ech.com)، `ech_dns.txt` (۳۲ DNS). در نام کانفیگ برچسب `ECH-UDP-1`, `ECH-DOH-2`... می‌خورد |
| **Dial Mode (Deccoy)** | `user.dial_mode` | دامنه‌های `decoy*.*.<domain>` + IP پیش‌فرض `188.114.99.0` + IPv6 خروجی ویژه (`2606:4700:...`) — مهاجرت v2 در اسکیما هم دارد |
| **Cipher Suites سفارشی** | `cipher_suites` (JSON) | مطابق قابلیت‌های PattN/PattNG (`cs`) |
| **TLS Masking** | `tls_mask` | SNI/Host سفارشی (`fm`) |
| **Fragment پیشرفته JSON** | `advanced_frag` | ساختار `fm` پترنیها |
| **پورت‌های TLS** | `443, 2053, 2083, 2087, 2096, 8443` | تشخیص خودکار `security=tls` |

**پیش‌فرض‌های اپراتوری ایران** (MCI, Irancell, Rightel, TCI, Gaming) در UI پنل به‌صورت preset ارائه می‌شوند.

---

<a name="۱۱"></a>
## ۱۱. بلاک محتوا با DoH (per-user)

| تنظیم | DNS ساده | DoH |
|---|---|---|
| فقط پورنوگرافی | `1.1.1.3` | `https://family.cloudflare-dns.com/dns-query` |
| فقط تبلیغات | `94.140.14.14` | `https://dns.adguard-dns.com/dns-query` |
| هر دو | `94.140.14.15` | `https://family.adguard-dns.com/dns-query` |

مکانیزم:
1. اگر مقصد دامنه باشد، قبل از اتصال با DoH استعلام می‌شود
2. اگر پاسخ `0.0.0.0` / `::` / `127.0.0.1` باشد → **اتصال بسته می‌شود**
3. SafeSearch اجباری: `google.* → forcesafesearch.google.com`، `youtube → restrict.youtube.com`، `bing → strict.bing.com`، `duckduckgo → safe.duckduckgo.com`

همچنین لیست `dom.txt` (۹۵۹ دامنه تبلیغاتی/ردیابی) به‌عنوان دامنه‌های تمیز در دسترس است.

---

<a name="۱۲"></a>
## ۱۲. پروکسی تلگرام روی خود ورکر (MTProto بدون VPS)

یکی از جذاب‌ترین بخش‌ها: **پیاده‌سازی کامل Telegram WebProxy داخل Worker**:

- **پروتکل فریم:** OPEN(0x01), DATA(0x02), CLOSE(0x03), WINDOW(0x04), PING(0x05), PONG(0x06), HELLO(0x10), WELCOME(0x11), BYE(0x1f) — هدر ۸ بایتی (type + streamId 24-bit + len 32-bit)
- **Handshake 64 بایتی** با AES-256-CTR (کلید از SHA-256(material‖secret)) — دقیقاً مانند MTProxy رسمی
- **سکرت:** ۳۲ کاراکتر hex (یا با پیشوند `dd` = FakeTLS-Mode)
- **DCهای تلگرام:** `149.154.175.50`, `149.154.167.51`, ... (۵ DC)
- **توکن‌ها:** bootstrap (payload.signature با HMAC-SHA256، TTL 30–600 ثانیه) و session token (43 کاراکتر base64url)
- **مسیرها:** `/api/v1/session` (HTTP POST/DELETE) و `/api/v1/ws` (WebSocket با `Sec-WebSocket-Protocol: tproxy-v1.<token>`)
- **لینک اتصال:** `https://t.me/webproxy?server=<host>&secret=<hex>`
- **صفحه پوششی:** درخواست‌های نادرست → صفحه 404 بی‌صدا (camouflage)
- **آمار:** مصرف بایت/ریکوئست در `settings` با batch (هر 50MB یا 50 ریکوئست یا 60 ثانیه)
- **Durable Object اختیاری:** اگر binding `SESSIONS` وجود داشته باشد، هر نشست به یک DO منتقل می‌شود

---

<a name="۱۳"></a>
## ۱۳. API پنل و احراز هویت

### ۱۳.۱ احراز هویت

- **تنظیم اولیه:** `POST /api/setup-password` → SHA-256 رمز → cookie `panel_session` (HttpOnly, Secure, SameSite=Lax, یک‌ساله)
- **ورود:** `POST /api/login` — **brute-force protection**: ۱۵ تلاش ناموفق = مسدودسازی ۱۵ دقیقه‌ای per-IP (`CF-Connecting-IP`)
- **بازیابی رمز:** `POST /api/recover` با توکن CF — با API کلودفلر اثبات می‌شود توکن متعلق به **صاحب پنل** است (چک workers.dev subdomain / pages project / zone مطابق دامنه پنل) → حذف پسورد و تنظیم مجدد

### ۱۳.۲ فهرست endpointهای اصلی

| گروه | مسیرها |
|---|---|
| auth | `setup-password`, `login`, `logout`, `recover`, `change-password` |
| کاربران | `GET/POST /api/users`، `PUT/DELETE /api/users/<name>` (ویرایش کامل، toggle، ریست volume/req/time)، `settings/bulk` |
| استقرار | `update-panel`, `restart-core`, `auto-update-setup` |
| ریجن خروجی | `placement-status`, `update-placement` (Smart / targeted / off) |
| پروکسی | `test-proxy`, `proxy-ip`, `public-proxies` (لیست از مخزن `aradava/proxy-atlas`) |
| تلگرام | `telegram-proxy/{status,save,update-secret,toggle,delete,reset-stats,save-token}` |
| متفرقه | `app-releases` (ورژن آخرین کلاینت‌های گیت‌هاب/استور) |

### ۱۳.۳ Smart Placement (تغییر ریجن خروجی بدون پروکسی)

`PLACEMENT_DATA` کاتالوگ کامل ریجن‌های **AWS (۳۴)**، **Azure (~۶۰)** و **GCP (~۲۰)** را دارد. با `PATCH /pages/projects/{name}` مقدار `placement` تنظیم می‌شود:

```json
{"deployment_configs":{"production":{"placement":{"mode":"targeted","target":[{"region":"eu-west-1"}]}}}}
```

(همراه compatibility flags: `nodejs_compat`, `allow_eval_during_startup`) — سپس دیپلوی مجدد `_worker.js` تا ریجن اعمال شود. برای پنل‌هایی که فقط Smart/Off می‌پذیرند، چند فرمت جایگزین امتحان و خطای CF گزارش می‌شود.

---

<a name="۱۴"></a>
## ۱۴. ربات تلگرام، مینی‌اپ و OTA

| جزء | توضیح |
|---|---|
| `@ZEUS_PANEL_BOT` | دیپلوی کامل (D1 + Worker/Pages + ساب‌دامین)، ثبت چند توکن CF، آپدیت پنل، بازیابی رمز، **تعمیر اکانت (خطای 1101)** |
| مینی‌اپ تلگرام | داشبورد موبایل: مدیریت پنل‌ها، مدیریت اکانت‌های CF، پینگ/سلامت پنل، دانلود کلاینت‌ها، صفحه وضعیت اشتراک |
| PWA وب پنل | `manifest.json` + `sw.js` (کش CDNها: Tailwind، SortableJS، QRCodeStyling، فونت وزیرمتن، flag-icons) — نصب روی iOS/Android/Desktop |
| دانلود کلاینت‌ها | از GitHub Releases: PattNG, v2rayNG, Happ, Hiddify, Karing, Exclave, **ArasClient**, Bettbox, FlClash, PattN, v2rayN, Clash Verge + استور iOS/Android (V2Box, Streisand, NPV, ...) — با کش ۶ ساعته در Cache API |

---

<a name="۱۵"></a>
## ۱۵. ابزارهای جانبی

### ۱۵.۱ `zeus-relay.sh` — رله SOCKS5 با GOST

یک اسکریپت bash تعاملی (منوی ۶ گزینه‌ای):
- نصب **GOST v2.11.5** به‌صورت binary در `/usr/local/bin/gost`
- پورت تصادفی (شروع 1080، افزایش ۱۰۰۰تایی در صورت اشغال)، یوزرنیم/پسورد تصادفی
- سرویس systemd + فایروال (ufw/firewalld/iptables)
- آمار ترافیک با `iptables -L -v` (روی همان پورت)
- پشتیبانی Ubuntu/Debian/CentOS/Rocky/Almalinux/Fedora
- کاربرد: ساخت **پروکسی VIP اختصاصی** روی VPS خودتان و استفاده در `user_socks5`

### ۱۵.۲ `proxy/` و `proxy_vip/`

- `proxy/`: ~۱۸۰ فایل `XX.txt` (پروکسی‌های عمومی به تفکیک کشور) + `ALL.txt`
- `proxy_vip/`: ~۶۵ فایل (نودهای VIP/سالم‌تر) — فقط ۱۷ کشور در `vip-list` (AE, BE, CA, DE, FI, FR, GB, GL, MX, NL, PL, PR, QA, RO, SE, TR, US)

---

<a name="۱۶"></a>
## ۱۶. ArasClient (آراز کلاینت) از صفر تا صد

### ۱۶.۱ شناسنامه

| ویژگی | مقدار |
|---|---|
| مخزن | `github.com/ArasTey/ArasClient` |
| ساخت | ۲۶ آگوست ۲۰۲۶ |
| ستاره / فورک | ~۴۱۸ / ~۲۹۰ |
| زبان | **Kotlin + Jetpack Compose** |
| لایسنس | **GPL-3.0** (برخلاف زئوس!) |
| پلتفرم | Android 7.0+ — APK با ABI split (arm64-v8a و universal) |
| نویسنده | **ArasTey** (توضیح پروفایل: «Free internet engineer — VPN clients, anti-censorship tooling, Cloudflare panels») |
| نسخه‌ها | v1.7.x (طبق HANDBOOK: نسخه ۱٫۷٫۱۰، versionCode 151) |

### ۱۶.۲ خویشاوندی (Genealogy)

```
2dust/v2rayNG  →  patterniha/PattNG  →  ArasTey/ArasClient
```

**هرگز از صفر نوشته نشده** — ادامهٔ فورک‌های زنجیره‌ای است؛ ولی امکانات و UI خودش را اضافه کرده.

### ۱۶.۳ معماری هسته

| جزء | مخزن | نقش |
|---|---|---|
| هسته اصلی | `ArasTey/xray-core` (فورک xray-core 26.9.1 با AnyTLS + AmneziaWG 3.1) | همهٔ پروکسی‌ها |
| Binding | `ArasTey/AndroidLibXrayLite` (gomobile) | ساخت AAR برای اندروید |
| Aether/WARP | `libaether.so` داخل APK (~۵۴MB per ABI) | MASQUE/WARP، gool/mim دومرحله‌ای، Psiphon و Tor کنار/داخل تونل |
| Mieru | پروسه کمکی | پروتکل mieru |

> همهٔ پروکسی‌ها به هستهٔ بومی واگذار می‌شود؛ اپ فقط **JSON کانفیگ را می‌سازد** و به هسته می‌دهد.

### ۱۶.۴ پروتکل‌ها

`VLESS · VMess · Trojan · Shadowsocks · Hysteria2 · Hysteria · WireGuard · SOCKS · HTTP · AnyTLS · AmneziaWG · MASQUE`
(فقط‌-import بودن MASQUE با `masque://` — بدون ویرایشگر دستی)

### ۱۶.۵ فرمت `.arasc` (کانتینر اختصاصی)

- **نسخه ۲** — JSON payload شامل: `subscriptions` (گروه‌ها با `remarks` و لیست پروفایل‌ها)، `subLinks` (لینک‌های اشتراک واقعی با guid)، `note` (یادداشت صادرکننده)، `exportedAt`
- **رمزگذاری اختیاری با پسورد** — هدر فایل مشخص می‌کند password-protected هست یا نه
- **کریپتوگرافی در AAR بسته:** `app/libs/arasc-crypto.aar` (سورس باز نیست)
- **سیاست Protected:** پروفایل‌های «محافظت‌شده» هرگز از مسیر export خام خارج نمی‌شوند (لایه داده، نه UI)
- وابستگی: `ArascContainer.encode/decode/peekHeader` در همان AAR

### ۱۶.۶ قابلیت‌های کلیدی اپ

- **Smart Connect:** تست → اندازه‌گیری → مرتب‌سازی → انتخاب → اتصال
- تست تأخیر و مرتب‌سازی سراسری، نتایج پایدار روی پروفایل
- **Cross-subscription:** مدیریت چند ساب همزمان، پاک‌سازی تکراری/نامعتبر، import دسته‌ای
- نمایش مصرف/حجم کل/انقضا از هدرهای ساب
- **اعلام‌های provider** (پیام سازنده داخل اپ)
- اشتراک‌گذاری با QR / TXT / `.arasc`
- **Per-app proxy** (پروکسی سطح اپلیکیشن اندروید)
- فونت/تم روشن و تاریک
- **Aether config editor:** پروتکل `wg|masque|gool|mim`، scan mode، obfuscation، IP version، transport، fragmentation و ECH روی h2، اسکن endpoint و تمدید کلید WARP، ترکیب با Psiphon/Tor
- **Delta patch:** فرمت `ARASDLT1` برای آپدیت‌های جزئی لیست‌ها
- ۱۷۸ تست واحد در ۲۷ فایل (طبق HANDBOOK)

### ۱۶.۷ پروژه‌های مرتبط ArasTey

| مخزن | توضیح |
|---|---|
| `ArasTey/freesub` | لیست کانفیگ رایگان که خود اپ مستقیم fetch می‌کند |
| `ArasTey/Aras-GP` | پنل Domain Fronting با Google Apps Script + CF Worker (Python/Flask) |
| `ArasTey/cf-optimizor` | بهینه‌ساز کلودفلر (۱۰۶ ستاره) |
| `ArasTey/TWP-CF` | تلگرام وب‌پروکسی CF |
| `ArasTey/WhiteAestherMobile` | کلاینت بومی Aether |
| `ArasTey/xray-core` + `AndroidLibXrayLite` | هسته و binding |
| `ArasTey/ArasClient-desktop` | نسخه دسکتاپ (C#) |

---

<a name="۱۷"></a>
## ۱۷. ارتباط زئوس و آراز

1. **پنل زئوس ArasClient را در لیست رسمی دانلود کلاینت‌هایش دارد** — در `APP_RELEASES_CONFIG` سورس زئوس: `repo: "ArasTey/ArasClient"` با regex انتخاب APKهای `universal`/`arm64-v8a`؛ لینک آخرین release از GitHub به‌صورت خودکار استخراج می‌شود.
2. هر دو پروژه **ایرانی‌تبار** و در خدمت عبور از فیلترینگ‌اند؛ زئوس «پنل/سرور» می‌دهد و آراز «کلاینت».
3. پنل‌های زئوس برای کلاینت‌ها: v2rayNG, PattNG, Hiddify, Karing, Happ, ArasClient, Streisand, V2Box, ...

---

<a name="۱۸"></a>
## ۱۸. مقایسه با پنل‌های مشابه (اکوسیستم CF Worker)

| پنل | تفاوت کلیدی |
|---|---|
| **Z-E-U-S** (ریپو رسمی) | ۳ پروتکل، تلگرام‌پروکسی، ریجن‌هوشمند، PWA، ربات دیپلوی، OTA — کامل‌ترین |
| **ZEUS Lite** (`ParsaST3`) | بازنویسی سبک: یک Worker + ~۱۲۲۹ خط، فقط VLESS، ویزارد نصب، RTL |
| **Omni** (`imgutss`) | VLESS+Trojan + ربات تلگرام + اسکنر، معماری مونولیت‌تر |
| **xray-panel-cf-worker** (`PersianPl`) | VMess/VLESS/Trojan/SS + WARP + پروفایل مسیریابی per-user + نودهای چنداکانته + 534 تست |
| **mini-zeus** | نسخه حداقلی مستقل، بدون وابستگی |
| **BPB/nahan/edgetunnel** (نام‌ها در توضیحات) | خانوادهٔ قدیمی‌تر همین ایده (Worker به‌عنوان edge tunnel) |

---

<a name="۱۹"></a>
## ۱۹. ملاحظات امنیتی، لایسنس و محدودیت‌ها

### لایسنس
- **فقط استفاده شخصی و غیرتجاری**؛ فروش/کرایه/ارائه سرویس، ایجاد derivative و بازتوزیع ممنوع (LICENSE رسمی).
- کد حاوی رشته‌های base64 با پیام‌های حفاظت از watermark و anti-resale است؛ در این تحقیق صرفاً **خوانده و گزارش** شده و هیچ دستکاری/دورزدنی انجام نشده.

### ریسک‌های امنیتی ذاتی
1. **توکن API کلودفلر در D1 ذخیره می‌شود** (`cf_token`) — هر کسی که به D1 دسترسی داشته باشد، مالک حساب CF است. (توکن باید حداقل‌دسترسی باشد و قابل revoke.)
2. پسورد پنل فقط SHA-256 بدون salt است (نسخه‌های قدیمی‌تر هم با `oldSha256` سازگار نگه داشته شده).
3. سوپرکاربر/ادمین واحد است؛ چندکاربره نیست.
4. **هر اتصال TCP = ۱ درخواست Worker** → سهمیه ۱۰۰K روزانه سریع پر می‌شود؛ mux در کلاینت‌ها کمک می‌کند (ولی ممکن است با بعضی پنل‌ها ناسازگار باشد).
5. محدودیت‌های D1 رایگان: ۱۰۰K نوشتن/روز و ۵M خواندن/روز (خود پنل خطای مربوطه را «ساعت ۳:۳۰ درست میشه» گزارش می‌کند — ساعت reset روزانه CF).
6. قابلیت‌های **REALITY/XTLS/Hysteria2 روی Worker معنا ندارند** (UDP خام محدود) — فقط DNS تونل‌شده.

### نکات جالب کد (مشاهده‌شده در سورس)
- برخی بررسی‌ها با کامنت `/* Bypassed: ... */` رها شده‌اند (مثلاً بخشی از اعمال سقف IP در heartbeat) — نشان از تست/تحلیل داخلی توسعه‌دهنده دارد.
- پنل صفحهٔ کاملاً معمولی (شبیه nginx) به‌عنوان **decoy** برمی‌گرداند.
- آمار مصرف CF با **GraphQL** خوانده می‌شود، نه REST.

---

<a name="۲۰"></a>
## ۲۰. نقشه راه یادگیری صفر تا صد

```
مرحله ۰ — مفاهیم پایه
  ▸ TCP/TLS/WebSocket  ▸ DNS/DoH  ▸ پروکسی SOCKS4/5/HTTP
  ▸ خانواده V2Ray: VLESS/VMess/Trojan/SS و transportهای WS/gRPC/HTTPUpgrade

مرحله ۱ — Cloudflare Workers
  ▸ ماژولار ورکر (fetch handler)، cloudflare:sockets
  ▸ D1 (SQLite سرورلس) + مهاجرت اسکیما
  ▸ Cache API، waitUntil، محدودیت‌های CPU/Free tier
  ▸ Pages vs Workers، Smart Placement

مرحله ۲ — پروتکل‌ها را دست‌نویس بخوان
  ▸ هدر VLESS (RFC-style) و فریم‌های Trojan
  ▸ Shadowsocks AEAD (EVP_BytesToKey + HKDF) و v2ray-plugin
  ▸ مسیر `/stream/...` چطور در WS path پیاده می‌شود

مرحله ۳ — منابع IP و anti-censorship
  ▸ CIDRهای کلودفلر و اسکنر SNI (cf-ray)
  ▸ TLS Fragment / Fingerprint / ECH / Dial-Mode
  ▸ روتینگ خروجی: direct ↔ SOCKS ↔ proxyip fallback

مرحله ۴ — سمت مدیریت
  ▸ احراز هویت کوکی‌ای + rate limit + recovery با API
  ▸ فرمول کوئوتا و شمارش ترافیک با کش/بچ
  ▸ Cloudflare API: tokens, accounts, pages deployments, GraphQL analytics

مرحله ۵ — اکوسیستم کلاینت
  ▸ v2rayNG → PattNG → ArasClient (زنجیره فورک)
  ▸ فرمت ساب base64 و YAML و هدر Subscription-Userinfo
  ▸ MTProto/WebProxy (پروتکل فریم تلگرام)

مرحله ۶ — تمرین عملی (با رعایت لایسنس و قوانین)
  ▸ استقرار ZEUS Lite یا mini-zeus روی اکانت CF خودت
  ▸ ساخت کاربر، خواندن ساب در v2rayNG، رهگیری با ورکر dev
  ▸ نوشتن یک Worker سادهٔ VLESS-WS خودت از صفر (~300 خط)
```

---

### منابع کلیدی

- مخزن اصلی: https://github.com/panel-zeus/Z-E-U-S (Source.js، README فارسی/انگلیسی)
- اسکنر IP: https://github.com/panel-zeus/IP-scanner
- کلاینت: https://github.com/ArasTey/ArasClient (+ `ArasTey/xray-core`، `ArasTey/AndroidLibXrayLite`)
- ربات: https://t.me/ZEUS_PANEL_BOT — کانال: https://t.me/PANEL_ZEUS
- فورک‌های شاخص: `ParsaST3/Zeus-Panel-Lite-`، `imgutss/omni`، `PersianPl/xray-panel-cf-worker`
- ریشه تاریخچه: AG-Morgan و aradava (ریپو اصلی حذف‌شده)
