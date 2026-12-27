# -*- coding: utf-8 -*-
"""Persian strings, chunk 4: the inline fragments an HTML-accurate extractor sees.

The panel wraps a single sentence across <b>/<code> tags, so the extractor hands over pieces of
it ("… 但 Worker 本身", "不会", "候选优先级与回退顺序"). Each piece needs its own entry; the
pieces are ordered inside the paragraph, and RTL re-flow keeps them coherent.
"""

FA_PART_4 = {
    # paragraph 1 — proxy mode guarantee
    "「仅代理」保证出口 IP 与配置一致（直连会暴露 Cloudflare 原生出口）。 代理全部失败时直接报错，":
        "«فقط پروکسی» تضمین می‌کند IP خروجی با پیکربندی یکی باشد (اتصال مستقیم، خروجی بومی Cloudflare را فاش می‌کند). اگر همهٔ پروکسی‌ها شکست بخورند خطا داده می‌شود،",
    "不会": "و",
    "改走直连或内置反代池；失败原因会写入诊断（/__diag）。 四种模式改变的是":
        "به اتصال مستقیم یا استخر معکوس داخلی نمی‌رود؛ دلیل شکست در عیب‌یابی (/__diag) ثبت می‌شود. این چهار حالت چیزی را عوض می‌کنند که",
    "候选优先级与回退顺序": "اولویت نامزدها و ترتیب بازگشت",
    "，不是简单开关：代理与直连不会混进同一竞速池。":
        "است، نه یک کلید ساده: پروکسی و اتصال مستقیم در یک میدان رقابت قرار نمی‌گیرند.",

    # paragraph 2 — IPv6 boundary
    "IPv6 支持边界：入站可解析 IPv6 目标，SOCKS5 与 HTTP CONNECT 上游也可写 IPv6 地址； 但 Worker 本身":
        "مرز پشتیبانی IPv6: در ورود می‌توان هدف IPv6 را حل کرد و در SOCKS5 و HTTP CONNECT بالادستی هم نشانی IPv6 قابل نوشتن است؛ اما خودِ Worker",
    "不支持直接连接 IPv6 目标出站": "اتصال مستقیم خروجی به هدف IPv6 را پشتیبانی نمی‌کند",
    "，此类目标需经代理落地或 NAT64 转换。": "، و چنین هدفی باید از پروکسی بگذرد یا با NAT64 تبدیل شود.",

    # aggressive redial help
    "默认关闭：只在「直连出口 + 443/80 端口」且发出请求后一个字节都收不到时，才自动换到内置反代入口重试。开启后即使配了落地代理 / ProxyIP 或访问其它端口也会重拨；同一请求可能在另一条上游被重复执行，并绕过你指定的出口。仅排查「连上但没数据」时临时开启。":
        "به‌طور پیش‌فرض خاموش است: تنها وقتی «خروج مستقیم روی پورت ۴۴۳/۸۰» درخواست را فرستاد و هیچ بایتی برنگشت، خودکار از ورودی معکوس داخلی دوباره آزمایش می‌کند. با فعال‌سازی، حتی اگر پروکسی فرود / ProxyIP چیده باشید یا پورت دیگری هدف باشد دوباره شماره‌گیری می‌شود؛ ممکن است یک درخواست روی بالادست دوم تکرار اجرا شود و از خروجی تعیین‌شدهٔ شما رد شود. این گزینه را موقتاً و فقط برای عیب‌یابی «وصل شد ولی داده نیامد» روشن کنید.",

    # ECH notes
    "Clash 订阅": "اشتراک Clash",
    "分享链接": "لینک اشتراک",
    "① 开启后 Clash 订阅不再下发 client-fingerprint":
        "① با فعال‌سازی، client-fingerprint در اشتراک Clash فرستاده نمی‌شود",
    "（uTLS 指纹与 ECH 不能共存，同时开启会让所有节点握手失败）；":
        "(اثر انگشت uTLS و ECH با هم جا نمی‌شوند؛ هر دو روشن یعنی شکست دست‌دهی همهٔ گره‌ها)؛",
    "② sing-box 订阅不下发 ECH": "② در اشتراک sing-box هم ECH فرستاده نمی‌شود",
    "（该字段 1.13 才有，旧内核会对整份配置报未知字段，导入后一个节点都没有）。":
        "(این فیلد از نگارش 1.13 وجود دارد؛ هستهٔ کهنه کل پیکربندی را ناشناخته می‌خواند و هیچ گره‌ای وارد نمی‌شود).",

    # data budget
    "。单连接累计传输超过该值即断开；": " . با گذر هر اتصال از این مقدار، قطع می‌شود؛",
    "下载大文件": "بارگیری فایل بزرگ",
    "超上限会断开一次，不支持断点续传的客户端可调高。 填 0 = 不限制，慢速客户端的数据会一直堆积，极端情况下触发内存上限（1101）。":
        "با رسیدن به سقف یک‌بار قطع می‌شود و کلاینتی که ادامهٔ دانلود را پشتیبانی نمی‌کند، مقدار را بالا ببرید. صفر یعنی بدون سقف؛ آنگاه در کلاینت کند داده انباشته می‌شود و در نهایت به سقف حافظه (۱۱۰۱) می‌رسید.",

    # scanner command sample: keep the command, localise the placeholders
    "npm i -g cfpilot cfpilot scan --host &lt;数据面域名&gt; --panel &lt;控制面域名&gt;":
        "npm i -g cfpilot\ncfpilot scan --host &lt;دامنه-دیتاپلین&gt; --panel &lt;دامنه-کنترل‌پلین&gt;",

    # table / pill fragments rendered from template literals
    '<tr><td colspan="6" class="muted">当前暂无可用节点</td></tr>':
        '<tr><td colspan="6" class="muted">در حال حاضر هیچ گره‌ای موجود نیست</td></tr>',
    "条</span>": "مورد</span>",
    '<span class="muted">暂无节点分布数据</span>':
        '<span class="muted">داده‌ای برای توزیع گره‌ها نیست</span>',
    '<span class="pill">合并去重 -': '<span class="pill">حذف تکرار -',
    '<span class="pill">节点上限截断 -': '<span class="pill">کاهش به سقف گره -',
    '<span class="pill">提示': '<span class="pill">راهنمایی',
    '<span class="pill">地区过滤': '<span class="pill">پالایش منطقه',
    '&nbsp;&nbsp;&nbsp;控制面 <a href="': "&nbsp;&nbsp;&nbsp;کنترل‌پلین <a href=",
    "· 数据面 <a href=\"": "· دیتاپلین <a href=",

    # local pool confirmations
    "确定要清空本地真连接优选池中的所有 IP 吗？": "همهٔ IPهای استخر بهینه‌یابی اتصال واقعی محلی پاک شود؟",
    "本地优选池已清空": "استخر بهینه‌یابی محلی پاک شد",
}

# Literal config samples: the bytes are what the client actually parses, so they stay untouched.
KEEP = {
    "[custom]&#10;ruleset=🎯 全球直连,[]GEOIP,CN&#10;custom_proxy_group=🚀 节点选择`select`[]♻️ 自动选择`[]DIRECT",
}
