# PROJECT_CONTEXT.md — إدارة منظومة المياه

## 1. هوية المشروع
- **الاسم الرسمي:** إدارة منظومة المياه
- **نوع النظام:** نظام متكامل لإدارة مؤسسات وآبار المياه وعمليات الضخ والتسليم والفوترة والتحصيل والحسابات والموظفين والتقارير
- **المنصة:** Android Native (Kotlin + Jetpack Compose + Material Design 3)
- **نمط التشغيل:** Offline-First (Room / SQLite أساس تشغيلي + مزامنة سحابية عبر Firebase)
- **اللغة الأساسية:** العربية مع دعم RTL الكامل (`android:supportsRtl="true"` + `LayoutDirection.Rtl`)
- **هوية التصميم:** أسود وذهبي بطابع احترافي مع خط `Cairo` ومضاعف حجم الخط والوضع الداكن/الفاتح القابل للتخصيص
- **الحزمة المعتمدة (`applicationId`):** `com.aistudio.watermanager.wmhqvr`
- **Namespace الحالي:** `com.example` (محفوظ لتوافق هيكل `R` في بيئة البناء)
- **Firebase Project ID المعتمد:** `gen-lang-client-0724385355`
- **Firestore Database ID:** `ai-studio-android-c35762bf-210d-4060-b0e4-729c85d657eb`
- **الحساب المخوّل لمساحة المطور:** `mjdnaqda@gmail.com`

## 2. البنية المكتملة (المراحل 0 حتى 11)
1. **الهوية البصرية والأيقونة والخطوط:**
   - أيقونة تكيفية مخصصة (`ic_launcher`, `ic_launcher_round`, `water_emblem_icon.png`) بالأسود والذهبي.
   - ثيم الأسود والذهبي (`Color.kt`, `Theme.kt`, `Type.kt`) مع دعم التبديل الداكن/الفاتح، مضاعف الخط (`fontScaleMultiplier`)، وخط `Cairo` المدمج محليًا في `res/font/cairo.ttf`.
2. **الأمان والمصادقة (`security/`, `domain/security/`, `ui/auth/`):**
   - `PasswordHasher`: تجزئة كلمات المرور بـ `PBKDF2WithHmacSHA256` مع Salt عشوائي ومقارنة ثابتة الزمن.
   - `KeystoreVault`: تشفير محلي عبر Android Keystore `AES/GCM/NoPadding` مع مسار احتياطي متوافق مع JVM عند غياب Keystore الحقيقي.
   - `BiometricHelper`: ربط `android.hardware.biometrics.BiometricPrompt` (API 28+).
   - `AuthAndInvitationRepository`: دعوات أحادية الاستخدام مقيدة برقم الهاتف والمؤسسة والدور، تفعيل أول بدون SMS، تحقق الجهاز الموثوق مقابل OTP عابر للأجهزة الجديدة، استعادة الحساب مع الحفاظ على `uid` و`tenantId`، تغيير رقم الهاتف، وحماية `unlockDeveloperWorkspace` لحساب `mjdnaqda@gmail.com` عبر Google Sign-In (`CredentialManager` + `GetSignInWithGoogleOption`).
3. **قاعدة البيانات المحلية (`data/local/` - Room v2 — 29 كيانًا و12 DAO):**
   - الكيانات: `Tenant`, `User`, `UserSession`, `TrustedDevice`, `Invitation`, `Well`, `LookupOption`, `WellPricing`, `Beneficiary`, `Operation`, `Delivery`, `Voucher`, `VoucherItem`, `Payment`, `Settlement`, `Cashbox`, `CashboxTransaction`, `Expense`, `Fuel`, `Inventory`, `Maintenance`, `EmployeeTask`, `Notification`, `Attachment`, `AuditLog`, `SyncOutbox`, `SyncState`, `BackupMetadata`, `AppSettings`.
   - `DatabaseMigrations.MIGRATION_1_2`: ترحيل صريح يحفظ سجلات v1 (`tenants`, `users`, `wells`, `audit_logs`, `sync_outbox`) دون `fallbackToDestructiveMigration`.
