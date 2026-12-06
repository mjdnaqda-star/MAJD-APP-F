package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.backup.BackupRestoreManager
import com.example.data.local.WaterSystemDatabase
import com.example.data.repository.CreateTenantRequest
import com.example.data.repository.CreateWellRequest
import com.example.data.repository.TenantRepository
import com.example.data.repository.WellConfigAndOperationsRepository
import com.example.data.repository.WellRepository
import com.example.domain.model.UserRole
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationException
import com.example.printing.VoucherPdfAndPrinterManager
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupAndPdfTest {

  private lateinit var ctx: Context
  private lateinit var db: WaterSystemDatabase
  private lateinit var tenantRepo: TenantRepository
  private lateinit var wellRepo: WellRepository
  private lateinit var wellConfigRepo: WellConfigAndOperationsRepository
  private lateinit var backupManager: BackupRestoreManager

  private val devActor = ActorContext("dev", "", UserRole.DEVELOPER, "المطور")

  @Before
  fun setUp() {
    ctx = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(ctx, WaterSystemDatabase::class.java).allowMainThreadQueries().build()
    tenantRepo = TenantRepository(db)
    wellRepo = WellRepository(db)
    wellConfigRepo = WellConfigAndOperationsRepository(db)
    backupManager = BackupRestoreManager(ctx, db)
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `zip backup verifies sha256 blocks cross tenant restore and generates voucher pdf`() = runTest {
    val tA = tenantRepo.createTenantWithManager(devActor, CreateTenantRequest("TA", "مؤسسة أ", "مدير أ", "777000111"))
    val tB = tenantRepo.createTenantWithManager(devActor, CreateTenantRequest("TB", "مؤسسة ب", "مدير ب", "777000222"))
    val mgrA = ActorContext(tA.managerUser.uid, tA.tenant.id, UserRole.MANAGER, "مدير أ")
    val mgrB = ActorContext(tB.managerUser.uid, tB.tenant.id, UserRole.MANAGER, "مدير ب")

    wellRepo.createWell(mgrA, CreateWellRequest(mgrA.tenantId, "W-1", "بئر النسخ الاحتياطي"))
    wellConfigRepo.createBeneficiary(mgrA, mgrA.tenantId, "B-1", "مستفيد أ", "777333444")

    val meta = backupManager.createTenantBackupZip(mgrA, mgrA.tenantId)
    val zipFile = File(meta.filePath)
    assertTrue(zipFile.exists())
    assertTrue(meta.sizeBytes > 0L)
    assertTrue(meta.checksumSha256.length == 64)

    // Cross-tenant restore MUST be rejected
    try {
      backupManager.restoreTenantBackupZip(mgrB, mgrB.tenantId, zipFile)
      fail("Expected TenantIsolationException on cross-tenant restore")
    } catch (_: TenantIsolationException) {
      // expected
    }

    // Same-tenant restore succeeds cleanly
    val summary = backupManager.restoreTenantBackupZip(mgrA, mgrA.tenantId, zipFile)
    assertTrue(summary.verifiedChecksumSha256 == meta.checksumSha256)

    // PDF generation in cacheDir/vouchers succeeds
    val dummyVoucher =
      com.example.data.local.entity.VoucherEntity(
        id = "v-pdf-1",
        voucherNumber = "DEL-20261206-0001",
        tenantId = mgrA.tenantId,
        wellId = "w1",
        beneficiaryId = "b1",
        createdBy = mgrA.userUid,
        createdByName = mgrA.fullName,
        createdByRole = mgrA.role.name,
        createdAt = System.currentTimeMillis(),
        updatedAt = System.currentTimeMillis(),
        wellNameSnapshot = "بئر النسخ الاحتياطي",
        wellCodeSnapshot = "W-1",
        beneficiaryNameSnapshot = "مستفيد أ",
        beneficiaryPhoneSnapshot = "777333444",
        calculationMethodId = "TIME",
        calculationMethodNameSnapshot = "بالوقت",
        status = "PAID",
        currency = "YER",
        subtotal = 2000.0,
        adjustmentTotal = 0.0,
        total = 2000.0,
        paidAmount = 2000.0,
        remainingAmount = 0.0,
        notes = "سند اختبار PDF",
        idempotencyKey = "idem-pdf-1",
      )
    val dummyItems =
      listOf(
        com.example.data.local.entity.VoucherItemEntity(
          id = "vi-1",
          voucherId = dummyVoucher.id,
          tenantId = mgrA.tenantId,
          wellId = "w1",
          itemType = "TIME",
          unitOptionId = "u1",
          unitNameSnapshot = "دقيقة",
          quantityOrDuration = 20.0,
          conversionFactor = 1.0,
          unitPriceSnapshot = 100.0,
          currency = "YER",
          lineTotal = 2000.0,
          createdAt = System.currentTimeMillis(),
        )
      )
    val pdf = VoucherPdfAndPrinterManager.generateVoucherPdf(ctx, dummyVoucher, dummyItems, tA.tenant.name)
    assertTrue(pdf.exists())
    assertTrue(pdf.length() > 500L)
  }
}
