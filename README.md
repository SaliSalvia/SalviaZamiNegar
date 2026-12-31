# زمین‌نگار میراث (ZeminNegar)

پلتفرم پژوهشی یکپارچه (Monorepo) شامل اپلیکیشن اندروید (`Kotlin + Jetpack Compose`) برای تحلیل توپوگرافی و غربالگری میدانی و بک‌اند پایتون (`FastAPI + Rasterio COG`) برای پردازش لایه‌های `Sentinel-2 L2A` و نشست زمین `InSAR`.

## ویژگی‌های کلیدی
- **تحلیل توپوگرافی روی دستگاه:** فیلترهای `LRM`، `MSRM`، `TPI`، `SVF`، گشودگی مثبت/منفی، عمق گودی بسته (`Priority-Flood`)، تحلیل هم‌راستایی قنات‌ها با `PCA` و گزارش محدودیت‌ها.
- **ادغام شواهد:** تفکیک زمینه‌های طبیعی و مدرن از شواهد مرتبط با آثار ثبت‌شده؛ خروجی‌ها نامزد بررسی هستند، نه تأیید باستان‌شناختی.
- **Sentinel-2:** ترکیب میانه چند تصویر کم‌ابر `Sentinel-2 L2A` از STAC با کنترل کیفیت `SCL`.
- **InSAR:** خواندن پنجره‌ای GeoTIFF/COG و گزارش محدودیت پوشش و بازه زمانی منبع.
- **نقشه و خروجی پژوهشی:** `MapLibre 3D`، دیتابیس آفلاین `Room` و خروجی `GeoJSON / KML / CSV / Surfer GRD`.

## ساختار مخزن
- `app/` — سورس اپلیکیشن اندروید، تست‌های واحد و Robolectric، و قوانین `ProGuard`
- `backend/` — سرویس `FastAPI + Rasterio`، وابستگی‌ها، `Procfile` برای Altare App Hosting، و فایل‌های Docker برای محیط‌های دارای Docker واقعی
- `render.yaml` — Blueprint جایگزین Render
- `.github/workflows/` — تست‌ها و ساخت خودکار APK

## استقرار پیشنهادی روی Altare App Hosting

روش پیشنهادی، اتصال مستقیم مخزن GitHub به **App Hosting** است. این مسیر به Sandbox، Docker-in-Docker یا تونل Cloudflare نیاز ندارد و می‌تواند پس از اتصال، هر Push به شاخه متصل‌شده را خودکار Deploy کند.

