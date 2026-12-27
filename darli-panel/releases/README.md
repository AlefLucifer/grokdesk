# بسته‌های آمادهٔ دانلود

این پوشهخروجیِ قابل‌اجرای اپ کلاینت است — برخلاف بقیهٔ مخزن، **کامیت می‌شود** تا
کاربر بتواند بدون npm و بدون build دانلود کند:

| فایل | محتوا |
| --- | --- |
| `Darli-Client-<version>.tar.gz` | لینوکس/macOS — هسته + اپ + لانچر |
| `Darli-Client-<version>.zip` | همان بسته برای ویندوز |

بازسازی:

```sh
node scripts/make-client-bundle.mjs
cp build/bundles/Darli-Client-*.tar.gz build/bundles/Darli-Client-*.zip releases/
```

نکته: کلاینت فقط ماژول‌های داخلی Node را مصرف می‌کند، پس این بسته با Node ۲۰+
بدون نصب هیچ وابستگی اجرا می‌شود. پنل (workerd + KV + `cloudflare:sockets`)
قابل بسته‌بندیِ مستقل نیست؛ سورسش از همان مخزن دانلود و با `npm install` آماده می‌شود.
