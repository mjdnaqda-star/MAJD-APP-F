package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.WaterSystemDatabase
import com.example.data.repository.AuthAndInvitationRepository
import com.example.data.repository.CreateEmployeeRequest
import com.example.data.repository.CreateTenantRequest
import com.example.data.repository.FinanceRepository
import com.example.data.repository.LoginAttemptResult
import com.example.data.repository.TenantRepository
import com.example.data.repository.UserRepository
import com.example.domain.model.CurrencyCode
import com.example.domain.model.UserRole
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationException
import com.example.security.KeystoreVault
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthAndRbacTest {

  private lateinit var db: WaterSystemDatabase
  private lateinit var vault: KeystoreVault
  private lateinit var authRepo: AuthAndInvitationRepository
  private lateinit var tenantRepo: TenantRepository
  private lateinit var userRepo: UserRepository
  private lateinit var financeRepo: FinanceRepository

  private val devActor = ActorContext("dev-1", "", UserRole.DEVELOPER, "المطور")

  @Before
  fun setUp() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(ctx, WaterSystemDatabase::class.java).allowMainThreadQueries().build()
    vault = KeystoreVault(ctx)
    vault.clearActiveSessionId()
    authRepo = AuthAndInvitationRepository(db, vault)
    tenantRepo = TenantRepository(db)
    userRepo = UserRepository(db)
    financeRepo = FinanceRepository(db)
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `phone-bound invite first activation works without SMS and blocks reuse`() = runTest {
    val created =
      tenantRepo.createTenantWithManager(
        devActor,
        CreateTenantRequest("T1", "مؤسسة الأمل", "خالد", "770123456"),
      )
    val invite =
      authRepo.createInvitation(
        actor = devActor,
        targetTenantId = created.tenant.id,
        targetPhone = "770123456",
        targetName = "خالد",
        role = UserRole.MANAGER,
      )

    // Wrong phone must fail
    try {
      authRepo.activateAccountWithInvitation("779999999", invite.inviteCode, "Pass1234", "Pass1234")
      fail("Expected phone mismatch rejection")
    } catch (_: TenantIsolationException) {
      // expected
    }

    // Correct phone succeeds without SMS
    val activated = authRepo.activateAccountWithInvitation("770123456", invite.inviteCode, "Pass1234", "Pass1234")
    assertEquals(UserRole.MANAGER, activated.role)
    assertEquals(created.tenant.id, activated.tenantId)

    // Stored hash must not equal plaintext password
    val storedUser = db.userDao().getUserByPhone("770123456")!!
    assertNotEquals("Pass1234", storedUser.passwordHash)
    assertTrue(storedUser.passwordHash.isNotBlank())

    // Reusing same invite must fail
    try {
      authRepo.verifyInvitation("770123456", invite.inviteCode)
      fail("Expected single-use invitation rejection")
    } catch (_: IllegalStateException) {
      // expected
    }

    // Standard login on trusted device works
    val login = authRepo.loginWithPhoneAndPassword("770123456", "Pass1234")
    assertTrue(login is LoginAttemptResult.Authenticated)
  }

  @Test
  fun `new device requires OTP and recovery preserves exact user uid and tenant`() = runTest {
    val created =
      tenantRepo.createTenantWithManager(
        devActor,
        CreateTenantRequest("T2", "مؤسسة النجاح", "سعد", "771112233"),
      )
    val invite = authRepo.createInvitation(devActor, created.tenant.id, "771112233", "سعد", UserRole.MANAGER)
    val activated = authRepo.activateAccountWithInvitation("771112233", invite.inviteCode, "Water2026", "Water2026")

    // Revoke current device to simulate new device login
    val device = db.authAndSecurityDao().getDevice(activated.userUid, vault.getDeviceFingerprint())!!
    authRepo.revokeTrustedDevice(activated, device.id)

    val loginAttempt = authRepo.loginWithPhoneAndPassword("771112233", "Water2026")
    assertTrue(loginAttempt is LoginAttemptResult.RequiresNewDeviceOtp)
    val otp = (loginAttempt as LoginAttemptResult.RequiresNewDeviceOtp).maskedChallengeHint
    val trustedCtx = authRepo.verifyNewDeviceOtpAndLogin("771112233", otp)
    assertEquals(activated.userUid, trustedCtx.userUid)

    // Account recovery preserves userUid & tenantId
    val recoveryOtp = authRepo.requestOtpChallenge("771112233", "RECOVERY")
    val recovered = authRepo.completeAccountRecovery("771112233", recoveryOtp.localSimulationOtpForOfflineTesting, "NewPass99", "NewPass99")
    assertEquals(activated.userUid, recovered.userUid)
    assertEquals(created.tenant.id, recovered.tenantId)
    assertTrue(authRepo.loginWithPhoneAndPassword("771112233", "NewPass99") is LoginAttemptResult.Authenticated)
  }

  @Test
  fun `rbac blocks worker from finance or developer center and blocks unauthorized google email`() = runTest {
    val created =
      tenantRepo.createTenantWithManager(devActor, CreateTenantRequest("T3", "مؤسسة السلام", "أحمد", "772223344"))
    val mgr = ActorContext(created.managerUser.uid, created.tenant.id, UserRole.MANAGER, "أحمد")
    val workerUser = userRepo.createEmployee(mgr, CreateEmployeeRequest(created.tenant.id, "عامل", "773334455", UserRole.WORKER))
    val worker = ActorContext(workerUser.uid, created.tenant.id, UserRole.WORKER, "عامل")

    try {
      financeRepo.createCashbox(worker, created.tenant.id, "C-X", "صندوق غير مصرح", CurrencyCode.YER)
      fail("Expected RBAC failure for worker creating cashbox")
    } catch (_: TenantIsolationException) {
      // expected
    }

    try {
      authRepo.unlockDeveloperWorkspace("other@gmail.com", "uid-x")
      fail("Expected unauthorized email rejection")
    } catch (_: IllegalArgumentException) {
      // expected
    }

    val unlockedDev = authRepo.unlockDeveloperWorkspace("mjdnaqda@gmail.com", "uid-owner")
    assertTrue(unlockedDev.isDeveloper)
    assertFalse(worker.isDeveloper)
  }
}
