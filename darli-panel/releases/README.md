# بسته‌های آمادهٔ دانلود

این پوشهخروجیِ قابل‌اجرای اپ کلاینت است — برخلاف بقیهٔ مخزن، **کامیت می‌شود** تا
کاربر بتواند بدون npm و بدون build دانلود کند:

| فایل | محتوا |
| --- | --- |
| `Darli-Client-<version>.tar.gz` | لینوکس/macOS — هسته + اپ + لانچر |
| `Darli-Client-<version>.zip` | همان بسته برای ویندوز |
| APK اندروید (در ریلیز گیت‌هاب) | کلاینت و پنل روی گوشی — از `../darli-mobile` ساخته می‌شود |

## موبایل (اندروید)

لینک مستقیم همان ریلیزی که اکشن‌ها می‌سازند (`workflow: Darli APK`، تگ `darli-v*`):

```text
https://github.com/AlefLucifer/grokdesk/releases/download/darli-v1.1.0/Darli-Client-v1.1.0.apk
https://github.com/AlefLucifer/grokdesk/releases/download/darli-v1.1.0/Darli-Panel-v1.1.0.apk
```

اپ‌ها پوستهٔ WebView هستند: روی گوشی اجرا نمی‌شوند، به پنلی که روی یک رایانه/سرور
بالا است وصل می‌شوند (پنل `:8787`، کلاینت `:8792`). ساخت و جزئیات: `../darli-mobile/README.md`.

بازسازی:

```sh
node scripts/make-client-bundle.mjs
cp build/bundles/Darli-Client-*.tar.gz build/bundles/Darli-Client-*.zip releases/
```

نکته: کلاینت فقط ماژول‌های داخلی Node را مصرف می‌کند، پس این بسته با Node ۲۰+
بدون نصب هیچ وابستگی اجرا می‌شود. پنل (workerd + KV + `cloudflare:sockets`)
قابل بسته‌بندیِ مستقل نیست؛ سورسش از همان مخزن دانلود و با `npm install` آماده می‌شود.
