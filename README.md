# إدارة منظومة المياه (Water System Manager)

نظام أندرويد أصيل (**Android Native**) مبني بلغة **Kotlin** و**Jetpack Compose** وفق **Material Design 3** بنمط **Offline-First** (قاعدة بيانات محلية **Room / SQLite** مع مزامنة سحابية عبر **Firebase Firestore & Auth**) ويدعم اللغة العربية الكاملة (**RTL**) بهوية تصميم **أسود وذهبي**.

---

## المواصفات التقنية الأساسية

- **الحزمة (`applicationId`):** `com.aistudio.watermanager.wmhqvr`
- **الـ Namespace:** `com.example`
- **الحد الأدنى لنظام أندرويد (`minSdk`):** `24` — **الهدف (`targetSdk`):** `36`
- **قاعدة البيانات المحلية:** Room v2 (29 كيانًا، 12 DAO، وترحيل صريح `MIGRATION_1_2`)
- **المشروع السحابي (Firebase Project ID):** `gen-lang-client-0724385355`
- **قاعدة Firestore:** `ai-studio-android-c35762bf-210d-4060-b0e4-729c85d657eb`

---

## الوحدات والقدرات المكتملة

1. **العزل متعدد المؤسسات وصلاحيات الأدوار (Multi-Tenant & RBAC):**
   - عزل إلزامي عبر `TenantIsolationGuard` و`ActorContext` لأدوار: `DEVELOPER`، `MANAGER`، `ACCOUNTANT`، `WORKER`.
   - حماية مركز المطور والمؤسسات عبر مصادقة Google (`CredentialManager`) للحساب المخول.
2. **الأمان والمصادقة:**
   - دعوات أحادية الاستخدام مقيدة برقم الهاتف، وتفعيل أول **بدون SMS**، والتحقق من الجهاز الموثوق مقابل OTP للأجهزة الجديدة، واستعادة الحساب مع الحفاظ على `uid` والمؤسسة.
   - تجزئة كلمات المرور عبر `PBKDF2WithHmacSHA256`، وحفظ المفاتيح محليًا عبر `KeystoreVault`، وحارس البصمة الحيوية `BiometricPrompt` للعمليات المالية والحساسة.
3. **التشغيل والسندات والمحاسبة:**
   - إدارة الآبار (شمسية / ديزل / مختلطة — مع إخفاء حقول الوقود تلقائيًا للآبار الشمسية) وتسعير كل بئر ووحدة تاريخيًا.
   - محرك حساب دقيق بـ `BigDecimal` (`WaterCalculationEngine`) لطرق الاحتساب بالوقت والكمية والمختلط.
   - سندات التسليم المرتبطة بدورات الضخ، مع الاعتماد والتسويات المبررة والإلغاء وعكس المدفوعات ذريًا (`withTransaction`).
   - صناديق متعددة العملات (`YER` / `SAR` / `USD`) دون دمج بين العملات، مع التحويل بين الصناديق بسعر صرف صريح، والمصروفات، والوقود، والمخزون، والصيانة، والموظفين والمهام، والتقارير وسجل التدقيق.
4. **الطباعة والنسخ الاحتياطي والمزامنة:**
   - توليد وتصدير PDF للسندات والتقارير المالية، والمشاركة عبر `FileProvider`، والطباعة النظامية والحرارية عبر البلوتوث (`ESC/POS`).
   - تصدير واستعادة النسخ الاحتياطية بصيغة `ZIP` مع فحص بصمة `SHA-256` ومنع الاستعادة العابرة بين المؤسسات.

---

## هيكل المشروع

- `app/src/main/java/com/example/data/local/` — قاعدة بيانات Room والكيانات والـ DAOs والترحيل.
- `app/src/main/java/com/example/data/repository/` — المستودعات الذرية والتحقق من الصلاحيات والعزل.
- `app/src/main/java/com/example/data/remote/` — المزامنة السحابية مع Firestore.
- `app/src/main/java/com/example/domain/` — النماذج، محرك الحساب، وحارس العزل.
- `app/src/main/java/com/example/security/` — التشفير، تجزئة كلمات المرور، والبصمة الحيوية.
- `app/src/main/java/com/example/printing/` و`backup/` و`sync/` — خدمات PDF والطباعة والنسخ الاحتياطي والاتصال.
- `app/src/main/java/com/example/viewmodel/` — `WaterAppViewModel`.
- `app/src/main/java/com/example/ui/` — واجهات Jetpack Compose والثيم والمكونات.
- `.github/workflows/android-ci.yml` — مسار CI/CD تلقائي على GitHub Actions لتشغيل الاختبارات وبناء `app-debug.apk`.

---

## التشغيل والاختبار محليًا

```bash
# 1. إعداد ملف البيئة (اختياري)
cp .env.example .env

# 2. تشغيل اختبارات الوحدة وRobolectric وCompose UI
./gradlew :app:testDebugUnitTest

# 3. بناء ملف APK جاهز للتثبيت
./gradlew :app:assembleDebug
```

سيتم توليد ملف الـ APK في المسار:
`app/build/outputs/apk/debug/app-debug.apk`

> **ملاحظة:** على GitHub Actions يتم فك/توليد `debug.keystore` وتشغيل كافة الاختبارات وتصدير `app-debug.apk` تلقائيًا في تبويب **Actions -> Artifacts** عند كل عملية Push إلى الفرع الرئيسي.
