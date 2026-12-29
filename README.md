# زمین‌نگار میراث (ZeminNegar)

مخزن یکپارچه (Monorepo) شامل اپلیکیشن اندروید (`Kotlin + Jetpack Compose`) برای غربالگری سطحی و بررسی میدانی و بک‌اند سبک پایتون (`FastAPI + Rasterio COG`) برای دریافت واقعی لایه‌های `Sentinel-2` و نشست زمین `InSAR`.

## ساختار مخزن (آماده GitHub و استقرار مستقیم)
- `app/` — سورس کامل اپلیکیشن اندروید (نقشه ماهواره‌ای، تحلیل ۲بعدی، بلوک ۳بعدی، کارت شواهد، دیتابیس آفلاین Room و کلاینت HTTPS سرور)
- `backend/` — سرویس پایتون `FastAPI` شامل `Dockerfile` بهینه‌شده برای رم زیر ۵۱۲ مگابایت، خواندن پنجره‌ای `Sentinel-2 L2A STAC`، خواندن اختیاری `InSAR COG`، دیتابیس `PostgreSQL/SQLite` و کش اختیاری `Firebase Storage`
- `render.yaml` — فایل Blueprint رسمی Render در ریشه مخزن (با تنظیم `rootDir: backend`)
- `.github/workflows/build-apk.yml` — وورک‌فلو خودکار GitHub Actions برای ساخت فایل نصبی `APK` و بررسی سینتکس بک‌اند

## دریافت فایل نصبی (`APK`) از GitHub Actions
با هر `push` روی شاخه `main`/`master` یا اجرای دستی از تب **Actions** در GitHub، وورک‌فلو **Build Android APK & Check Backend** اجرا می‌شود و فایل نصبی آماده را به‌صورت Artifact با نام `zeminegar-debug-apk` تولید می‌کند.

## اتصال مستقیم به Render از GitHub
1. این مخزن را روی GitHub قرار دهید.
2. در داشبورد [Render](https://dashboard.render.com) گزینه **New → Blueprint** را بزنید و همین مخزن GitHub را انتخاب کنید.
3. Render به‌صورت خودکار فایل `render.yaml` در ریشه را شناسایی کرده و سرویس `zeminegar-backend` و دیتابیس `zeminegar-db` (PostgreSQL) را می‌سازد.
4. از تب **Environment** مقدار `API_BEARER_TOKEN` را کپی کرده و همراه با آدرس `https://<service>.onrender.com` در بخش **تنظیمات سرور** اپلیکیشن اندروید وارد کنید.

### متغیرهای محیطی اختیاری
- `INSAR_VELOCITY_TIFF_URL`: آدرس مستقیم HTTPS یک فایل `Cloud-Optimized GeoTIFF` نشست ایران (مانند مجموعه داده Zenodo پژوهش `Haghighi & Motagh`)
- `FIREBASE_STORAGE_BUCKET` و `GOOGLE_APPLICATION_CREDENTIALS_JSON`: کش پایدار خروجی‌های رستر در `Firebase Cloud Storage` برای جبران دیسک موقت پلن رایگان Render

## اتصال یا انتقال به Altare (۴ گیگابایت رم / ۱۵ گیگابایت دیسک)
پوشه `backend/` دارای `Dockerfile` مستقل است؛ می‌توانید همان مخزن GitHub را با مسیر ساخت `backend/` و بدون تغییر کد روی Altare اجرا کنید (در صورت خالی بودن `DATABASE_URL`، دیتابیس به‌صورت خودکار روی `SQLite` پایدار ذخیره می‌شود).

## اتصال اپلیکیشن اندروید به بک‌اند Render

1. پس از استقرار Blueprint روی Render، از تب **Environment** مقدار `API_BEARER_TOKEN` را کپی کنید (اگر خالی است، Render آن را تولید می‌کند).
2. آدرس سرویس شما مانند `https://zeminegar-backend.onrender.com` خواهد بود.
3. در اپلیکیشن، تب **نقشه** را باز کنید و روی آیکون **تنظیمات سرور** (Server settings) بزنید.
4. آدرس سرور و توکن را وارد کرده و **بررسی اتصال** را بزنید (باید پیام «اتصال موفق» را ببینید).
5. روی **ذخیره** بزنید. از این پس پردازش ابری Sentinel-2/InSAR از طریق همین سرور انجام می‌شود.
6. نکته: پلن رایگان Render پس از ۱۵ دقیقه بی‌فعالیتی می‌خوابد؛ اولین درخواست ممکن است ~۵۰ ثانیه طول بکشد (اپلیکیشن این تأخیر را مدیریت می‌کند).

## ساخت و انتشار APK امضاشده (GitHub Actions)

برای انتشار APK با کلید امضای خودتان، این Secrets را در GitHub → Settings → Secrets and variables → Actions تعریف کنید:

- `KEYSTORE_BASE64`: محتوای base64 فایل `keystore/zeminegar-release.p12` (با `base64 -w 0`)
- `STORE_PASSWORD`: رمز keystore
- `KEY_ALIAS`: نام alias (پیش‌فرض `upload`)
- `KEY_PASSWORD`: رمز کلید

اگر این Secrets تنظیم نشده باشند، وورک‌فلو به‌طور خودکار APK نسخه debug می‌سازد.

## نکته امنیتی و علمی
- هیچ کلید API یا توکنی داخل کد قرار داده نشده است؛ فایل‌های `.env` و `*.db` در `.gitignore` مسدود شده‌اند.
- خروجی‌های ماهواره‌ای و `DEM` صرفاً «کاندید بررسی میدانی» هستند و ادعای کشف قطعی فلز یا حفره ندارند.
