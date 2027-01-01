<div dir="rtl">

# Mi5G Remote 0.5.0 — تقرير البناء الكامل (المحاولة 1)

التاريخ: الجمعة 1 يناير 2027 (بتوقيت مسقط) · الباني: مطوّر التطبيقات (راكازوا) بأمر صاحب الحساب

| البند | القيمة |
|---|---|
| الفرع المفحوص | `fix/remote-0.5.0-build-order` · رأس `6f309a3` |
| فوق | `feature/remote-0.5.0-atvtools-parity` · رأس `cae41bc` |
| الإصدار | versionName 0.5.0 · versionCode 6 · minSdk 28 · targetSdk 36 · compileSdk 37 |
| الأداة | Gradle 9.7.1 — `--no-daemon` · AGP 9.4.1 · Kotlin 2.4.21 · JDK 21 |
| تاريخ البناء | 1 يناير 2027 · 15:46 مسقط |

## 1) أخطاء البناء

| المرحلة | النتيجة |
|---|---|
| أول محاولة (قبل الإصلاح) | فشلت الترجمة: `ToolsScreens.kt:586` يستدعي `load()` المعرّفة بعده (612) داخل `FilesScreen` — خطأ ترتيب تصريح تافه |
| الإصلاح | **نقل تعريف `load()` قبل `uploadHereLauncher`** بلا أي تغيير منطقي — الكوميت `6f309a3` على فرع `fix/remote-0.5.0-build-order` (مطابق للشرط: الأخطاء التافهة أصلحها الباني) |
| `assembleDebug` بعد الإصلاح | **نجح** · `app-debug.apk` · 43,703,527 بايت · SHA-256 `b7d1e1f0e175c4e5aff853e7fbf22d352e5b8e9cbbd1a3a55c94e2c1a0f6ef9d` |

## 2) الاختبارات — `:app:testDebugUnitTest`

| البند | النتيجة |
|---|---|
| المجموع | **35 اختبارًا · 1 فاشل** (كان 32 اختبارًا · 1 فاشل قبل إضافة اختبارات اللقطات: 3 اختبارات لقطات **ناجحة**) |
| الفاشل | `TweaksLogicTest.briefComponentsParse` (سطر 46): `componentShort("com.example.launcher/.MainActivity")` يعيد `.MainActivity` والصحيح `MainActivity` — **خطأ منطق في `componentShort` لم يُصلح** (منطق/سلوك ⇒ إبلاغ فقط حسب التكليف) |
| الأثر المرئي للخلل | اللقطات تُظهره: أسماء الأصناف في صفوف اللانشر وشاشة التوقف تُعرض بنقطة بادئة (`HomeActivity.` / `BasicDreams.`) — انظر قائمة الفحص |

## 3) اللينت — `:app:lintDebug`

**69 خطأً · 52 تحذيرًا · 1 تلميح** — لم يُصلح منها شيء (شيفرة لا تخص الباني؛ التكليف: إبلاغ فقط):

| النوع | العدد | الموضع/الملاحظة |
|---|---|---|
| `LocalContextGetResourceValueCall` | 62 | `context.getString(...)` داخل Composable عبر `LocalContext.current` — في `MainActivity.kt` و`ToolsScreens.kt` و`TweaksScreens.kt` |
| `NewApi` | 5 | `BigInteger.TWO` في `AdbAuth.kt` و`Spake2.kt` (يتطلب API 33 وminSdk 28) |
| `ExperimentalAnnotationRetention` | 2 | `androidx.annotation.experimental` |

## 4) اللقطات — 36 صورة (هذا الفرع: `docs/screenshots/0.5.0/`)

محاكاة على JVM بلا جهاز ولا محاكي: Robolectric 4.17 + Compose UI Test، مع جلسة ADB اصطناعية تجيب أوامر القراءة فقط التي تقرأها الشاشات (فتُعرض حالات الشاشات الحقيقية)، وإطار المشغّل نفسه (شريط التنقل السفلي).
الثيم الداكن هو ثيم التطبيق الوحيد — استعملنا لوحة `darkColorScheme` الاحتياطية في `MainActivity` (ذهبي `0xD4A72C`) لأن Material You لا يتوفر في المحاكاة.

لكل شاشة أربع لقطات: `ar_100` و`ar_200` (عربي RTL) و`en_100` و`en_200` (إنجليزي) — أي 9 شاشات × 4 = 36:

| # | الشاشة | الاسم في الملفات |
|---|---|---|
| 1 | الأدوات (المعاد تنظيمها) | `1_tools` |
| 2 | الريموت (المصقول) | `2_remote` |
| 3 | اللانشر | `3_launcher` |
| 4 | شاشة التوقف | `4_screensaver` |
| 5 | DNS | `5_dns` |
| 6 | العمليات | `6_processes` |
| 7 | الملفات (المطوّرة) | `7_files` |
| 8 | حوار خيارات التثبيت | `8_install_dialog` |
| 9 | حوار خيارات التسجيل | `9_record_dialog` |

أداة اللقطات (اختبار Robolectric وحده، بلا تغيير شيفرة التطبيق):
`test/remote-0.5.0-screenshots` رأس `6f78601` = `app/src/test/.../ScreenshotTest.kt` + `app/build.gradle.kts` (تبعيات اختبار فقط + `ui-test-manifest` على debug). **فرع منفصل، غير مدمج.**

## 5) ما لم يُختبر / حدود المصداقية

- لا جهاز ولا تلفاز: كل شيء Robolectric؛ **لا فحص لمس أو Adb حقيقي أو RTL على شاشة**.
- «الزر بلا فعل» لا يمكن فحصه بهذه اللقطات (فحص الضغط مقتصر على فتح الحوارين والإغلاق بـBack).
- اللقطات من فرع فيه إصلاح ترتيب التصريح فقط (بلا أي تغيير سلوكي)، والـAPK أعلاه مبني من `6f309a3` نفسه.
- لم يُنشأ أي merge ولا tag ولا release ولا push على main.

</div>
