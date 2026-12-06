package com.example

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.WaterSystemDatabase
import com.example.data.repository.AuditRepository
import com.example.data.repository.CreateEmployeeRequest
import com.example.data.repository.CreateTenantRequest
import com.example.data.repository.CreateWellRequest
import com.example.data.repository.TenantRepository
import com.example.data.repository.UserRepository
import com.example.data.repository.WellRepository
import com.example.domain.model.CurrencyCode
import com.example.domain.model.RecordStatus
import com.example.domain.model.UserRole
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiTenantIsolationTest {

  private lateinit var db: WaterSystemDatabase
  private lateinit var tenantRepository: TenantRepository
  private lateinit var wellRepository: WellRepository
  private lateinit var userRepository: UserRepository
  private lateinit var auditRepository: AuditRepository

  private val developerActor =
    ActorContext(
      userUid = "dev-root-1",
      tenantId = "",
      role = UserRole.DEVELOPER,
      fullName = "المطور الرئيسي",
    )

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, WaterSystemDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    tenantRepository = TenantRepository(db)
    wellRepository = WellRepository(db)
    userRepository = UserRepository(db)
    auditRepository = AuditRepository(db)
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `two tenants are strictly isolated across DAO and Repository layers`() = runTest {
    val tenantAResult =
      tenantRepository.createTenantWithManager(
        actor = developerActor,
        request =
          CreateTenantRequest(
            code = "ORG-A",
            name = "مؤسسة أ للمياه",
            ownerName = "المدير أ",
            managerPhone = "770000001",
            defaultCurrency = CurrencyCode.YER,
          ),
      )
    val tenantBResult =
      tenantRepository.createTenantWithManager(
        actor = developerActor,
        request =
          CreateTenantRequest(
            code = "ORG-B",
            name = "مؤسسة ب للمياه",
            ownerName = "المدير ب",
            managerPhone = "770000002",
            defaultCurrency = CurrencyCode.SAR,
          ),
      )

    val managerA =
      ActorContext(
        userUid = tenantAResult.managerUser.uid,
        tenantId = tenantAResult.tenant.id,
        role = UserRole.MANAGER,
        fullName = tenantAResult.managerUser.fullName,
      )
    val managerB =
      ActorContext(
        userUid = tenantBResult.managerUser.uid,
        tenantId = tenantBResult.tenant.id,
        role = UserRole.MANAGER,
        fullName = tenantBResult.managerUser.fullName,
      )

    val wellA1 =
      wellRepository.createWell(
        managerA,
        CreateWellRequest(targetTenantId = managerA.tenantId, code = "W-A1", name = "بئر أ1"),
      )
    val wellB1 =
      wellRepository.createWell(
        managerB,
        CreateWellRequest(targetTenantId = managerB.tenantId, code = "W-B1", name = "بئر ب1"),
      )

    // Visible tenants: Manager A sees ONLY Tenant A; Developer sees both
    val visibleForA = tenantRepository.observeVisibleTenants(managerA).first()
    assertEquals(listOf(tenantAResult.tenant.id), visibleForA.map { it.id })
    val visibleForDev = tenantRepository.observeVisibleTenants(developerActor).first()
    assertEquals(2, visibleForDev.size)

    // Wells isolation
    val wellsForA = wellRepository.observeWells(managerA, managerA.tenantId).first()
    assertEquals(listOf(wellA1.id), wellsForA.map { it.id })
    val wellsForB = wellRepository.observeWells(managerB, managerB.tenantId).first()
    assertEquals(listOf(wellB1.id), wellsForB.map { it.id })

    // Cross-tenant read blocked
    try {
      wellRepository.getWellForActor(managerA, wellB1.id, tenantBResult.tenant.id)
      fail("Expected TenantIsolationException when Manager A reads Tenant B well")
    } catch (_: TenantIsolationException) {
      // expected
    }

    // Cross-tenant well creation blocked
    try {
      wellRepository.createWell(
        managerA,
        CreateWellRequest(targetTenantId = tenantBResult.tenant.id, code = "W-X", name = "اختراق"),
      )
      fail("Expected TenantIsolationException when Manager A creates well in Tenant B")
    } catch (_: TenantIsolationException) {
      // expected
    }

    // Cross-tenant employee well assignment blocked
    try {
      userRepository.createEmployee(
        managerA,
        CreateEmployeeRequest(
          targetTenantId = managerA.tenantId,
          fullName = "عامل أ",
          phone = "770000010",
          role = UserRole.WORKER,
          assignedWellIds = setOf(wellB1.id),
        ),
      )
      fail("Expected TenantIsolationException when linking Tenant B well to Tenant A worker")
    } catch (_: TenantIsolationException) {
      // expected
    }

    // Audit isolation
    val auditsA = auditRepository.observeAuditLogs(managerA, managerA.tenantId).first()
    assertTrue(auditsA.isNotEmpty())
    assertTrue(auditsA.all { it.tenantId == managerA.tenantId })
    try {
      auditRepository.observeAuditLogs(managerA, tenantBResult.tenant.id).first()
      fail("Expected TenantIsolationException when Manager A reads Tenant B audit logs")
    } catch (_: TenantIsolationException) {
      // expected
    }
  }

  @Test
  fun `worker well restriction, idempotency, and non-destructive archiving work correctly`() = runTest {
    val tenantAResult =
      tenantRepository.createTenantWithManager(
        actor = developerActor,
        request =
          CreateTenantRequest(
            code = "ORG-C",
            name = "مؤسسة ج",
            ownerName = "المدير ج",
            managerPhone = "771111111",
          ),
      )
    val manager =
      ActorContext(
        userUid = tenantAResult.managerUser.uid,
        tenantId = tenantAResult.tenant.id,
        role = UserRole.MANAGER,
        fullName = tenantAResult.managerUser.fullName,
      )

    val idempotencyKey = "idem-well-1"
    val well1 =
      wellRepository.createWell(
        manager,
        CreateWellRequest(
          targetTenantId = manager.tenantId,
          code = "WC-1",
          name = "بئر ج1",
          idempotencyKey = idempotencyKey,
        ),
      )
    val well1Retry =
      wellRepository.createWell(
        manager,
        CreateWellRequest(
          targetTenantId = manager.tenantId,
          code = "WC-1",
          name = "بئر ج1",
          idempotencyKey = idempotencyKey,
        ),
      )
    assertEquals(well1.id, well1Retry.id)

    val well2 =
      wellRepository.createWell(
        manager,
        CreateWellRequest(targetTenantId = manager.tenantId, code = "WC-2", name = "بئر ج2"),
      )

    val workerUser =
      userRepository.createEmployee(
        manager,
        CreateEmployeeRequest(
          targetTenantId = manager.tenantId,
          fullName = "سالم العامل",
          phone = "772222222",
          role = UserRole.WORKER,
          assignedWellIds = setOf(well1.id),
        ),
      )
    val workerActor =
      ActorContext(
        userUid = workerUser.uid,
        tenantId = manager.tenantId,
        role = UserRole.WORKER,
        fullName = workerUser.fullName,
        assignedWellIds = setOf(well1.id),
      )

    val visibleToWorker = wellRepository.observeWells(workerActor, manager.tenantId).first()
    assertEquals(listOf(well1.id), visibleToWorker.map { it.id })

    try {
      wellRepository.getWellForActor(workerActor, well2.id, manager.tenantId)
      fail("Expected TenantIsolationException when Worker accesses unassigned well")
    } catch (_: TenantIsolationException) {
      // expected
    }

    // Hard delete blocked at both Repository and SQLite FK RESTRICT levels
    try {
      tenantRepository.attemptDeleteTenant(manager, manager.tenantId)
      fail("Expected TenantIsolationException on tenant delete")
    } catch (_: TenantIsolationException) {
      // expected
    }

    try {
      db.tenantDao().unsafeDeleteTenantForConstraintTestOnly(manager.tenantId)
      fail("Expected SQLiteConstraintException due to FK RESTRICT")
    } catch (_: SQLiteConstraintException) {
      // expected
    }

    // Archiving succeeds and creates audit log with reason
    val archived =
      tenantRepository.changeTenantStatus(
        actor = manager,
        targetTenantId = manager.tenantId,
        newStatus = RecordStatus.ARCHIVED,
        reason = "أرشفة اختبارية مع حفظ السجلات",
      )
    assertEquals(RecordStatus.ARCHIVED.name, archived.status)
    val audits = auditRepository.observeAuditLogs(manager, manager.tenantId).first()
    assertTrue(audits.any { it.actionType == "CHANGE_TENANT_STATUS" && it.reason.contains("أرشفة اختبارية") })
  }
}
