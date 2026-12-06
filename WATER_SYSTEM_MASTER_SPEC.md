# WATER_SYSTEM_MASTER_SPEC.md — الوثيقة الرئيسية الشاملة لمشروع إدارة منظومة المياه

- **اسم المشروع الرسمي:** إدارة منظومة المياه
- **نوع النظام:** نظام متكامل لإدارة مؤسسات وآبار المياه وعمليات الضخ والتسليم والفوترة والتحصيل والحسابات والموظفين والتقارير
- **المنصة:** Android Native (Kotlin, Jetpack Compose, Material Design 3, Room/SQLite, Offline-First)
- **اللغة والاتجاه:** العربية مع دعم RTL الكامل
- **الهوية البصرية:** أسود وذهبي بطابع احترافي
- **الحزمة المعتمدة:** `com.aistudio.watermanager.wmhqvr`
- **Namespace:** `com.example` (محفوظ حسب قيود البناء لتوليد `R`؛ القرار موثق كبديل لـ `com.agon.app` لعدم كسر هيكل الحزمة الحالي)
- **Firebase Project ID المعتمد:** `gen-lang-client-0724385355`
- **الحساب المسؤول:** `mjdnaqda@gmail.com`

---

## ملخص المكونات الـ 20 في المرجع المعتمد
1. **الهدف العام:** منظومة مترابطة (المؤسسة ↔ البئر ↔ التشغيل/الضخ ↔ التسليم ↔ السند ↔ البنود ↔ الدفعة/التسوية ↔ الصندوق ↔ المصروفات ↔ التدقيق ↔ المزامنة).
2. **المعمارية:** طبقات واضحة (UI, ViewModel, Domain, Repository, Room, Cloud, RBAC, Sync, Backup/Restore, Audit) + Offline-First.
3. **سلامة البيانات:** لا حذف نهائي للسجلات المالية؛ أرشفة/تعطيل؛ ثبات السندات التاريخية (Snapshot)؛ UUID؛ Idempotency؛ Transactions؛ Migrations بلا `fallbackToDestructiveMigration`.
4. **عزل المؤسسات (Multi-Tenant):** `tenantId`، `managerUid`، `wellId`، `userUid`، `createdBy`، `updatedBy` مطبقة في DAO وRepository وRBAC وFirestore.
5. **الآبار والقوائم الديناميكية:** منظومات تشغيل مرنة (شمسية، ديزل، مختلطة، مخصصة)، طرق احتساب (وقت، كمية، مختلط)، وحدات وقت وكمية مخصصة، أسعار مستقلة لكل بئر.
6. **الأدوار والصلاحيات (RBAC):** Developer (محمي ولا يظهر في تسجيل الدخول العادي)، Manager، Accountant، Worker؛ تحقق برمجي في Repository.
7. **الدعوات والتفعيل والأمان:** دعوات أحادية الاستخدام مقيدة بالهاتف والمؤسسة والدور، تفعيل أول دون SMS، تسجيل دخول معتاد، استعادة الحساب، الأجهزة الموثوقة، الجلسات، Keystore وBiometricPrompt.
8. **الخريطة والواجهات:** قائمة جانبية رئيسية واحدة تفتح بالزر (لا بالسحب) وتعرض الأقسام المصرح بها فقط، وتشمل الشاشات الـ 31 المفصلة في الوثيقة.
9. **الكيانات الـ 29 في Room:** Tenant, User, UserSession, TrustedDevice, Invitation, Well, LookupOption, WellPricing, Beneficiary, Operation, Delivery, Voucher, VoucherItem, Payment, Settlement, Cashbox, CashboxTransaction, Expense, Fuel, Inventory, Maintenance, EmployeeTask, Notification, Attachment, AuditLog, SyncOutbox, SyncState, BackupMetadata, AppSettings.
10. **العمليات الذرية والعملات:** دعم YER وSAR وUSD دون جمع عملات مختلفة مباشرة، وتنفيذ الدفع/التسوية/الصرف/التحويل داخل Transaction واحدة.
11. **المزامنة والنسخ الاحتياطي والطباعة:** Outbox Sync، نسخ متسق (DB + مرفقات)، PDF للسند ومشاركته وطباعته، ومركز إدارة التطبيق والاستضافة للمطور.
12. **مراحل التنفيذ (0 إلى 11):** تم تنفيذ جميع المراحل (0 حتى 11) بالكامل وفق المرجع المعتمد، مع ترقية Room إلى v2 (29 كيانًا)، واستكمال الواجهات، والخدمات الأصلية، ونشر قواعد Firestore، واجتياز جميع الاختبارات الآلية.