1. در [کنسول Altare](https://console.altare.gg)، وارد **Apps → Create app → GitHub repository** شوید و دسترسی Altare GitHub App را به مخزن `SaliSalvia/SalviaZamiNegar` بدهید.
2. مخزن و شاخه `main` را انتخاب کنید و **Root directory** را دقیقاً `backend` بگذارید.
3. Runtime را روی **Python 3.11** تنظیم کنید. این انتخاب با نسخه‌های Pin‌شده فعلی، به‌ویژه `numpy==1.26.4` و `rasterio==1.4.3`، هماهنگ است.
4. دستور نصب را `pip install -r requirements.txt` و دستور شروع را از `Procfile` بخوانید؛ اگر پنل آن را خودکار تشخیص نداد، این دستور را وارد کنید:
   ```bash
   uvicorn app.main:app --host 0.0.0.0 --port $PORT --workers 1
   ```
5. در تنظیمات Health check مسیر `/health` را ثبت کنید. Altare متغیر `PORT` را فراهم می‌کند و برنامه باید روی `0.0.0.0` گوش دهد.
6. برای نگهداری ماندگار داده‌ها، یک PostgreSQL از **Storage → Postgres** بسازید و از بخش **Connect to an app** آن را به همین اپ متصل کنید. Altare متغیر `DATABASE_URL` را تزریق می‌کند؛ سرویس در شروع، جدول‌های موردنیاز را ایجاد می‌کند. در پلن Always Free از کوچک‌ترین اندازه مجاز استفاده کنید.
7. متغیر `API_BEARER_TOKEN` را در بخش Variables/Secrets اپ تنظیم کنید. مقدار تصادفی قوی بسازید و آن را فقط در Altare و اپلیکیشن اندروید نگه دارید؛ هرگز در Git ذخیره نکنید.
8. برای شروع، تنظیمات پیش‌فرض بک‌اند مناسب پروفایل ۴ GiB هستند. در صورت نیاز می‌توانید `S2_GRID_SIZE=96`، `INSAR_GRID_SIZE=64`، `GDAL_CACHEMAX=512` و `MAX_AOI_WIDTH_METERS=10000` را صریحاً در Variables ثبت کنید.
9. اپ را بسازید و منتظر موفقیت نخستین Deploy بمانید. آدرس HTTPS اختصاصی در پنل نمایش داده می‌شود. در Deployments، گزینه **Deploy automatically** را نگه دارید تا Pushهای بعدی به `main` خودکار منتشر شوند.

### اتصال اپلیکیشن اندروید

پس از Deploy، مقدار HTTPS و همان `API_BEARER_TOKEN` را به لینک اتصال زیر تبدیل کنید؛ سپس آن را در اپ اندروید، **تنظیمات سرور → جای‌گذاری سریع لینک اتصال سرور** جای‌گذاری کنید:

```text
zeminegar://connect?url=<URL-ENCODED-HTTPS-URL>&token=<URL-ENCODED-API-TOKEN>
```

برای ساخت لینک در Termux، این دستور URL و توکن را تعاملی می‌گیرد و توکن را هنگام ورود روی صفحه نشان نمی‌دهد:

```bash
python -c 'from urllib.parse import quote; import getpass; u=input("HTTPS base URL: ").strip().rstrip("/"); t=getpass.getpass("API_BEARER_TOKEN: ").strip(); print("zeminegar://connect?url="+quote(u,safe="")+"&token="+quote(t,safe=""))'
```

برای آزمون عمومی سلامت سرور:
```bash
curl -fsS https://YOUR-APP.go.altare.global/health
```

**نکته مهم:** در Altare Sandbox اجرای Docker و Docker Compose پشتیبانی نمی‌شود. بنابراین `backend/deploy-altare.sh` و `docker-compose.altare.yml` را داخل Sandbox اجرا نکنید. آن فایل‌ها فقط برای یک Linux VM/host واقعی با Docker daemon قابل استفاده‌اند؛ برای پلن رایگان Altare از App Hosting بالا استفاده کنید.

## استقرار جایگزین روی Render
1. مخزن GitHub را در [Render](https://dashboard.render.com) از مسیر **New → Blueprint** متصل کنید؛ `render.yaml` به‌صورت خودکار شناسایی می‌شود.
2. مقدار تولیدشده `API_BEARER_TOKEN` و آدرس سرویس را در تنظیمات سرور اپلیکیشن وارد کنید.

## ساخت APK با GitHub Actions
با هر `push` روی `main`/ `master` یا اجرای دستی Workflow، تست‌های اندروید و بک‌اند اجرا و APK ساخته می‌شود. برای Release امضاشده، Secrets زیر را در `Settings → Secrets and variables → Actions` تعریف کنید:
- `KEYSTORE_BASE64`
- `STORE_PASSWORD`
- `KEY_ALIAS` (پیش‌فرض `upload`)
- `KEY_PASSWORD`

در صورت تنظیم نشدن این Secrets، نسخه `debug` ساخته می‌شود.

## امنیت و محدودیت علمی
- هیچ رمز، توکن یا کلید خصوصی نباید داخل مخزن ذخیره شود.
- فایل‌های `.env`، دیتابیس‌ها و پوشه پشتیبان نباید Commit شوند.
- خروجی‌های ماهواره‌ای و DEM فقط «نامزد بررسی» هستند و جایگزین برداشت ژئوفیزیک (`ERT/GPR`) یا پیمایش باستان‌شناسی نیستند.
