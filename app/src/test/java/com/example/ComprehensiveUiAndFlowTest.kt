package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.backup.BackupRestoreManager
import com.example.data.local.WaterSystemDatabase
import com.example.data.remote.CloudTenantSyncRepository
import com.example.data.repository.AuditRepository
import com.example.data.repository.AuthAndInvitationRepository
import com.example.data.repository.CreateEmployeeRequest
import com.example.data.repository.CreateTenantRequest
import com.example.data.repository.CreateVoucherRequest
import com.example.data.repository.CreateWellRequest
import com.example.data.repository.FinanceRepository
import com.example.data.repository.OperationsSupportAndReportsRepository
import com.example.data.repository.RecordPaymentRequest
import com.example.data.repository.ReportFilter
import com.example.data.repository.TenantRepository
import com.example.data.repository.UserRepository
import com.example.data.repository.VoucherRepository
import com.example.data.repository.WellConfigAndOperationsRepository
import com.example.data.repository.WellRepository
import com.example.domain.calculation.VoucherLineInput
import com.example.domain.model.CalculationMethodType
import com.example.domain.model.CurrencyCode
import com.example.domain.model.RecordStatus
import com.example.domain.model.UserRole
import com.example.domain.model.WellOperatingType
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationException
import com.example.printing.VoucherPdfAndPrinterManager
import com.example.security.KeystoreVault
import com.example.sync.ConnectivityAndSyncManager
import com.example.ui.screens.AuthFlowHost
import com.example.ui.screens.DrawerContentSheet
import com.example.ui.screens.ExpensesAndFuelScreen
import com.example.ui.screens.OperationsAndPumpingScreen
import com.example.ui.screens.PaymentsCollectionScreen
import com.example.ui.screens.ReportsAndAuditScreen
import com.example.ui.screens.VouchersWorkspaceScreen
import com.example.ui.theme.WaterSystemTheme
import com.example.viewmodel.AuthScreenStage
import com.example.viewmodel.DrawerSection
import com.example.viewmodel.FullWorkspaceData
import com.example.viewmodel.WaterAppViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ComprehensiveUiAndFlowTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var ctx: Context
  private lateinit var db: WaterSystemDatabase
  private lateinit var vault: KeystoreVault
  private lateinit var authRepo: AuthAndInvitationRepository
  private lateinit var tenantRepo: TenantRepository
  private lateinit var wellRepo: WellRepository
  private lateinit var wellConfigRepo: WellConfigAndOperationsRepository
  private lateinit var userRepo: UserRepository
  private lateinit var voucherRepo: VoucherRepository
  private lateinit var financeRepo: FinanceRepository
  private lateinit var opsSupportRepo: OperationsSupportAndReportsRepository
  private lateinit var auditRepo: AuditRepository
  private lateinit var viewModel: WaterAppViewModel

  private val devActor = ActorContext("dev-owner", "", UserRole.DEVELOPER, "المطور")

  @Before
  fun setUp() {
    ctx = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(ctx, WaterSystemDatabase::class.java).allowMainThreadQueries().build()
    vault = KeystoreVault(ctx)
    vault.clearActiveSessionId()
    authRepo = AuthAndInvitationRepository(db, vault)
    tenantRepo = TenantRepository(db)
    wellRepo = WellRepository(db)
    wellConfigRepo = WellConfigAndOperationsRepository(db)
    userRepo = UserRepository(db)
    voucherRepo = VoucherRepository(db)
    financeRepo = FinanceRepository(db)
    opsSupportRepo = OperationsSupportAndReportsRepository(db, financeRepo)
    auditRepo = AuditRepository(db)
    val cloudSync = CloudTenantSyncRepository(ctx, db)
    viewModel =
      WaterAppViewModel(
        appContext = ctx,
        db = db,
        vault = vault,
        authRepo = authRepo,
        tenantRepo = tenantRepo,
        wellRepo = wellRepo,
        wellConfigRepo = wellConfigRepo,
        userRepo = userRepo,
        voucherRepo = voucherRepo,
        financeRepo = financeRepo,
        opsSupportRepo = opsSupportRepo,
        auditRepo = auditRepo,
        backupManager = BackupRestoreManager(ctx, db),
        syncManager = ConnectivityAndSyncManager(ctx, db, cloudSync),
        cloudSyncRepo = cloudSync,
      )
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `payment reversal cashbox status well beneficiary and employee edits enforce atomic rules and rbac`() = runTest {
    val tA = tenantRepo.createTenantWithManager(devActor, CreateTenantRequest("T-EDIT", "مؤسسة التميز", "سالم", "774000111"))
    val tB = tenantRepo.createTenantWithManager(devActor, CreateTenantRequest("T-OTH", "مؤسسة أخرى", "عمر", "774000222"))
    val mgr = ActorContext(tA.managerUser.uid, tA.tenant.id, UserRole.MANAGER, "سالم")
    authRepo.ensureTenantDefaultsSeeded(mgr.tenantId, mgr.userUid, "YER", System.currentTimeMillis())

    val well = wellRepo.createWell(mgr, CreateWellRequest(mgr.tenantId, "W-1", "بئر الشرق", operatingSystemType = WellOperatingType.DIESEL))
    val otherWell = wellRepo.createWell(ActorContext(tB.managerUser.uid, tB.tenant.id, UserRole.MANAGER, "عمر"), CreateWellRequest(tB.tenant.id, "W-B", "بئر ب"))
    val ben = wellConfigRepo.createBeneficiary(mgr, mgr.tenantId, "BN-1", "علي حسن", "774111222", wellId = well.id)
    val accountantUser = userRepo.createEmployee(mgr, CreateEmployeeRequest(mgr.tenantId, "محاسب 1", "774222333", UserRole.ACCOUNTANT))
    val accountant = ActorContext(accountantUser.uid, mgr.tenantId, UserRole.ACCOUNTANT, "محاسب 1")

    // Edit well details -> SOLAR & TIME
    val updatedWell =
      wellRepo.updateWellDetails(
        actor = mgr,
        targetTenantId = mgr.tenantId,
        wellId = well.id,
        name = "بئر الشرق الشمسي",
        location = "الوادي الشرقي",
        supervisorName = "سعيد",
        supervisorPhone = "774999888",
        operatingSystemType = WellOperatingType.SOLAR,
        calculationMethod = CalculationMethodType.TIME,
      )
    assertEquals("بئر الشرق الشمسي", updatedWell.name)
    assertEquals("SOLAR", updatedWell.operatingSystemType)

    // Edit beneficiary details
    val updatedBen =
      wellConfigRepo.updateBeneficiary(
        actor = mgr,
        tenantId = mgr.tenantId,
        beneficiaryId = ben.id,
        fullName = "علي حسن المحدث",
        phone = "774111999",
        address = "حي السلام",
        notes = "عميل منتظم",
        wellId = well.id,
        status = RecordStatus.ACTIVE,
      )
    assertEquals("علي حسن المحدث", updatedBen.fullName)

    // Edit employee + block cross-tenant well assignment & developer escalation
    try {
      userRepo.updateEmployee(mgr, mgr.tenantId, accountantUser.uid, "محاسب 1", UserRole.DEVELOPER, emptySet(), RecordStatus.ACTIVE)
      fail("Expected developer escalation rejection")
    } catch (_: TenantIsolationException) {
      // expected
    }
    try {
      userRepo.updateEmployee(mgr, mgr.tenantId, accountantUser.uid, "محاسب 1", UserRole.ACCOUNTANT, setOf(otherWell.id), RecordStatus.ACTIVE)
      fail("Expected cross-tenant well link rejection")
    } catch (_: TenantIsolationException) {
      // expected
    }
    val updatedEmp =
      userRepo.updateEmployee(mgr, mgr.tenantId, accountantUser.uid, "المحاسب المعتمد", UserRole.ACCOUNTANT, setOf(well.id), RecordStatus.ACTIVE)
    assertEquals("المحاسب المعتمد", updatedEmp.fullName)
    assertEquals(well.id, updatedEmp.assignedWellIdsCsv)

    // Issue voucher & record payment, then reverse payment
    val cashbox = financeRepo.observeCashboxes(mgr, mgr.tenantId).first().first()
    val unit = db.lookupAndPricingDao().getActiveLookupsByCategory(mgr.tenantId, "TIME_UNIT").first()
    val voucher =
      voucherRepo.createDeliveryAndVoucher(
        mgr,
        CreateVoucherRequest(
          tenantId = mgr.tenantId,
          wellId = well.id,
          beneficiaryId = ben.id,
          calculationMethodId = CalculationMethodType.TIME.name,
          items = listOf(VoucherLineInput("TIME", unit.id, unit.name, 5.0, 1.0, 1000.0, "YER")),
        ),
      ).voucher
    assertEquals(5000.0, voucher.total, 0.001)

    val payment = financeRepo.recordPayment(mgr, RecordPaymentRequest(mgr.tenantId, voucher.id, cashbox.id, 3000.0, "YER", referenceNumber = "REF-10"))
    assertEquals(3000.0, db.financeDao().getCashboxByIdAndTenant(cashbox.id, mgr.tenantId)!!.balance, 0.001)

    // Accountant cannot reverse payments (EDIT permission restricted to MANAGER/DEVELOPER)
    try {
      financeRepo.reversePayment(accountant, mgr.tenantId, payment.id, "خطأ إدخال")
      fail("Expected RBAC failure on accountant payment reversal")
    } catch (_: TenantIsolationException) {
      // expected
    }

    // Manager reverses payment atomically -> restores voucher UNPAID & deducts cashbox & records REVERSAL tx
    val reversed = financeRepo.reversePayment(mgr, mgr.tenantId, payment.id, "شيك مرتجع")
    assertTrue(reversed.isReversed)
    val postVoucher = db.voucherDao().getVoucherByIdAndTenant(voucher.id, mgr.tenantId)!!
    assertEquals("UNPAID", postVoucher.status)
    assertEquals(0.0, postVoucher.paidAmount, 0.001)
    assertEquals(5000.0, postVoucher.remainingAmount, 0.001)
    assertEquals(0.0, db.financeDao().getCashboxByIdAndTenant(cashbox.id, mgr.tenantId)!!.balance, 0.001)
    val txs = financeRepo.observeCashboxTransactions(mgr, mgr.tenantId).first()
    assertTrue(txs.any { it.transactionType == "REVERSAL" && it.referenceId == payment.id })

    // Double reversal blocked
    try {
      financeRepo.reversePayment(mgr, mgr.tenantId, payment.id, "محاولة مكررة")
      fail("Expected double reversal failure")
    } catch (_: IllegalStateException) {
      // expected
    }

    // Suspend cashbox blocks payment collection until reactivated
    financeRepo.changeCashboxStatus(mgr, mgr.tenantId, cashbox.id, RecordStatus.SUSPENDED, "جرد الصندوق")
    try {
      financeRepo.recordPayment(mgr, RecordPaymentRequest(mgr.tenantId, voucher.id, cashbox.id, 1000.0, "YER"))
      fail("Expected payment blocked for suspended cashbox")
    } catch (_: IllegalStateException) {
      // expected
    }
    financeRepo.changeCashboxStatus(mgr, mgr.tenantId, cashbox.id, RecordStatus.ACTIVE, "انتهاء الجرد")
    financeRepo.recordPayment(mgr, RecordPaymentRequest(mgr.tenantId, voucher.id, cashbox.id, 1000.0, "YER"))
    assertEquals(1000.0, db.financeDao().getCashboxByIdAndTenant(cashbox.id, mgr.tenantId)!!.balance, 0.001)

    // Report PDF generation produces valid PDF bytes
    val report = opsSupportRepo.buildComprehensiveReport(mgr, mgr.tenantId, ReportFilter(wellId = well.id))
    assertTrue(report.beneficiarySummaries.isNotEmpty())
    val reportPdf = VoucherPdfAndPrinterManager.generateReportPdf(ctx, report, tA.tenant.name, "بئر الشرق الشمسي")
    assertTrue(reportPdf.exists())
    assertTrue(reportPdf.length() > 150L)
  }

  @Test
  fun `auth flow ui navigates activation recovery and owner dialog without developer login chip`() {
    composeRule.setContent {
      WaterSystemTheme(darkTheme = true) {
        AuthFlowHost(
          viewModel = viewModel,
          stage = AuthScreenStage.LOGIN,
          isBusy = false,
          biometricPhone = null,
          pendingDevicePhone = "",
          otpResult = null,
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("login_phone_input").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("login_password_input").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("login_submit_button").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("goto_first_activation").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("goto_forgot_password").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("cloud_owner_access_button").performScrollTo().assertIsDisplayed()

    // Ensure no Developer role chip is exposed on the regular login form
    assertTrue(composeRule.onAllNodesWithText("دخول كمطور").fetchSemanticsNodes().isEmpty())

    // Cloud owner dialog reveals authorized owner guidance
    composeRule.onNodeWithTag("cloud_owner_access_button").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("تحقق حساب المالك السحابي").assertIsDisplayed()
  }

  @Test
  fun `drawer content enforces strict rbac items per role`() = runTest {
    val base = buildSampleWorkspace(UserRole.WORKER)

    composeRule.setContent {
      WaterSystemTheme {
        DrawerContentSheet(data = base, currentSection = DrawerSection.DASHBOARD, onSelectSection = {}, onLogout = {})
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("drawer_item_operations").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("drawer_item_vouchers").performScrollTo().assertIsDisplayed()
    assertFalse(DrawerSection.PAYMENTS.isVisibleFor(UserRole.WORKER))
    assertFalse(DrawerSection.FINANCE.isVisibleFor(UserRole.WORKER))
    assertFalse(DrawerSection.TENANTS.isVisibleFor(UserRole.WORKER))
    assertFalse(DrawerSection.DEVELOPER_CENTER.isVisibleFor(UserRole.WORKER))
    assertTrue(DrawerSection.REPORTS.isVisibleFor(UserRole.ACCOUNTANT))
    assertFalse(DrawerSection.OPERATIONS.isVisibleFor(UserRole.ACCOUNTANT))
    assertFalse(DrawerSection.TENANTS.isVisibleFor(UserRole.MANAGER))
    assertTrue(DrawerSection.DEVELOPER_CENTER.isVisibleFor(UserRole.DEVELOPER))
  }

  @Test
  fun `operations screen hides diesel fuel fields for solar wells and shows them for diesel wells`() = runTest {
    val t = tenantRepo.createTenantWithManager(devActor, CreateTenantRequest("T-SOL", "مؤسسة الشمس", "نبيل", "775000111"))
    val mgr = ActorContext(t.managerUser.uid, t.tenant.id, UserRole.MANAGER, "نبيل")
    authRepo.ensureTenantDefaultsSeeded(mgr.tenantId, mgr.userUid, "YER", System.currentTimeMillis())
    val solarWell = wellRepo.createWell(mgr, CreateWellRequest(mgr.tenantId, "WS-1", "بئر شمسية 1", operatingSystemType = WellOperatingType.SOLAR))
    val dieselWell = wellRepo.createWell(mgr, CreateWellRequest(mgr.tenantId, "WD-1", "بئر ديزل 1", operatingSystemType = WellOperatingType.DIESEL))

    val dataWithBoth = buildWorkspaceFromDb(mgr, listOf(solarWell, dieselWell))
    composeRule.setContent {
      WaterSystemTheme {
        OperationsAndPumpingScreen(data = dataWithBoth, viewModel = viewModel, isBusy = false, onOpenVouchers = {})
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("start_operation_button").performClick()
    composeRule.waitForIdle()
    // First active well is Solar -> badge displayed, fuel input hidden
    composeRule.onNodeWithText("بئر طاقة شمسية — تم إخفاء حقول الوقود تلقائيًا").assertIsDisplayed()
    assertTrue(composeRule.onAllNodesWithText("قراءة عداد الديزل قبل التشغيل (لتر)").fetchSemanticsNodes().isEmpty())

    // Switch to Diesel well -> fuel input appears
    composeRule.onNodeWithText("بئر ديزل 1").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("قراءة عداد الديزل قبل التشغيل (لتر)").assertIsDisplayed()
  }

  @Test
  fun `expenses fuel tab hides diesel purchase form when only solar wells exist`() = runTest {
    val t = tenantRepo.createTenantWithManager(devActor, CreateTenantRequest("T-SOL2", "مؤسسة شمس 2", "طارق", "775000222"))
    val mgr = ActorContext(t.managerUser.uid, t.tenant.id, UserRole.MANAGER, "طارق")
    authRepo.ensureTenantDefaultsSeeded(mgr.tenantId, mgr.userUid, "YER", System.currentTimeMillis())
    val solarWell = wellRepo.createWell(mgr, CreateWellRequest(mgr.tenantId, "WS-2", "بئر شمسية 2", operatingSystemType = WellOperatingType.SOLAR))
    val solarOnlyData = buildWorkspaceFromDb(mgr, listOf(solarWell))

    composeRule.setContent {
      WaterSystemTheme {
        ExpensesAndFuelScreen(data = solarOnlyData, viewModel = viewModel, onPickAttachmentFor = { _, _ -> }, isBusy = false)
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithText("الوقود والطاقة (0)").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("جميع الآبار تعمل بالطاقة الشمسية").assertIsDisplayed()
    assertTrue(composeRule.onAllNodesWithText("تسجيل توريد وقود لبئر ديزل/مختلط").fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun `reports screen renders multi currency metrics pdf export and beneficiary balances`() = runTest {
    val (_, workspace, _, report) = seedUiWorkflowFixture("T-REP", "776555111")

    composeRule.setContent {
      WaterSystemTheme {
        ReportsAndAuditScreen(data = workspace, report = report, viewModel = viewModel)
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithText("التقارير التفصيلية وسجل التدقيق").assertIsDisplayed()
    composeRule.onNodeWithText("مشاركة التقرير PDF").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("أرصدة المستفيدين في التقرير").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun `payments screen renders collectible voucher and manager payment reversal action`() = runTest {
    val (_, workspace, _, _) = seedUiWorkflowFixture("T-PAY", "776555222")

    composeRule.setContent {
      WaterSystemTheme {
        PaymentsCollectionScreen(data = workspace, viewModel = viewModel, isBusy = false)
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("record_payment_button").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("عكس الدفعة").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun `voucher detail pane opens cancellation dialog with mandatory audit reason`() = runTest {
    val (_, workspace, voucher, _) = seedUiWorkflowFixture("T-VCH", "776555333")

    composeRule.setContent {
      WaterSystemTheme {
        VouchersWorkspaceScreen(
          data = workspace,
          viewModel = viewModel,
          selectedVoucherId = voucher.id,
          bondedPrinters = emptyList(),
          onRequestBluetoothPermissionAndLoad = {},
          onPickAttachmentFor = { _, _ -> },
          isBusy = false,
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("voucher_detail_collect_button").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("cancel_voucher_button").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("إلغاء السند ${voucher.voucherNumber}").assertIsDisplayed()
    composeRule.onNodeWithText("سبب الإلغاء (إلزامي)").performTextInput("إلغاء اختباري")
    composeRule.waitForIdle()
  }

  private data class UiWorkflowFixture(
    val actor: ActorContext,
    val workspace: FullWorkspaceData,
    val voucher: com.example.data.local.entity.VoucherEntity,
    val report: com.example.data.repository.ComprehensiveReport,
  )

  private suspend fun seedUiWorkflowFixture(code: String, phone: String): UiWorkflowFixture {
    val t = tenantRepo.createTenantWithManager(devActor, CreateTenantRequest(code, "مؤسسة $code", "جمال", phone))
    val mgr = ActorContext(t.managerUser.uid, t.tenant.id, UserRole.MANAGER, "جمال")
    authRepo.ensureTenantDefaultsSeeded(mgr.tenantId, mgr.userUid, "YER", System.currentTimeMillis())
    val well = wellRepo.createWell(mgr, CreateWellRequest(mgr.tenantId, "WU-1", "بئر الواجهة", operatingSystemType = WellOperatingType.HYBRID, calculationMethod = CalculationMethodType.QUANTITY))
    val ben = wellConfigRepo.createBeneficiary(mgr, mgr.tenantId, "BN-UI", "حسين صالح", "776999000", wellId = well.id)
    val unit = db.lookupAndPricingDao().getActiveLookupsByCategory(mgr.tenantId, "QUANTITY_UNIT").first()
    wellConfigRepo.setWellPricing(mgr, mgr.tenantId, well.id, unit.id, CalculationMethodType.QUANTITY, 2500.0, CurrencyCode.YER)

    val voucher =
      voucherRepo.createDeliveryAndVoucher(
        mgr,
        CreateVoucherRequest(
          tenantId = mgr.tenantId,
          wellId = well.id,
          beneficiaryId = ben.id,
          calculationMethodId = CalculationMethodType.QUANTITY.name,
          items = listOf(VoucherLineInput("QUANTITY", unit.id, unit.name, 2.0, 1.0, 2500.0, "YER")),
        ),
      ).voucher
    val cashbox = financeRepo.observeCashboxes(mgr, mgr.tenantId).first().first()
    financeRepo.recordPayment(mgr, RecordPaymentRequest(mgr.tenantId, voucher.id, cashbox.id, 1500.0, "YER", referenceNumber = "PAY-UI-1"))

    val workspace = buildWorkspaceFromDb(mgr, listOf(well))
    val report = opsSupportRepo.buildComprehensiveReport(mgr, mgr.tenantId)
    return UiWorkflowFixture(mgr, workspace, voucher, report)
  }

  private suspend fun buildSampleWorkspace(role: UserRole): FullWorkspaceData {
    val t = tenantRepo.createTenantWithManager(devActor, CreateTenantRequest("T-RBAC", "مؤسسة الدور", "مدير", "773000111"))
    val actor = ActorContext("u-${role.name}", t.tenant.id, role, "مستخدم ${role.arabicLabel}")
    return buildWorkspaceFromDb(actor, emptyList())
  }

  private suspend fun buildWorkspaceFromDb(actor: ActorContext, wellsOverride: List<com.example.data.local.entity.WellEntity>): FullWorkspaceData {
    val tid = actor.tenantId
    val wells = if (wellsOverride.isNotEmpty()) wellsOverride else db.wellDao().observeWellsByTenant(tid).first()
    val canFin = actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.ACCOUNTANT)
    val canOps = actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.WORKER)
    val canMgr = actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER)
    return FullWorkspaceData(
      actor = actor,
      activeTenant = db.tenantDao().getTenantById(tid),
      allTenantsForDeveloper = db.tenantDao().observeAllTenants().first(),
      developerInvitations = emptyList(),
      wells = wells,
      lookups = wellConfigRepo.observeLookups(actor, tid).first(),
      pricings = db.lookupAndPricingDao().observeAllActivePricingsByTenant(tid).first(),
      beneficiaries = wellConfigRepo.observeBeneficiaries(actor, tid).first(),
      operations = if (canOps) wellConfigRepo.observeOperations(actor, tid).first() else emptyList(),
      deliveries = voucherRepo.observeDeliveries(actor, tid).first(),
      vouchers = voucherRepo.observeVouchers(actor, tid).first(),
      payments = if (canFin) financeRepo.observePayments(actor, tid).first() else emptyList(),
      cashboxes = if (canFin) financeRepo.observeCashboxes(actor, tid).first() else emptyList(),
      cashboxTransactions = if (canFin) financeRepo.observeCashboxTransactions(actor, tid).first() else emptyList(),
      expenses = if (canFin) financeRepo.observeExpenses(actor, tid).first() else emptyList(),
      fuelRecords = if (canFin) financeRepo.observeFuelRecords(actor, tid).first() else emptyList(),
      inventory = opsSupportRepo.observeInventory(actor, tid).first(),
      maintenance = opsSupportRepo.observeMaintenance(actor, tid).first(),
      tasks = opsSupportRepo.observeTasks(actor, tid).first(),
      employees = if (canMgr) userRepo.observeTenantUsers(actor, tid).first() else emptyList(),
      invitations = if (canMgr) authRepo.observeInvitationsForTenant(actor, tid).first() else emptyList(),
      notifications = opsSupportRepo.observeNotifications(actor, tid).first(),
      attachments = opsSupportRepo.observeAttachments(actor, tid).first(),
      auditLogs = if (canFin) auditRepo.observeAuditLogs(actor, tid).first() else emptyList(),
      outboxItems = auditRepo.observeOutbox(actor, tid).first(),
      syncState = null,
      backups = db.supportAndSystemDao().observeBackupsByTenant(tid).first(),
      trustedDevices = emptyList(),
      activeSessions = emptyList(),
      settings = opsSupportRepo.observeSettings(actor, tid).first(),
    )
  }
}
