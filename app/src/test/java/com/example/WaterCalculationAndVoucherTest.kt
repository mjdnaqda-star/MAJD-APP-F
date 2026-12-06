package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.WaterSystemDatabase
import com.example.data.repository.AuthAndInvitationRepository
import com.example.data.repository.CreateTenantRequest
import com.example.data.repository.CreateVoucherRequest
import com.example.data.repository.CreateWellRequest
import com.example.data.repository.TenantRepository
import com.example.data.repository.VoucherRepository
import com.example.data.repository.WellConfigAndOperationsRepository
import com.example.data.repository.WellRepository
import com.example.domain.calculation.VoucherLineInput
import com.example.domain.calculation.WaterCalculationEngine
import com.example.domain.model.CalculationMethodType
import com.example.domain.model.CurrencyCode
import com.example.domain.model.UserRole
import com.example.domain.security.ActorContext
import com.example.security.KeystoreVault
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WaterCalculationAndVoucherTest {

  private lateinit var db: WaterSystemDatabase
  private lateinit var voucherRepo: VoucherRepository
  private lateinit var wellConfigRepo: WellConfigAndOperationsRepository
  private lateinit var tenantRepo: TenantRepository
  private lateinit var wellRepo: WellRepository
  private lateinit var authRepo: AuthAndInvitationRepository

  private val devActor = ActorContext("dev", "", UserRole.DEVELOPER, "المطور")

  @Before
  fun setUp() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(ctx, WaterSystemDatabase::class.java).allowMainThreadQueries().build()
    voucherRepo = VoucherRepository(db)
    wellConfigRepo = WellConfigAndOperationsRepository(db)
    tenantRepo = TenantRepository(db)
    wellRepo = WellRepository(db)
    authRepo = AuthAndInvitationRepository(db, KeystoreVault(ctx))
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `exact fractional calculation supports mixed units without rounding distortion`() {
    // 45 minutes * 1.0 factor * 100 YER/min = 4500.00
    // + 0.25 tank (quarter tank) * 1.0 * 4000 = 1000.00 -> Total 5500.00
    val summary =
      WaterCalculationEngine.calculateVoucher(
        listOf(
          VoucherLineInput("TIME", "u-min", "دقيقة", 45.0, 1.0, 100.0, "YER"),
          VoucherLineInput("QUANTITY", "u-qtr", "ربع خزان", 0.25, 1.0, 4000.0, "YER"),
        )
      )
    assertEquals(5500.0, summary.subtotal, 0.001)
  }

  @Test
  fun `historical voucher snapshot stays immutable after price change and unit disabling`() = runTest {
    val created = tenantRepo.createTenantWithManager(devActor, CreateTenantRequest("T-V", "مؤسسة الغيث", "مدير", "775000111"))
    val mgr = ActorContext(created.managerUser.uid, created.tenant.id, UserRole.MANAGER, "مدير")
    authRepo.ensureTenantDefaultsSeeded(created.tenant.id, mgr.userUid, "YER", System.currentTimeMillis())

    val well = wellRepo.createWell(mgr, CreateWellRequest(mgr.tenantId, "W1", "بئر الشفاء", calculationMethod = CalculationMethodType.MIXED))
    val ben = wellConfigRepo.createBeneficiary(mgr, mgr.tenantId, "B1", "مزرعة النخيل", "775111222")
    val customUnit = wellConfigRepo.addLookupOption(mgr, mgr.tenantId, "QUANTITY_UNIT", "وايت كبير", "BIG_TRUCK", 1.0)
    wellConfigRepo.setWellPricing(mgr, mgr.tenantId, well.id, customUnit.id, CalculationMethodType.QUANTITY, 3000.0, CurrencyCode.YER)

    val voucherRes1 =
      voucherRepo.createDeliveryAndVoucher(
        mgr,
        CreateVoucherRequest(
          tenantId = mgr.tenantId,
          wellId = well.id,
          beneficiaryId = ben.id,
          calculationMethodId = CalculationMethodType.QUANTITY.name,
          items = listOf(VoucherLineInput("QUANTITY", customUnit.id, customUnit.name, 2.0, 1.0, 3000.0, "YER")),
        ),
      )
    assertEquals(6000.0, voucherRes1.voucher.total, 0.001)

    // Now change price to 5000 and disable the unit
    wellConfigRepo.setWellPricing(mgr, mgr.tenantId, well.id, customUnit.id, CalculationMethodType.QUANTITY, 5000.0, CurrencyCode.YER)
    wellConfigRepo.toggleLookupOptionActive(mgr, mgr.tenantId, customUnit.id, false)

    // Historical voucher snapshot MUST remain 3000 * 2 = 6000 and unitNameSnapshot intact!
    val (reloadedVoucher, reloadedItems) = voucherRepo.getVoucherWithItems(mgr, mgr.tenantId, voucherRes1.voucher.id)
    assertEquals(6000.0, reloadedVoucher.total, 0.001)
    assertEquals(3000.0, reloadedItems.first().unitPriceSnapshot, 0.001)
    assertEquals("وايت كبير", reloadedItems.first().unitNameSnapshot)

    // Second voucher gets a distinct voucherNumber
    val voucherRes2 =
      voucherRepo.createDeliveryAndVoucher(
        mgr,
        CreateVoucherRequest(
          tenantId = mgr.tenantId,
          wellId = well.id,
          beneficiaryId = ben.id,
          calculationMethodId = CalculationMethodType.QUANTITY.name,
          items = listOf(VoucherLineInput("QUANTITY", customUnit.id, customUnit.name, 1.0, 1.0, 5000.0, "YER")),
        ),
      )
    assertNotEquals(voucherRes1.voucher.voucherNumber, voucherRes2.voucher.voucherNumber)

    // Post-approval settlement records reason and preserves original items
    val amended = voucherRepo.addVoucherSettlementOrAmendment(mgr, mgr.tenantId, reloadedVoucher.id, "DISCOUNT", 500.0, "خصم تسوية تعطل جزئي")
    assertEquals(5500.0, amended.total, 0.001)
    val audits = db.auditLogDao().getAuditLogsByTenant(mgr.tenantId)
    assertTrue(audits.any { it.actionType == "VOUCHER_SETTLEMENT" && it.reason.contains("خصم تسوية") })
  }
}
