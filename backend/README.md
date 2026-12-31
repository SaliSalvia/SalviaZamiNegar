# بک‌اند پردازش ماهواره‌ای «زمین‌نگار میراث»

سرویس `FastAPI + Rasterio` برای پردازش پنجره‌ای داده‌های `COG`، ترکیب چند تصویر کم‌ابر `Sentinel-2 L2A` و خواندن محصول `InSAR`.

## استقرار پیشنهادی روی Altare

برای پلن Always Free از **Altare App Hosting متصل به GitHub** استفاده کنید؛ اجرای Docker داخل Sandbox پشتیبانی نمی‌شود.

مقادیر ساخت اپ:
- Repository: `SaliSalvia/SalviaZamiNegar`
- Branch: `main`
- Root directory: `backend`
- Runtime: `Python 3.11`
- Install command: `pip install -r requirements.txt`
- Start command: از `Procfile` یا در صورت نیاز:
  `uvicorn app.main:app --host 0.0.0.0 --port $PORT --workers 1`
- Health check: `/health`

### متغیرهای ضروری
1. یک مقدار تصادفی قوی برای `API_BEARER_TOKEN` در App → Deployments → Settings → Variables/Secrets بسازید.
2. از Storage → Postgres یک دیتابیس کوچک بسازید و آن را از بخش Connect to an app به این اپ متصل کنید. Altare متغیر `DATABASE_URL` را خودکار اضافه می‌کند.
3. متغیرهای اختیاری پردازش را فقط وقتی لازم است تغییر دهید؛ مقادیر پیش‌فرض در `app/config.py` تعریف شده‌اند. برای پروفایل ۴ GiB می‌توان `S2_GRID_SIZE=96`، `INSAR_GRID_SIZE=64`، `GDAL_CACHEMAX=512` و `MAX_AOI_WIDTH_METERS=10000` را ثبت کرد.

پس از Deploy، `https://<app-name>.go.altare.global/health` را آزمایش کنید. سپس آدرس HTTPS و توکن را با قالب زیر به لینک اتصال اپ اندروید تبدیل کنید:

```text
zeminegar://connect?url=<URL-ENCODED-HTTPS-URL>&token=<URL-ENCODED-API-TOKEN>
```

برای Deployهای بعدی، سیاست Deploy خودکار شاخه `main` را فعال نگه دارید.

## اجرای Docker در محیط‌های سازگار

`Dockerfile`، `docker-compose.altare.yml` و `deploy-altare.sh` برای Linux host یا VM واقعی با Docker daemon هستند. **این اسکریپت‌ها را در Altare Sandbox اجرا نکنید**؛ Sandbox از Docker و Docker Compose پشتیبانی نمی‌کند.

## نگهداری و پشتیبان‌گیری
- پشتیبان‌گیری PostgreSQL از تب Backups دیتابیس در Altare انجام می‌شود.
- لاگ‌ها و وضعیت Deploy از کنسول App Hosting قابل مشاهده‌اند.
- قبل از تغییرات مهم، یک Backup فوری از دیتابیس ایجاد کنید.