4. **محرك الحسابات والمستودعات المترابطة (`domain/calculation/`, `data/repository/`):**
   - `WaterCalculationEngine` باستخدام `BigDecimal` لدقة حساب وحدات الوقت والكمية والمختلط.
    - `TenantRepository`, `WellRepository`, `UserRepository`, `AuditRepository`, `WellConfigAndOperationsRepository`, `VoucherRepository`, `FinanceRepository`, `OperationsSupportAndReportsRepository`.
    - معاملات ذرية (`withTransaction`) تمنع تخطي المتبقي عند التحصيل، وتدعم عكس المدفوعات مع القيد العكسي (`REVERSAL`)، وتفرض سبب التسوية وإلغاء السندات وتغيير حالة الصناديق والمؤسسات والآبار، وتمنع جمع العملات المختلفة مباشرة (`YER`, `SAR`, `USD`)، وتفرض سعر صرف صريحًا عند التحويل بين صناديق بعملات مختلفة، وتمنع صرف الوقود للآبار الشمسية الخالصة.
    - تدعم التحديث الكامل للآبار (`updateWellDetails`) والمستفيدين (`updateBeneficiary`) والموظفين (`updateEmployee`) مع فحص عزل المؤسسة ومنع ترقية المطور.
5. **الخدمات الأصلية والطباعة والنسخ الاحتياطي والمزامنة (`printing/`, `backup/`, `sync/`):**
   - `VoucherPdfAndPrinterManager`: توليد PDF احترافي للسندات والتقارير المالية الشاملة بـ `PdfDocument` + `StaticLayout` RTL (مع مسار احتياطي محمول عند التشغيل في JVM الاختباري)، مشاركة عبر `FileProvider`، طباعة نظامية عبر `PrintManager`، وطباعة حرارية/بلوتوث SPP RFCOMM ESC/POS.
   - `BackupRestoreManager`: تصدير/استعادة ZIP (بما في ذلك اختيار ملف ZIP خارجي عبر `OpenDocument`) مع فحص SHA-256 ورفض الاستعادة عبر مؤسسة أخرى (`TenantIsolationException`).
   - `ConnectivityAndSyncManager` + `CloudTenantSyncRepository`: فحص الاتصال عبر `ConnectivityManager` وتهيئة كسولة آمنة لـ Firebase Firestore/Auth مع مزامنة `tenants`, `wells`, `beneficiaries`, `vouchers`, `payments`, `expenses` إلى Firestore.
6. **واجهات Jetpack Compose والتنقل (`ui/screens/`, `viewmodel/WaterAppViewModel.kt`, `MainActivity.kt`):**
   - واجهات معيارية مقسمة: `AuthScreens.kt`, `MainShellAndDashboard.kt`, `TenantsAndWellsScreens.kt`, `OperationsAndVouchersScreens.kt`, `VoucherDetailAndBuilder.kt`, `FinanceScreens.kt`, `StaffReportsSettingsScreens.kt`, `ReportsSettingsDeveloperScreens.kt`.
   - قائمة جانبية رئيسية واحدة (`ModalNavigationDrawer(gesturesEnabled = false)`) تفتح بالزر وتعرض الأقسام المصرح بها لكل دور، مع `BackHandler`، وحارس البصمة `runWithSensitiveOpGuard` على العمليات الحساسة (التسوية، الإلغاء، عكس الدفع، التحويل، استعادة النسخ)، واختيار الصور عبر `PickVisualMedia` دون أذونات تخزين واسعة.

## 3. نقاط التحقق المطلوبة على جهاز حقيقي / المحاكي التفاعلي
1. تجربة نافذة `BiometricPrompt` الفعلية وقارئ البصمة على جهاز حقيقي.
2. تجربة الطباعة الحرارية المباشرة عبر طابعة بلوتوث SPP مقترنة فعليًا (مع إذن `BLUETOOTH_CONNECT`).
3. تجربة تسجيل دخول Google Sign-In التفاعلي لحساب `mjdnaqda@gmail.com` ورفع المزامنة إلى المشروع السحابي الحي `gen-lang-client-0724385355`.
4. تجربة العرض RTL، لوحة المفاتيح العربية، ومشاركة PDF عبر `FileProvider` على شاشات متعددة الأحجام.
