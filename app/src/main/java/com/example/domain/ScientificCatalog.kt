package com.example.domain

import com.example.data.model.ScientificMethodInfo

object ScientificCatalog {

    val methods: List<ScientificMethodInfo> = listOf(
        ScientificMethodInfo(
            titleFa = "Google Earth + GPS Visualizer + Surfer (با داده DEM)",
            categoryFa = "روش یادداشت شما (توپوگرافی سطحی)",
            validityLevel = "فقط سطحی · برای زیرسطح نامعتبر",
            isValidForSubsurfaceVoid = false,
            isValidForMetal = false,
            isSupportedInApp = true,
            summaryFa = "دریافت نقاط ارتفاعی از ماهواره (SRTM/Copernicus) و درون‌یابی در Surfer/Voxler تنها سطح رویی زمین را مدل می‌کند. برای کشف فرم‌های سطحی، تپه‌ها، بسترهای قدیمی و برنامه‌ریزی میدانی مفید است.",
            limitationFa = "تفکیک ۳۰ متری DEM نمی‌تواند اتاقک یا فلز مدفون را ببیند؛ نسبت دادن «رنگ قرمز/آبی» به حفره یا فلز یک خطای رایج غیرعلمی است."
        ),
        ScientificMethodInfo(
            titleFa = "مدل ناهمواری محلی (LRM — روش هسه ۲۰۱۰) و TPI",
            categoryFa = "سنجش‌ازدور باستانی",
            validityLevel = "معتبر برای ناهنجاری سطحی",
            isValidForSubsurfaceVoid = false,
            isValidForMetal = false,
            isSupportedInApp = true,
            summaryFa = "فیلتر علمی حذف شیب منطقه‌ای که برآمدگی‌های ریز (گورپشته، دیواره مدفون) و فرونشست‌های سطحی (خندق، چاله ریزش سقف دالان) را به‌صورت مستقل از زاویه نور نمایان می‌کند.",
            limitationFa = "روی داده‌های با تفکیک بسیار بالا (LiDAR زیر ۱ متر) فوق‌العاده دقیق است؛ روی DEM ماهواره‌ای فقط عوارض بزرگ‌تر از چند ده متر قابل ردیابی‌اند."
        ),
        ScientificMethodInfo(
            titleFa = "مقاومت ویژه الکتریکی (ERT)",
            categoryFa = "ژئوفیزیک میدانی (استاندارد باستان‌شناسی)",
            validityLevel = "بسیار معتبر · نیازمند دستگاه میدانی",
            isValidForSubsurfaceVoid = true,
            isValidForMetal = false,
            isSupportedInApp = true,
            summaryFa = "با تزریق جریان ضعیف و اندازه‌گیری مقاومت لایه‌ها، حفره‌های پُر از هوا (مقاومت بسیار بالا) و رطوبت/رس یا دیواره‌های سنگی را تا عمق چند ده متر تفکیک می‌کند.",
            limitationFa = "خروجی CSV/XYZ این دستگاه‌ها را می‌توانید مستقیم وارد این اپلیکیشن کنید تا برش ۲بعدی و ۳بعدی واقعی بگیرید."
        ),
        ScientificMethodInfo(
            titleFa = "رادار نفوذکننده در زمین (GPR)",
            categoryFa = "ژئوفیزیک میدانی",
            validityLevel = "بسیار معتبر برای حفره و سازه کم‌عمق",
            isValidForSubsurfaceVoid = true,
            isValidForMetal = true,
            isSupportedInApp = true,
            summaryFa = "امواج الکترومغناطیسی با فرکانس بالا بازتاب سقف حفره‌ها، تونل‌ها و اهداف فلزی نزدیک سطح را با دقت سانتی‌متری ثبت می‌کنند.",
            limitationFa = "در خاک‌های رُسی و شورِ مرطوب عمق نفوذ به‌شدت کاهش می‌یابد و باید مستقیماً در محل برداشت شود."
        ),
        ScientificMethodInfo(
            titleFa = "مغناطیس‌سنجی دقیق (Magnetometry)",
            categoryFa = "ژئوفیزیک میدانی",
            validityLevel = "معتبر برای کوره‌ها و فلزات فرومغناطیس",
            isValidForSubsurfaceVoid = false,
            isValidForMetal = true,
            isSupportedInApp = true,
            summaryFa = "تغییرات بسیار ریز میدان مغناطیسی زمین (نانوتسلا) را برای کشف کوره‌های سفال‌گری، دیوارهای آجری پخته و اشیای آهنی می‌سنجد.",
            limitationFa = "فلزات غیرآهنی (مثل طلا و مس) واکنش مغناطیسی مستقیم ایجاد نمی‌کنند. خروجی‌های nT را می‌توانید به‌صورت CSV وارد اپ کنید."
        ),
        ScientificMethodInfo(
            titleFa = "میکروگرانش‌سنجی (Microgravity)",
            categoryFa = "ژئوفیزیک مهندسی و باستان‌شناسی",
            validityLevel = "معتبرترین روش برای حفره عمیق",
            isValidForSubsurfaceVoid = true,
            isValidForMetal = false,
            isSupportedInApp = true,
            summaryFa = "کاهش بسیار اندک جرم و شتاب گرانش بالای حفره‌ها، قنات‌ها و اتاقک‌های بزرگ زیرزمینی را به‌دقت تشخیص می‌دهد.",
            limitationFa = "به‌دلیل هزینه و حساسیت بالا در پروژه‌های تخصصی میراث فرهنگی با برداشت شبکه‌ای دقیق انجام می‌شود."
        ),
        ScientificMethodInfo(
            titleFa = "رادار دهانه ترکیبی (Sentinel-1 InSAR)",
            categoryFa = "سنجش‌ازدور ماهواره‌ای پیشرفته",
            validityLevel = "معتبر برای فرونشست منطقه‌ای",
            isValidForSubsurfaceVoid = false,
            isValidForMetal = false,
            isSupportedInApp = true,
            summaryFa = "با مقایسه تصاویر راداری ماهواره در زمان‌های مختلف، تغییرات و فرونشست‌های میلی‌متری سطح زمین بالای تونل‌های بزرگ یا آبخوان‌ها را پایش می‌کند.",
            limitationFa = "با اتصال به سرور پردازش خارجی (فایل GeoTIFF/COG نشست زمین) در تنظیمات اپلیکیشن دریافت می‌شود و مستقیم فلز یا حفره کوچک زیرسطحی را نمی‌بیند."
        )
    )
}
