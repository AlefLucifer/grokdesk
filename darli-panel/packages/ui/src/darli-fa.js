/**
 * Darli Panel — Persian layer (fa)
 *
 * Upstream ships one hardcoded Chinese surface: renderer.ts is ~10 000 lines with its labels
 * inline, and index.html carries another ~60 000 CJK characters. Rewriting that by hand would
 * make every upstream merge a conflict. So the fork keeps upstream untouched and translates at
 * the DOM edge instead:
 *
 *   - exact dictionary for the labels that carry the interface
 *   - ordered pattern rules for the productive shapes (X 失败：, 正在 X…, 已 X, counters)
 *   - a MutationObserver, because most of the panel is rendered after load
 *   - RTL: direction, a Persian-first font stack and a few layout corrections
 *
 * Switch language from the nav (中文 / فارسی) or with `DarliFa.set('fa')`. Nothing here changes
 * behaviour — untranslated text falls back to the original.
 */
(function () {
  "use strict";

  var STORE = "darli.lang";

  var FA = {
    // nav + shell
    "凭据": "اعتبارنامه‌ها", "部署": "استقرار", "组网": "شبکه‌بندی", "优选": "بهینه‌یابی",
    "数据源": "منابع داده", "说明": "راهنما", "日志": "گزارش‌ها", "账户配置": "پیکربندی حساب",
    "Darli 部署与网络维护": "Darli — استقرار و نگهداری شبکه", "Darli +mesh": "Darli ‎+mesh",
    "版本": "نسخه", "本程序版本": "نسخهٔ برنامه", "状态": "وضعیت", "操作": "عملیات",
    "全部": "همه", "取消": "لغو", "关闭": "بستن", "刷新": "نوسازی", "保存": "ذخیره",
    "删除": "حذف", "启用": "فعال", "停用": "غیرفعال", "新增": "افزودن", "清空": "پاک کردن",
    "地址": "آدرس", "域名": "دامنه", "来源": "منبع", "中继": "ریل‌ی", "本机": "این دستگاه",
    "条": "مورد", "个": "عدد", "秒": "ثانیه", "未知": "ناشناخته", "未知错误": "خطای ناشناخته",
    "失败": "ناموفق", "成功": "موفق", "可用": "قابل استفاده", "在线": "آنلاین", "失联": "قطع‌شده",
    "直连": "اتصال مستقیم", "处理中": "در حال پردازش", "加载中…": "در حال بارگیری…",
    "读取中…": "در حال خواندن…", "检测中…": "در حال تشخیص…", "已复制": "کپی شد",
    "已保存": "ذخیره شد", "未保存": "ذخیره نشده", "已完成": "انجام شد", "未完成": "انجام‌نشده",
    "已停止": "متوقف شد", "未运行": "در حال اجرا نیست", "显示密钥": "نمایش کلید",
    "切换明暗主题": "تغییر پوستهٔ روشن/تیره",

    // deploy
    "开始部署": "شروع استقرار", "全新部署": "استقرار جدید", "更新现有部署": "به‌روزرسانی استقرار فعلی",
    "面板密码": "رمز پنل", "面板地址": "نشانی پنل", "盲中继域名": "دامنهٔ ریل‌ی مخفی",
    "增量回填": "پرکردن تدریجی", "覆盖回填": "پرکردن جایگزین", "协议验证": "اعتبارسنجی پروتکل",
    "请先点击「检查部署状态」按钮判断部署操作选择。":
      "اول دکمهٔ «بررسی وضعیت استقرار» را بزن تا مشخص شود کدام عملیات لازم است.",
    "账户下还没有部署过 Darli，去「部署」":
      "روی این حساب هنوز هیچ پنلی استقرار نیافته؛ به بخش «استقرار» برو",
    "未检查到Darli 实例，请到「": "هیچ نمونه‌ای یافت نشد؛ به بخش «",

    // optimisation
    "定时优选任务": "وظیفهٔ بهینه‌یابی زمان‌بندی‌شده", "反代优选": "بهینه‌یابی پروکسی معکوس",
    "网段采样": "نمونه‌برداری بازهٔ IP", "全量粗筛": "غربال کامل", "候选来源": "منابع کاندید",
    "开始优选": "شروع بهینه‌یابی", "优选完成": "بهینه‌یابی تمام شد", "优选未完成": "بهینه‌یابی کامل نشد",
    "测速": "تست سرعت", "性能测速": "تست عملکرد", "连通性": "اتصال‌پذیری", "轮数": "دورها",
    "平均 RTT": "میانگین RTT", "下行(MB/s)": "دریافت (MB/s)", "机房": "مرکز داده",
    "质量报告": "گزارش کیفیت", "质量检测": "سنجش کیفیت", "复测时间": "زمان آزمون مجدد",
    "目标站兼容性": "سازگاری با سایت هدف", "资源超限次数": "تجاوز به سقف منابع",
    "当前网络环境不具备 IPv6 测速条件": "محیط شبکهٔ فعلی شرایط تست IPv6 را ندارد",
    "点击按此列排序（再点一次翻转方向）": "برای مرتب‌سازی این ستون کلیک کنید (بار دوم: معکوس)",
    "删除选中的": "حذف موارد انتخابی", "没有勾选 IP": "هیچ IP انتخاب نشده",
    "参与同步": "مشارکت در همگام‌سازی", "自动识别": "تشخیص خودکار",
    "本机数据目录": "پوشهٔ داده‌های این دستگاه", "数据源": "منابع داده",
    "家宽体检": "سلامت‌سنجی اینترنت خانگی", "添加并保存": "افزودن و ذخیره",
    "— 请先检测账号 —": "— اول حساب را بررسی کنید —",
    "留空 = 自动。当前实际走：": "خالی = خودکار. مسیر فعلی:",
    "当前生效：": "در حال اعمال:",
    "检测到": "شناسایی شد",
    "正在优选…（下方进度条会实时更新）": "در حال بهینه‌یابی… (نوار پایین زنده به‌روز می‌شود)",
    "正在优选，请稍候…": "در حال بهینه‌یابی، لطفاً صبر کنید…"
  };

  // productive shapes: Chinese builds these mechanically, so a handful of patterns carries
  // a large share of the remaining text
  var RULES = [
    [/^(.+?)失败：$/, "$1 ناموفق:"],
    [/^(.+?)失败$/, "$1 ناموفق"],
    [/^(.+?)成功：$/, "$1 موفق:"],
    [/^(.+?)成功$/, "$1 موفق"],
    [/^正在(.+?)…$/, "در حال $1…"],
    [/^已(保存|复制|删除|更新|部署|完成)$/, "$1 شد"],
    [/^未(保存|运行|完成|检测到)$/, "هنوز $1 نیست"],
    [/^(\d+)\s*个$/, "$1 عدد"],
    [/^(\d+)\s*条$/, "$1 مورد"],
    [/^(\d+)\s*秒$/, "$1 ثانیه"],
    [/^(\d+)\s*轮$/, "$1 دور"],
    [/^(共|合计)\s*(\d+)/, "مجموعاً $2"]
  ];

  var ATTRS = ["title", "placeholder", "aria-label", "data-tip", "alt"];
  var SKIP_TAGS = { SCRIPT: 1, STYLE: 1, NOSCRIPT: 1, TEXTAREA: 1, CODE: 1, PRE: 1 };
  var CJK = /[\u3400-\u9FFF\u3000-\u303F\uFF00-\uFFEF]/;
  var originals = new WeakMap();
  var timer = 0;

  function lookup(text) {
    var key = text.trim();
    if (!key || !CJK.test(key)) return null;
    if (Object.prototype.hasOwnProperty.call(FA, key)) return FA[key];
    for (var i = 0; i < RULES.length; i++) {
      var m = key.match(RULES[i][0]);
      if (m) return key.replace(RULES[i][0], RULES[i][1]);
    }
    return null;
  }

  function translateNode(node) {
    if (node.nodeType === 3) {
      if (!CJK.test(node.nodeValue)) return;
      var out = lookup(node.nodeValue);
      if (out !== null && out !== undefined) {
        if (!originals.has(node)) originals.set(node, node.nodeValue);
        node.nodeValue = out;
      }
      return;
    }
    if (node.nodeType !== 1 || SKIP_TAGS[node.tagName]) return;
    for (var a = 0; a < ATTRS.length; a++) {
      var v = node.getAttribute(ATTRS[a]);
      if (v && CJK.test(v)) {
        var t = lookup(v);
        if (t !== null && t !== undefined) node.setAttribute(ATTRS[a], t);
      }
    }
    var child = node.firstChild;
    while (child) { translateNode(child); child = child.nextSibling; }
  }

  var observer = null;
  var translating = false;

  function flush(mutations) {
    if (translating) return;
    translating = true;
    try {
      for (var i = 0; i < mutations.length; i++) {
        var mu = mutations[i];
        if (mu.type === "attributes" || mu.type === "characterData") translateNode(mu.target);
        else for (var j = 0; j < mu.addedNodes.length; j++) translateNode(mu.addedNodes[j]);
      }
    } finally { translating = false; }
  }

  var CSS = [
    "html[dir=rtl] { font-family: 'Vazirmatn', 'Noto Sans Arabic', 'Segoe UI', Tahoma, 'Iranian Sans', sans-serif; }",
    "html[dir=rtl] body { letter-spacing: 0; }",
    "html[dir=rtl] .tabs, html[dir=rtl] .subtabs, html[dir=rtl] .mesh-tabs { direction: rtl; }",
    "html[dir=rtl] input[type=search], html[dir=rtl] input[type=text], html[dir=rtl] textarea { text-align: right; }",
    "html[dir=rtl] code, html[dir=rtl] .mono, html[dir=rtl] pre { direction: ltr; text-align: left; unicode-bidi: embed; }",
    "html[dir=rtl] table { direction: rtl; }",
    "html[dir=rtl] .table-resizer { right: auto; left: 0; }",
    "#darli-lang { margin-inline-start: auto; font: inherit; font-size: 12px; padding: 4px 10px; border-radius: 999px;",
    "  border: 1px solid color-mix(in srgb, currentColor 25%, transparent); background: transparent; cursor: pointer; opacity: .85; }",
    "#darli-lang:hover { opacity: 1; }"
  ].join("\n");

  function ensureStyle() {
    if (document.getElementById("darli-fa-css")) return;
    var s = document.createElement("style");
    s.id = "darli-fa-css";
    s.textContent = CSS;
    document.head.appendChild(s);
  }

  function restoreAll() {
    document.documentElement.removeAttribute("dir");
    if (observer) { observer.disconnect(); observer = null; }
    var walk = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    var n;
    while ((n = walk.nextNode())) {
      if (originals.has(n)) n.nodeValue = originals.get(n);
    }
  }

  function applyFa() {
    ensureStyle();
    document.documentElement.setAttribute("dir", "rtl");
    document.documentElement.setAttribute("lang", "fa");
    translateNode(document.body);
    if (!observer && window.MutationObserver) {
      observer = new MutationObserver(function (list) {
        // coalesce: the renderer rewrites whole table bodies in tight loops
        clearTimeout(timer);
        timer = setTimeout(function () { flush(list); }, 30);
      });
      observer.observe(document.body, {
        childList: true, subtree: true, characterData: true,
        attributes: true, attributeFilter: ATTRS
      });
    }
  }

  function toggleButton() {
    var nav = document.getElementById("nav");
    if (!nav || document.getElementById("darli-lang")) return;
    var b = document.createElement("button");
    b.id = "darli-lang";
    b.type = "button";
    b.textContent = localStorage.getItem(STORE) === "zh" ? "فارسی" : "中文";
    b.addEventListener("click", function () {
      var next = current() === "fa" ? "zh" : "fa";
      localStorage.setItem(STORE, next);
      window.location.reload();
    });
    nav.appendChild(b);
  }

  function current() { return localStorage.getItem(STORE) || "fa"; }

  function set(lang) {
    localStorage.setItem(STORE, lang === "zh" ? "zh" : "fa");
    window.location.reload();
  }

  function boot() {
    if (current() === "fa") applyFa(); else restoreAll();
    toggleButton();
  }

  window.DarliFa = { set: set, get: current, dict: FA, apply: applyFa, restore: restoreAll };

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", boot);
  else boot();
})();
