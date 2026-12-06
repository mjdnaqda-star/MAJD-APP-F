package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.WaterSystemDatabase
import com.example.data.repository.AuthAndInvitationRepository
import com.example.data.repository.CreateTenantRequest
import com.example.data.repository.CreateVoucherRequest
import com.example.data.repository.CreateWellRequest
import com.example.data.repository.FinanceRepository
import com.example.data.repository.OperationsSupportAndReportsRepository
import com.example.data.repository.RecordExpenseRequest
import com.example.data.repository.RecordFuelRequest
import com.example.data.repository.RecordPaymentRequest
import com.example.data.repository.TenantRepository
import com.example.data.repository.VoucherRepository
import com.example.data.repository.WellConfigAndOperationsRepository
import com.example.data.repository.WellRepository
import com.example.domain.calculation.VoucherLineInput
import com.example.domain.model.CalculationMethodType
import com.example.domain.model.CurrencyCode
import com.example.domain.model.UserRole
import com.example.domain.model.WellOperatingType
import com.example.domain.security.ActorContext
import com.example.security.KeystoreVault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FinanceAndOperationsTest {

  private lateinit var db: WaterSystemDatabase
  private lateinit var tenantRepo: TenantRepository
  private lateinit var authRepo: AuthAndInvitationRepository
  private lateinit var wellRepo: WellRepository
  private lateinit var wellConfigRepo: WellConfigAndOperationsRepository
  private lateinit var voucherRepo: VoucherRepository
  private lateinit var financeRepo: FinanceRepository
  private lateinit var reportsRepo: OperationsSupportAndReportsRepository

  private val devActor = ActorContext("dev", "", UserRole.DEVELOPER, "المطور")

  @Before
  fun setUp() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(ctx, WaterSystemDatabase::class.java).allowMainThreadQueries().build()
    tenantRepo = TenantRepository(db)
    authRepo = AuthAndInvitationRepository(db, KeystoreVault(ctx))
    wellRepo = WellRepository(db)
    wellConfigRepo = WellConfigAndOperationsRepository(db)
    voucherRepo = VoucherRepository(db)
    financeRepo = FinanceRepository(db)
    reportsRepo = OperationsSupportAndReportsRepository(db, financeRepo)
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `atomic payment cashbox transfer expense and solar fuel guard all behave consistently`() = runTest {
    val created = tenantRepo.createTenantWithManager(devActor, CreateTenantRequest("T-FIN", "مؤسسة الفرات", "محمود", "776000111"))
    val mgr = ActorContext(created.managerUser.uid, created.tenant.id, UserRole.MANAGER, "محمود")
    authRepo.ensureTenantDefaultsSeeded(mgr.tenantId, mgr.userUid, "YER", System.currentTimeMillis())

    val solarWell = wellRepo.createWell(mgr, CreateWellRequest(mgr.tenantId, "WS", "بئر شمسي", operatingSystemType = WellOperatingType.SOLAR))
    val ben = wellConfigRepo.createBeneficiary(mgr, mgr.tenantId, "BF1", "مستفيد 1", "776111222")
    val mainCash = financeRepo.observeCashboxes(mgr, mgr.tenantId).first().first()
    val bankCash = financeRepo.createCashbox(mgr, mgr.tenantId, "BANK-YER", "صندوق البنك", CurrencyCode.YER, 0.0)
    val sarCash = financeRepo.createCashbox(mgr, mgr.tenantId, "SAR-CASH", "صندوق السعودي", CurrencyCode.SAR, 500.0)

    // Solar well rejects fuel record
    try {
      financeRepo.recordFuelPurchase(mgr, RecordFuelRequest(mgr.tenantId, solarWell.id, "ديزل", 20.0, 1200.0, "YER"))
      fail("Expected solar well fuel rejection")
    } catch (_: IllegalStateException) {
      // expected
    }

    // Start operation & issue voucher linked to operation
    val op = wellConfigRepo.startOperation(mgr, mgr.tenantId, solarWell.id, "SOLAR", null, "تشغيل صباحي")
    val unit = db.lookupAndPricingDao().getActiveLookupsByCategory(mgr.tenantId, "TIME_UNIT").first()
    val voucher =
      voucherRepo.createDeliveryAndVoucher(
        mgr,
        CreateVoucherRequest(
          tenantId = mgr.tenantId,
          wellId = solarWell.id,
          beneficiaryId = ben.id,
          operationId = op.id,
          calculationMethodId = CalculationMethodType.TIME.name,
          items = listOf(VoucherLineInput("TIME", unit.id, unit.name, 100.0, 1.0, 100.0, "YER")),
        ),
      ).voucher
    assertEquals(10000.0, voucher.total, 0.001)

    // Partial payment updates voucher + cashbox
    financeRepo.recordPayment(mgr, RecordPaymentRequest(mgr.tenantId, voucher.id, mainCash.id, 4000.0, "YER"))
    val afterPay = voucherRepo.getVoucherWithItems(mgr, mgr.tenantId, voucher.id).first
    assertEquals("PARTIAL", afterPay.status)
    assertEquals(6000.0, afterPay.remainingAmount, 0.001)

    // Overpayment is blocked
    try {
      financeRepo.recordPayment(mgr, RecordPaymentRequest(mgr.tenantId, voucher.id, mainCash.id, 7000.0, "YER"))
      fail("Expected overpayment rejection")
    } catch (_: IllegalArgumentException) {
      // expected
    }

    // Transfer 1500 YER from mainCash to bankCash
    financeRepo.transferBetweenCashboxes(mgr, mgr.tenantId, mainCash.id, bankCash.id, 1500.0, null, "تغذية البنك")
    assertEquals(2500.0, db.financeDao().getCashboxByIdAndTenant(mainCash.id, mgr.tenantId)!!.balance, 0.001)
    assertEquals(1500.0, db.financeDao().getCashboxByIdAndTenant(bankCash.id, mgr.tenantId)!!.balance, 0.001)

    // Expense 1000 YER from mainCash
    financeRepo.recordExpense(mgr, RecordExpenseRequest(mgr.tenantId, solarWell.id, mainCash.id, "MAINTENANCE", 1000.0, "YER", "ورشة", "صيانة فلتر"))
    assertEquals(1500.0, db.financeDao().getCashboxByIdAndTenant(mainCash.id, mgr.tenantId)!!.balance, 0.001)

    // Report isolates YER and SAR accurately and computes netProfit = 10000 - 1000 = 9000 YER
    val report = reportsRepo.buildComprehensiveReport(mgr, mgr.tenantId)
    assertEquals(10000.0, report.revenueByCurrency["YER"] ?: 0.0, 0.001)
    assertEquals(4000.0, report.collectedByCurrency["YER"] ?: 0.0, 0.001)
    assertEquals(1000.0, report.expensesByCurrency["YER"] ?: 0.0, 0.001)
    assertEquals(9000.0, report.netProfitByCurrency["YER"] ?: 0.0, 0.001)
    assertEquals(500.0, report.cashboxTotalsByCurrency["SAR"] ?: 0.0, 0.001)
    assertEquals(sarCash.currency, "SAR")
  }
}
