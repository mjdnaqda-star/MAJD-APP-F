package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.SyncOutboxEntity
import com.example.data.local.entity.TenantEntity
import com.example.data.local.entity.UserEntity
import com.example.domain.model.CurrencyCode
import com.example.domain.model.DomainModule
import com.example.domain.model.PermissionAction
import com.example.domain.model.RecordStatus
import com.example.domain.model.UserRole
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationException
import com.example.domain.security.TenantIsolationGuard
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

data class CreateTenantRequest(
  val code: String,
  val name: String,
  val ownerName: String,
  val managerPhone: String,
  val email: String? = null,
  val address: String = "",
  val activityDescription: String = "",
  val defaultCurrency: CurrencyCode = CurrencyCode.YER,
  val idempotencyKey: String = UUID.randomUUID().toString(),
)

data class TenantCreatedResult(
  val tenant: TenantEntity,
  val managerUser: UserEntity,
)

class TenantRepository(
  private val db: WaterSystemDatabase,
) {
  private val tenantDao = db.tenantDao()
  private val userDao = db.userDao()
  private val auditLogDao = db.auditLogDao()
  private val syncOutboxDao = db.syncOutboxDao()

  fun observeVisibleTenants(actor: ActorContext): Flow<List<TenantEntity>> {
    TenantIsolationGuard.requireActiveSession(actor)
    return if (actor.isDeveloper) {
      tenantDao.observeAllTenants()
    } else {
      tenantDao.observeTenantById(actor.tenantId).map { listOfNotNull(it) }
    }
  }

  suspend fun getTenantForActor(actor: ActorContext, targetTenantId: String): TenantEntity {
    TenantIsolationGuard.requireTenantAccess(actor, targetTenantId)
    return tenantDao.getTenantById(targetTenantId)
      ?: throw IllegalArgumentException("المؤسسة غير موجودة: $targetTenantId")
  }

  suspend fun createTenantWithManager(
    actor: ActorContext,
    request: CreateTenantRequest,
  ): TenantCreatedResult {
    TenantIsolationGuard.requireDeveloper(actor)
    require(request.code.isNotBlank()) { "رمز المؤسسة مطلوب." }
    require(request.name.isNotBlank()) { "اسم المؤسسة مطلوب." }
    require(request.ownerName.isNotBlank()) { "اسم المدير أو المالك مطلوب." }
    require(request.managerPhone.isNotBlank()) { "رقم هاتف المدير مطلوب." }

    val existingOutbox = syncOutboxDao.getByIdempotencyKey(request.idempotencyKey)
    if (existingOutbox != null) {
      val existingTenant = tenantDao.getTenantById(existingOutbox.tenantId)
      if (existingTenant != null) {
        val existingManager = userDao.getUserByUidAndTenant(existingTenant.managerUid, existingTenant.id)
        if (existingManager != null) {
          return TenantCreatedResult(existingTenant, existingManager)
        }
      }
    }

    if (tenantDao.getTenantByCode(request.code.trim()) != null) {
      throw IllegalArgumentException("رمز المؤسسة مستخدم مسبقًا: ${request.code}")
    }
    if (userDao.getUserByPhone(request.managerPhone.trim()) != null) {
      throw IllegalArgumentException("رقم هاتف المدير مستخدم في حساب آخر.")
    }

    val now = System.currentTimeMillis()
    val tenantId = UUID.randomUUID().toString()
    val managerUid = UUID.randomUUID().toString()

    val tenant =
      TenantEntity(
        id = tenantId,
        code = request.code.trim(),
        name = request.name.trim(),
        ownerName = request.ownerName.trim(),
        managerUid = managerUid,
        phone = request.managerPhone.trim(),
        email = request.email?.trim()?.takeIf { it.isNotEmpty() },
        address = request.address.trim(),
        activityDescription = request.activityDescription.trim(),
        defaultCurrency = request.defaultCurrency.name,
        status = RecordStatus.ACTIVE.name,
        subscriptionPlan = "STANDARD",
        createdAt = now,
        updatedAt = now,
        createdBy = actor.userUid,
        updatedBy = actor.userUid,
      )

    val managerUser =
      UserEntity(
        uid = managerUid,
        tenantId = tenantId,
        fullName = request.ownerName.trim(),
        phone = request.managerPhone.trim(),
        role = UserRole.MANAGER.name,
        assignedWellIdsCsv = "",
        status = RecordStatus.ACTIVE.name,
        createdAt = now,
        updatedAt = now,
        createdBy = actor.userUid,
        updatedBy = actor.userUid,
      )

    val payloadJson =
      JSONObject()
        .put("tenantId", tenant.id)
        .put("code", tenant.code)
        .put("name", tenant.name)
        .put("managerUid", tenant.managerUid)
        .put("defaultCurrency", tenant.defaultCurrency)
        .toString()

    db.withTransaction {
      tenantDao.insertTenant(tenant)
      userDao.insertUser(managerUser)
      auditLogDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = null,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CREATE_TENANT",
          entityType = "Tenant",
          entityId = tenantId,
          previousValuesJson = null,
          newValuesJson = payloadJson,
          reason = "إنشاء مؤسسة جديدة وربط المدير المسؤول",
          source = "LOCAL",
          createdAt = now,
        )
      )
      syncOutboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = null,
          userUid = actor.userUid,
          entityType = "Tenant",
          entityId = tenantId,
          operation = "UPSERT",
          payloadJson = payloadJson,
          idempotencyKey = request.idempotencyKey,
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )
    }

    return TenantCreatedResult(tenant = tenant, managerUser = managerUser)
  }

  suspend fun changeTenantStatus(
    actor: ActorContext,
    targetTenantId: String,
    newStatus: RecordStatus,
    reason: String,
    idempotencyKey: String = UUID.randomUUID().toString(),
  ): TenantEntity {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.TENANTS,
      action = PermissionAction.EDIT,
      targetTenantId = targetTenantId,
    )
    require(reason.isNotBlank()) { "يجب توثيق سبب تغيير حالة المؤسسة." }

    val existing =
      tenantDao.getTenantById(targetTenantId)
        ?: throw IllegalArgumentException("المؤسسة غير موجودة.")

    if (syncOutboxDao.getByIdempotencyKey(idempotencyKey) != null) {
      return existing
    }

    val now = System.currentTimeMillis()
    val updated =
      existing.copy(
        status = newStatus.name,
        updatedAt = now,
        updatedBy = actor.userUid,
      )

    db.withTransaction {
      tenantDao.updateTenant(updated)
      auditLogDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = targetTenantId,
          wellId = null,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CHANGE_TENANT_STATUS",
          entityType = "Tenant",
          entityId = targetTenantId,
          previousValuesJson = JSONObject().put("status", existing.status).toString(),
          newValuesJson = JSONObject().put("status", updated.status).toString(),
          reason = reason.trim(),
          source = "LOCAL",
          createdAt = now,
        )
      )
      syncOutboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = targetTenantId,
          wellId = null,
          userUid = actor.userUid,
          entityType = "Tenant",
          entityId = targetTenantId,
          operation = "STATUS_UPDATE",
          payloadJson = JSONObject().put("status", updated.status).toString(),
          idempotencyKey = idempotencyKey,
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )
    }
    return updated
  }

  suspend fun attemptDeleteTenant(
    actor: ActorContext,
    targetTenantId: String,
  ): Nothing {
    TenantIsolationGuard.requireTenantAccess(actor, targetTenantId)
    val linkedUsers = tenantDao.countLinkedUsers(targetTenantId)
    val linkedWells = tenantDao.countLinkedWells(targetTenantId)
    throw TenantIsolationException(
      "لا يسمح النظام بالحذف النهائي للمؤسسة (المستخدمون المرتبطون: $linkedUsers، الآبار المرتبطة: $linkedWells). استخدم الأرشفة بدل الحذف."
    )
  }
}
