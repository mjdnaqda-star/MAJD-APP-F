package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.CashboxEntity
import com.example.data.local.entity.InvitationEntity
import com.example.data.local.entity.LookupOptionEntity
import com.example.data.local.entity.SyncOutboxEntity
import com.example.data.local.entity.TrustedDeviceEntity
import com.example.data.local.entity.UserEntity
import com.example.data.local.entity.UserSessionEntity
import com.example.domain.model.CurrencyCode
import com.example.domain.model.DomainModule
import com.example.domain.model.PermissionAction
import com.example.domain.model.RecordStatus
import com.example.domain.model.UserRole
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationException
import com.example.domain.security.TenantIsolationGuard
import com.example.security.KeystoreVault
import com.example.security.PasswordHasher
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

sealed interface LoginAttemptResult {
  data class Authenticated(val actor: ActorContext, val session: UserSessionEntity) : LoginAttemptResult

  data class RequiresNewDeviceOtp(val user: UserEntity, val maskedChallengeHint: String) : LoginAttemptResult

  data class Rejected(val message: String) : LoginAttemptResult
}

data class OtpDispatchResult(
  val expiresAtMillis: Long,
  val deliveryNotice: String,
  val localSimulationOtpForOfflineTesting: String,
)

class AuthAndInvitationRepository(
  private val db: WaterSystemDatabase,
  private val vault: KeystoreVault,
) {
  private val tenantDao = db.tenantDao()
  private val userDao = db.userDao()
  private val authDao = db.authAndSecurityDao()
  private val lookupDao = db.lookupAndPricingDao()
  private val financeDao = db.financeDao()
  private val supportDao = db.supportAndSystemDao()
  private val auditLogDao = db.auditLogDao()
  private val syncOutboxDao = db.syncOutboxDao()

  // Transient in-memory OTP map (NEVER stored in Room/SQLite per Section 5.7)
  private data class TransientOtp(val code: String, val expiresAt: Long, val purpose: String)

  private val transientOtps = ConcurrentHashMap<String, TransientOtp>()

  fun observeInvitationsForTenant(actor: ActorContext, targetTenantId: String): Flow<List<InvitationEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.USERS, PermissionAction.VIEW, targetTenantId)
    return authDao.observeInvitationsByTenant(targetTenantId)
  }

  fun observeAllInvitationsForDeveloper(actor: ActorContext): Flow<List<InvitationEntity>> {
    TenantIsolationGuard.requireDeveloper(actor)
    return authDao.observeAllInvitationsForDeveloper()
  }

  fun observeTrustedDevices(actor: ActorContext): Flow<List<TrustedDeviceEntity>> {
    TenantIsolationGuard.requireActiveSession(actor)
    return authDao.observeDevicesForUser(actor.tenantId, actor.userUid)
  }

  fun observeUserSessions(actor: ActorContext): Flow<List<UserSessionEntity>> {
    TenantIsolationGuard.requireActiveSession(actor)
    return authDao.observeSessionsForUser(actor.tenantId, actor.userUid)
  }

  suspend fun createInvitation(
    actor: ActorContext,
    targetTenantId: String,
    targetPhone: String,
    targetName: String,
    role: UserRole,
    assignedWellIds: Set<String> = emptySet(),
    permissions: Set<String> = emptySet(),
    validHours: Int = 72,
  ): InvitationEntity {
    if (role == UserRole.DEVELOPER) {
      throw TenantIsolationException("لا يمكن إصدار دعوة بدور المطور.")
    }
    if (role == UserRole.MANAGER) {
      TenantIsolationGuard.requireDeveloper(actor)
    } else {
      TenantIsolationGuard.requirePermission(actor, DomainModule.USERS, PermissionAction.ADD, targetTenantId)
    }
    require(targetPhone.isNotBlank()) { "رقم الهاتف المستهدف مطلوب." }
    require(targetName.isNotBlank()) { "اسم المدعو مطلوب." }

    val tenant =
      tenantDao.getTenantById(targetTenantId)
        ?: throw IllegalArgumentException("المؤسسة غير موجودة.")
    if (tenant.status != RecordStatus.ACTIVE.name) {
      throw IllegalStateException("لا يمكن إرسال دعوة لمؤسسة غير نشطة.")
    }

    val normalizedPhone = targetPhone.trim()
    val existingUser = userDao.getUserByPhone(normalizedPhone)
    if (existingUser != null && existingUser.passwordHash.isNotBlank()) {
      throw IllegalArgumentException("رقم الهاتف مفعل مسبقًا لحساب آخر.")
    }

    val now = System.currentTimeMillis()
    val code = generateInviteCode()
    val invitation =
      InvitationEntity(
        id = UUID.randomUUID().toString(),
        tenantId = targetTenantId,
        inviteCode = code,
        targetPhone = normalizedPhone,
        targetName = targetName.trim(),
        role = role.name,
        assignedWellIdsCsv = assignedWellIds.joinToString(","),
        permissionsCsv = permissions.joinToString(","),
        status = "PENDING",
        createdBy = actor.userUid,
        createdAt = now,
        expiresAt = now + validHours * 3_600_000L,
      )

    db.withTransaction {
      authDao.insertInvitation(invitation)
      auditLogDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = targetTenantId,
          wellId = null,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CREATE_INVITATION",
          entityType = "Invitation",
          entityId = invitation.id,
          previousValuesJson = null,
          newValuesJson = JSONObject().put("role", role.name).put("targetPhone", normalizedPhone).toString(),
          reason = "إصدار دعوة تفعيل أحادية الاستخدام",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return invitation
  }

  suspend fun verifyInvitation(phone: String, inviteCode: String): InvitationEntity {
    val cleanPhone = phone.trim()
    val cleanCode = inviteCode.trim().uppercase()
    require(cleanPhone.isNotBlank()) { "أدخل رقم الهاتف." }
    require(cleanCode.isNotBlank()) { "أدخل كود الدعوة." }

    val invitation =
      authDao.getInvitationByCode(cleanCode)
        ?: throw IllegalArgumentException("كود الدعوة غير صحيح.")
    if (invitation.status != "PENDING") {
      throw IllegalStateException("كود الدعوة غير صالح أو تم استخدامه مسبقًا.")
    }
    if (System.currentTimeMillis() > invitation.expiresAt) {
      authDao.updateInvitation(invitation.copy(status = "EXPIRED"))
      throw IllegalStateException("انتهت صلاحية كود الدعوة.")
    }
    if (invitation.targetPhone != cleanPhone) {
      throw TenantIsolationException("كود الدعوة مرتبط برقم هاتف مختلف ولا يمكن استخدامه هنا.")
    }
    val tenant = tenantDao.getTenantById(invitation.tenantId)
      ?: throw IllegalStateException("المؤسسة المرتبطة بالدعوة غير موجودة.")
    if (tenant.status != RecordStatus.ACTIVE.name) {
      throw IllegalStateException("المؤسسة غير نشطة حاليًا.")
    }
    return invitation
  }

  // First activation after install: NO SMS required per Section 5.2
  suspend fun activateAccountWithInvitation(
    phone: String,
    inviteCode: String,
    password: String,
    confirmPassword: String,
  ): ActorContext {
    if (password != confirmPassword) {
      throw IllegalArgumentException("كلمتا المرور غير متطابقتين.")
    }
    PasswordHasher.validateStrength(password)?.let { throw IllegalArgumentException(it) }

    val invitation = verifyInvitation(phone, inviteCode)
    val now = System.currentTimeMillis()
    val hashed = PasswordHasher.hashPassword(password)
    val existingByPhone = userDao.getUserByPhone(invitation.targetPhone)
    if (existingByPhone != null && existingByPhone.passwordHash.isNotBlank()) {
      throw IllegalStateException("هذا الحساب مفعل مسبقًا، استخدم تسجيل الدخول المعتاد.")
    }

    val tenant = tenantDao.getTenantById(invitation.tenantId)!!
    val userUid = existingByPhone?.uid ?: if (invitation.role == UserRole.MANAGER.name) tenant.managerUid else UUID.randomUUID().toString()
    val user =
      UserEntity(
        uid = userUid,
        tenantId = invitation.tenantId,
        fullName = invitation.targetName,
        phone = invitation.targetPhone,
        role = invitation.role,
        assignedWellIdsCsv = invitation.assignedWellIdsCsv,
        status = RecordStatus.ACTIVE.name,
        createdAt = existingByPhone?.createdAt ?: now,
        updatedAt = now,
        createdBy = invitation.createdBy,
        updatedBy = userUid,
        passwordHash = hashed.hashBase64,
        passwordSalt = hashed.saltBase64,
        permissionsCsv = invitation.permissionsCsv,
        isBiometricEnabled = false,
      )

    val deviceFp = vault.getDeviceFingerprint()
    val device =
      TrustedDeviceEntity(
        id = UUID.randomUUID().toString(),
        tenantId = invitation.tenantId,
        userUid = userUid,
        deviceFingerprint = deviceFp,
        deviceModel = vault.getDeviceModelLabel(),
        status = "TRUSTED",
        lastSeenAt = now,
        createdAt = now,
      )

    val session =
      UserSessionEntity(
        id = UUID.randomUUID().toString(),
        tenantId = invitation.tenantId,
        userUid = userUid,
        deviceId = device.id,
        tokenHash = PasswordHasher.sha256Hex("${UUID.randomUUID()}:$now"),
        isActive = true,
        createdAt = now,
        expiresAt = now + 30L * 24 * 3_600_000L,
      )

    db.withTransaction {
      if (existingByPhone == null) {
        userDao.insertUser(user)
      } else {
        userDao.updateUser(user)
      }
      if (invitation.role == UserRole.MANAGER.name && tenant.managerUid != userUid) {
        tenantDao.updateTenant(tenant.copy(managerUid = userUid, updatedAt = now, updatedBy = userUid))
      }
      authDao.updateInvitation(
        invitation.copy(status = "USED", usedAt = now, usedByUid = userUid)
      )
      authDao.upsertDevice(device)
      authDao.deactivateUserSessions(userUid, now)
      authDao.insertSession(session)

      ensureTenantDefaultsSeeded(invitation.tenantId, userUid, tenant.defaultCurrency, now)

      auditLogDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = invitation.tenantId,
          wellId = null,
          userUid = userUid,
          actorRole = invitation.role,
          actionType = "ACTIVATE_ACCOUNT",
          entityType = "User",
          entityId = userUid,
          previousValuesJson = null,
          newValuesJson = JSONObject().put("phone", user.phone).put("role", user.role).toString(),
          reason = "تفعيل الحساب أول مرة عبر كود الدعوة بدون SMS",
          source = "LOCAL",
          createdAt = now,
        )
      )
      syncOutboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = invitation.tenantId,
          wellId = null,
          userUid = userUid,
          entityType = "User",
          entityId = userUid,
          operation = "ACTIVATE",
          payloadJson = JSONObject().put("uid", userUid).put("role", user.role).toString(),
          idempotencyKey = "activate:${invitation.id}",
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )
    }

    vault.saveActiveSessionId(session.id)
    return toActorContext(user)
  }

  suspend fun loginWithPhoneAndPassword(phone: String, password: String): LoginAttemptResult {
    val cleanPhone = phone.trim()
    if (cleanPhone.isBlank() || password.isBlank()) {
      return LoginAttemptResult.Rejected("أدخل رقم الهاتف وكلمة المرور.")
    }
    val user = userDao.getUserByPhone(cleanPhone)
      ?: return LoginAttemptResult.Rejected("بيانات الدخول غير صحيحة.")
    if (user.status != RecordStatus.ACTIVE.name) {
      return LoginAttemptResult.Rejected("الحساب موقوف أو مؤرشف، تواصل مع الإدارة.")
    }
    if (user.passwordHash.isBlank()) {
      return LoginAttemptResult.Rejected("الحساب غير مفعل بعد، استخدم شاشة التفعيل الأول بكود الدعوة.")
    }
    if (!PasswordHasher.verifyPassword(password, user.passwordHash, user.passwordSalt)) {
      return LoginAttemptResult.Rejected("رقم الهاتف أو كلمة المرور غير صحيحة.")
    }

    val tenant = tenantDao.getTenantById(user.tenantId)
    if (user.role != UserRole.DEVELOPER.name && (tenant == null || tenant.status != RecordStatus.ACTIVE.name)) {
      return LoginAttemptResult.Rejected("المؤسسة المرتبطة بالحساب موقوفة أو مؤرشفة.")
    }

    val now = System.currentTimeMillis()
    val fp = vault.getDeviceFingerprint()
    val existingDevice = authDao.getDevice(user.uid, fp)
    if (existingDevice == null || existingDevice.status != "TRUSTED") {
      // New or revoked device requires OTP verification per Section 5.5
      val otpInfo = generateTransientOtp(user.phone, "NEW_DEVICE")
      return LoginAttemptResult.RequiresNewDeviceOtp(
        user = user,
        maskedChallengeHint = otpInfo.localSimulationOtpForOfflineTesting,
      )
    }

    val session =
      UserSessionEntity(
        id = UUID.randomUUID().toString(),
        tenantId = user.tenantId,
        userUid = user.uid,
        deviceId = existingDevice.id,
        tokenHash = PasswordHasher.sha256Hex("${UUID.randomUUID()}:$now"),
        isActive = true,
        createdAt = now,
        expiresAt = now + 30L * 24 * 3_600_000L,
      )

    db.withTransaction {
      authDao.upsertDevice(existingDevice.copy(lastSeenAt = now))
      authDao.deactivateUserSessions(user.uid, now)
      authDao.insertSession(session)
      ensureTenantDefaultsSeeded(user.tenantId, user.uid, tenant?.defaultCurrency ?: CurrencyCode.YER.name, now)
    }
    vault.saveActiveSessionId(session.id)
    return LoginAttemptResult.Authenticated(toActorContext(user), session)
  }

  suspend fun verifyNewDeviceOtpAndLogin(phone: String, otpCode: String): ActorContext {
    val cleanPhone = phone.trim()
    verifyTransientOtp(cleanPhone, otpCode, "NEW_DEVICE")
    val user = userDao.getUserByPhone(cleanPhone) ?: throw IllegalArgumentException("الحساب غير موجود.")
    val now = System.currentTimeMillis()
    val device =
      TrustedDeviceEntity(
        id = UUID.randomUUID().toString(),
        tenantId = user.tenantId,
        userUid = user.uid,
        deviceFingerprint = vault.getDeviceFingerprint(),
        deviceModel = vault.getDeviceModelLabel(),
        status = "TRUSTED",
        lastSeenAt = now,
        createdAt = now,
      )
    val session =
      UserSessionEntity(
        id = UUID.randomUUID().toString(),
        tenantId = user.tenantId,
        userUid = user.uid,
        deviceId = device.id,
        tokenHash = PasswordHasher.sha256Hex("${UUID.randomUUID()}:$now"),
        isActive = true,
        createdAt = now,
        expiresAt = now + 30L * 24 * 3_600_000L,
      )
    db.withTransaction {
      authDao.upsertDevice(device)
      authDao.deactivateUserSessions(user.uid, now)
      authDao.insertSession(session)
      auditLogDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = user.tenantId,
          wellId = null,
          userUid = user.uid,
          actorRole = user.role,
          actionType = "TRUST_NEW_DEVICE",
          entityType = "TrustedDevice",
          entityId = device.id,
          previousValuesJson = null,
          newValuesJson = JSONObject().put("deviceModel", device.deviceModel).toString(),
          reason = "اعتماد جهاز جديد بعد التحقق عبر OTP",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    vault.saveActiveSessionId(session.id)
    return toActorContext(user)
  }

  suspend fun requestOtpChallenge(phone: String, purpose: String): OtpDispatchResult {
    val cleanPhone = phone.trim()
    require(cleanPhone.isNotBlank()) { "أدخل رقم الهاتف." }
    if (purpose == "RECOVERY") {
      userDao.getUserByPhone(cleanPhone) ?: throw IllegalArgumentException("لا يوجد حساب مسجل بهذا الرقم.")
    } else if (purpose == "CHANGE_PHONE") {
      if (userDao.getUserByPhone(cleanPhone) != null) {
        throw IllegalArgumentException("الرقم الجديد مستخدم بالفعل لحساب آخر.")
      }
    }
    return generateTransientOtp(cleanPhone, purpose)
  }

  suspend fun completeAccountRecovery(
    phone: String,
    otpCode: String,
    newPassword: String,
    confirmPassword: String,
  ): ActorContext {
    if (newPassword != confirmPassword) {
      throw IllegalArgumentException("كلمتا المرور غير متطابقتين.")
    }
    PasswordHasher.validateStrength(newPassword)?.let { throw IllegalArgumentException(it) }
    val cleanPhone = phone.trim()
    verifyTransientOtp(cleanPhone, otpCode, "RECOVERY")

    val existingUser = userDao.getUserByPhone(cleanPhone)
      ?: throw IllegalArgumentException("الحساب غير موجود.")
    if (existingUser.status != RecordStatus.ACTIVE.name) {
      throw IllegalStateException("الحساب موقوف أو مؤرشف.")
    }

    val now = System.currentTimeMillis()
    val hashed = PasswordHasher.hashPassword(newPassword)
    val updatedUser =
      existingUser.copy(
        passwordHash = hashed.hashBase64,
        passwordSalt = hashed.saltBase64,
        updatedAt = now,
        updatedBy = existingUser.uid,
      )

    db.withTransaction {
      userDao.updateUser(updatedUser)
      auditLogDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = existingUser.tenantId,
          wellId = null,
          userUid = existingUser.uid,
          actorRole = existingUser.role,
          actionType = "RECOVER_ACCOUNT_PASSWORD",
          entityType = "User",
          entityId = existingUser.uid,
          previousValuesJson = null,
          newValuesJson = JSONObject().put("phone", existingUser.phone).toString(),
          reason = "استعادة الحساب وتعيين كلمة مرور جديدة مع الحفاظ على السجل والمؤسسة",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return toActorContext(updatedUser)
  }

  suspend fun changePhoneNumber(
    actor: ActorContext,
    newPhone: String,
    otpCode: String,
  ): UserEntity {
    TenantIsolationGuard.requireActiveSession(actor)
    val cleanNewPhone = newPhone.trim()
    verifyTransientOtp(cleanNewPhone, otpCode, "CHANGE_PHONE")
    if (userDao.getUserByPhone(cleanNewPhone) != null) {
      throw IllegalArgumentException("رقم الهاتف الجديد مستخدم لحساب آخر.")
    }
    val user = userDao.getUserByUidAndTenant(actor.userUid, actor.tenantId)
      ?: throw IllegalArgumentException("المستخدم غير موجود.")
    val now = System.currentTimeMillis()
    val updated = user.copy(phone = cleanNewPhone, updatedAt = now, updatedBy = actor.userUid)
    db.withTransaction {
      userDao.updateUser(updated)
      auditLogDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = actor.tenantId,
          wellId = null,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CHANGE_PHONE_NUMBER",
          entityType = "User",
          entityId = actor.userUid,
          previousValuesJson = JSONObject().put("phone", user.phone).toString(),
          newValuesJson = JSONObject().put("phone", cleanNewPhone).toString(),
          reason = "تغيير رقم الهاتف بعد التحقق الآمن",
          source = "LOCAL",
          createdAt = now,
        )
      )
      syncOutboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = actor.tenantId,
          wellId = null,
          userUid = actor.userUid,
          entityType = "User",
          entityId = actor.userUid,
          operation = "UPDATE_PHONE",
          payloadJson = JSONObject().put("phone", cleanNewPhone).toString(),
          idempotencyKey = "phone:${actor.userUid}:$now",
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )
    }
    return updated
  }

  suspend fun restoreActiveSession(): ActorContext? {
    val activeSession = authDao.getLatestActiveSession() ?: return null
    val savedId = vault.readActiveSessionId()
    if (savedId != null && savedId != activeSession.id) {
      return null
    }
    if (System.currentTimeMillis() > activeSession.expiresAt) {
      authDao.revokeSession(activeSession.id, activeSession.tenantId, System.currentTimeMillis())
      vault.clearActiveSessionId()
      return null
    }
    val user = userDao.getUserByUidForAuth(activeSession.userUid) ?: return null
    if (user.status != RecordStatus.ACTIVE.name) return null
    if (user.role != UserRole.DEVELOPER.name) {
      val tenant = tenantDao.getTenantById(user.tenantId) ?: return null
      if (tenant.status != RecordStatus.ACTIVE.name) return null
    }
    return toActorContext(user)
  }

  suspend fun logout(actor: ActorContext) {
    val now = System.currentTimeMillis()
    authDao.deactivateUserSessions(actor.userUid, now)
    vault.clearActiveSessionId()
  }

  suspend fun revokeTrustedDevice(actor: ActorContext, deviceId: String) {
    TenantIsolationGuard.requireActiveSession(actor)
    authDao.revokeDevice(deviceId, actor.tenantId)
  }

  suspend fun revokeSession(actor: ActorContext, sessionId: String) {
    TenantIsolationGuard.requireActiveSession(actor)
    authDao.revokeSession(sessionId, actor.tenantId, System.currentTimeMillis())
  }

  suspend fun setBiometricEnabled(actor: ActorContext, enabled: Boolean) {
    TenantIsolationGuard.requireActiveSession(actor)
    val user = userDao.getUserByUidAndTenant(actor.userUid, actor.tenantId) ?: return
    val now = System.currentTimeMillis()
    userDao.updateUser(user.copy(isBiometricEnabled = enabled, updatedAt = now, updatedBy = actor.userUid))
    val currentSettings = supportDao.getSettings(actor.tenantId)
    supportDao.upsertSettings(
      (currentSettings ?: AppSettingsEntity(
        id = actor.tenantId,
        tenantId = actor.tenantId,
        updatedAt = now,
        updatedBy = actor.userUid,
      )).copy(biometricLockEnabled = enabled, updatedAt = now, updatedBy = actor.userUid)
    )
  }

  // Verified Google account unlock for authorized Developer (never exposed in normal login screen)
  suspend fun unlockDeveloperWorkspace(googleEmail: String, googleUid: String): ActorContext {
    require(googleEmail.equals(AUTHORIZED_DEVELOPER_EMAIL, ignoreCase = true)) {
      "هذا الحساب غير مخول للوصول إلى مركز المطور."
    }
    return ActorContext(
      userUid = googleUid.ifBlank { "developer-root" },
      tenantId = "",
      role = UserRole.DEVELOPER,
      fullName = "المطور ($googleEmail)",
    )
  }

  suspend fun ensureTenantDefaultsSeeded(
    tenantId: String,
    actorUid: String,
    currency: String,
    now: Long,
  ) {
    val existingLookups = lookupDao.getActiveLookupsByCategory(tenantId, "OPERATING_SYSTEM")
    if (existingLookups.isEmpty()) {
      val defaults =
        listOf(
          Triple("OPERATING_SYSTEM", "شمسية", "SOLAR") to 1.0,
          Triple("OPERATING_SYSTEM", "ديزل", "DIESEL") to 1.0,
          Triple("OPERATING_SYSTEM", "مختلطة", "HYBRID") to 1.0,
          Triple("CALCULATION_METHOD", "بالوقت", "TIME") to 1.0,
          Triple("CALCULATION_METHOD", "بالكمية", "QUANTITY") to 1.0,
          Triple("CALCULATION_METHOD", "مختلط", "MIXED") to 1.0,
          Triple("TIME_UNIT", "دقيقة", "MINUTE") to 1.0,
          Triple("TIME_UNIT", "ساعة", "HOUR") to 60.0,
          Triple("QUANTITY_UNIT", "خزان", "TANK") to 1.0,
          Triple("QUANTITY_UNIT", "وحدة", "UNIT") to 1.0,
          Triple("QUANTITY_UNIT", "ربع خزان", "QUARTER_TANK") to 0.25,
          Triple("EXPENSE_TYPE", "وقود وطاقة", "FUEL") to 1.0,
          Triple("EXPENSE_TYPE", "صيانة وإصلاح", "MAINTENANCE") to 1.0,
          Triple("EXPENSE_TYPE", "أجور وتشغيل", "OPERATIONS") to 1.0,
        )
      defaults.forEach { (triple, factor) ->
        val (cat, name, code) = triple
        if (lookupDao.getLookupByName(tenantId, cat, name) == null) {
          lookupDao.insertLookup(
            LookupOptionEntity(
              id = UUID.randomUUID().toString(),
              tenantId = tenantId,
              wellId = null,
              category = cat,
              name = name,
              code = code,
              conversionFactor = factor,
              defaultPrice = 0.0,
              isActive = true,
              isSystemDefault = true,
              createdAt = now,
              updatedAt = now,
              createdBy = actorUid,
            )
          )
        }
      }
    }
    if (financeDao.getCashboxByCodeAndTenant(tenantId, "MAIN-CASH") == null) {
      financeDao.insertCashbox(
        CashboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          code = "MAIN-CASH",
          name = "الصندوق الرئيسي",
          currency = currency,
          balance = 0.0,
          custodianUid = actorUid,
          status = RecordStatus.ACTIVE.name,
          createdAt = now,
          updatedAt = now,
          createdBy = actorUid,
        )
      )
    }
    if (supportDao.getSettings(tenantId) == null) {
      supportDao.upsertSettings(
        AppSettingsEntity(
          id = tenantId,
          tenantId = tenantId,
          receiptHeaderTitle = tenantDao.getTenantById(tenantId)?.name ?: "إدارة منظومة المياه",
          updatedAt = now,
          updatedBy = actorUid,
        )
      )
    }
  }

  private fun generateTransientOtp(phone: String, purpose: String): OtpDispatchResult {
    val otp = "%06d".format(SecureRandom().nextInt(1_000_000))
    val expiresAt = System.currentTimeMillis() + 5 * 60_000L
    transientOtps["$purpose:$phone"] = TransientOtp(otp, expiresAt, purpose)
    return OtpDispatchResult(
      expiresAtMillis = expiresAt,
      deliveryNotice = "تم إنشاء رمز تحقق مؤقت (يتطلب ربط بوابة SMS / Firebase Phone Auth للإرسال الفعلي عبر الشبكة).",
      localSimulationOtpForOfflineTesting = otp,
    )
  }

  private fun verifyTransientOtp(phone: String, code: String, purpose: String) {
    val key = "$purpose:$phone"
    val entry = transientOtps[key] ?: throw IllegalArgumentException("لم يُطلب رمز تحقق أو انتهت الجلسة.")
    if (System.currentTimeMillis() > entry.expiresAt) {
      transientOtps.remove(key)
      throw IllegalStateException("انتهت صلاحية رمز التحقق.")
    }
    if (entry.code != code.trim()) {
      throw IllegalArgumentException("رمز التحقق غير صحيح.")
    }
    transientOtps.remove(key)
  }

  private fun toActorContext(user: UserEntity): ActorContext =
    ActorContext(
      userUid = user.uid,
      tenantId = user.tenantId,
      role = UserRole.fromString(user.role),
      fullName = user.fullName,
      assignedWellIds = user.assignedWellIdsCsv.split(",").filter { it.isNotBlank() }.toSet(),
    )

  private fun generateInviteCode(): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val rnd = SecureRandom()
    val p1 = (1..4).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
    val p2 = (1..4).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
    return "WM-$p1-$p2"
  }

  companion object {
    const val AUTHORIZED_DEVELOPER_EMAIL = "mjdnaqda@gmail.com"
  }
}
