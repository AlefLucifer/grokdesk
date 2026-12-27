# -*- coding: utf-8 -*-
"""Persian for messages the **server** sends back (packages/worker-core/src/**).

The console prints them verbatim inside `toast()`, so a Persian panel would still flash Chinese
errors like 未登录或会话已过期. Editing ~30 upstream source files to translate them would make every
merge painful, so the fork translates at the single display boundary instead: darli-fa-panel.py
injects `faMsg()` into panel.html and wraps the `toast()` body. Patterns (`{}` placeholders stand
for the `${expr}` interpolation upstream builds) cover the productive shapes.

Order matters: the first match wins.
"""

# exact server messages
FA_MESSAGES = [
    ("未登录或会话已过期", "نشست شما منقضی یا فعال نیست؛ دوباره وارد شوید"),
    ("请输入密码", "رمز را وارد کنید"),
    ("密码错误", "رمز نادرست است"),
    ("Token 校验失败", "اعتبارسنجی توکن ناموفق بود"),
    ("接口不存在", "این سرویس وجود ندارد"),
    ("缺少配置对象", "شیء پیکربندی فرستاده نشده"),
    ("缺少 raw 字段", "فیلد raw وجود ندارد"),
    ("请求体过大", "بدنهٔ درخواست بیش از حد بزرگ است"),
    ("请求体解析失败", "تجزیهٔ بدنهٔ درخواست ناموفق بود"),
    ("面板数据损坏", "داده‌های پنل آسیب دیده‌اند"),
    ("没有可导入的字段（确认是本项目导出的配置文件？）",
     "هیچ فیلدی برای واردسازی نیست (مطمئن شوید فایل خروجی همین پروژه است؟)"),
    ("没有可识别的条目（已跳过", "هیچ مورد شناخته‌شده‌ای نیست (نادیده گرفته شد:"),
    ("行）", "خط)"),
    ("没有可识别的反代入口", "هیچ ورودی پروکسی معکوس شناخته‌شده‌ای نیست"),
    ("分流规则过长（上限 20000 字符）", "قوانین تفکیک بیش از حد بلند است (سقف ۲۰٬۰۰۰ نویسه)"),
    ("没有可用的出站拨号方式", "هیچ روش شماره‌گیری خروجی در دسترس نیست"),
    ("未配置落地代理", "پروکسی فرود پیکربندی نشده"),
    ("未配置 ProxyIP", "ProxyIP پیکربندی نشده"),
    ("当前运行时不支持 startTls", "این زمان‌اجرا از startTls پشتیبانی نمی‌کند"),
    ("VLESS 头未到达", "سربرگ VLESS نرسید"),
    ("SOCKS5 握手失败：非法响应", "دست‌دهی SOCKS5 ناموفق: پاسخ نامعتبر"),
    ("SOCKS5 用户名/密码认证失败", "احراز کاربر/رمز SOCKS5 ناموفق"),
    ("SOCKS5 CONNECT 响应非法", "پاسخ SOCKS5 CONNECT نامعتبر است"),
    ("SOCKS5 响应截断", "پاسخ SOCKS5 ناقص است"),
    ("SOCKS5 响应地址类型非法", "نوع نشانی در پاسخ SOCKS5 نامعتبر است"),
    ("HTTP 代理响应非法", "پاسخ پروکسی HTTP نامعتبر است"),
    ("HTTP 代理响应不完整（连接被提前关闭）", "پاسخ پروکسی HTTP ناکامل است (اتصال زود بسته شد)"),
    ("HTTP 代理响应头超过 8192 字节", "سربرگ پاسخ پروکسی HTTP از ۸۱۹۲ بایت بیشتر است"),
    ("远程优选池响应超过 {bytes} 字节上限", "پاسخ استخر بهینه راه دور از سقف {bytes} بایت گذشته است"),
    ("CPU 预算超限（{ms}ms），已提前中止", "بودجهٔ CPU تمام شد ({ms}ms)؛ عملیات زودتر متوقف شد"),
]

# interpolated shapes: the `{}` marker stands for whatever upstream splices in
FA_PATTERNS = [
    (r"^SOCKS5 不支持的认证方式：(.+)$", "روش احراز SOCKS5 پشتیبانی نمی‌شود: $1"),
    (r"^HTTP 代理握手超时（(.+?) 无响应）$", "مهلت دست‌دهی پروکسی HTTP تمام شد (بدون پاسخ: $1)"),
    (r"^(.+?)超时（(.+?) 无响应）$", "$1 به مهلت رسید (بدون پاسخ: $2)"),
    (r"^远程优选池响应超过 (\d+) 字节上限$", "پاسخ استخر بهینهٔ راه دور از سقف $1 بایت گذشته است"),
    (r"^CPU 预算超限（(.+?)ms），已提前中止$", "بودجهٔ CPU فراتر رفت ($1ms)؛ عملیات متوقف شد"),
    (r"^(.+?)（已跳过 (\d+) 行）$", "$1 (خط‌های ناخوانا: $2)"),
    (r"^\[自研数据面\] 101 响应构造失败：(.*)$", "ساخت پاسخ 101 ناموفق بود: $1"),
]
