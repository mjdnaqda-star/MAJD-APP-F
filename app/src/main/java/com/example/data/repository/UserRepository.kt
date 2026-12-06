package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.SyncOutboxEntity
import com.example.data.local.entity.UserEntity
import com.example.domain.model.DomainModule
import com.example.domain.model.PermissionAction
import com.example.domain.model.RecordStatus
import com.example.domain.model.UserRole
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationException
import com.example.domain.security.TenantIsolationGuard
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

data class CreateEmployeeRequest(
  val targetTenantId: String,
  val fullName: String,
  val phone: String,
  val role: UserRole,
  val assignedWellIds: Set<String> = emptySet(),
  val idempotencyKey: String = UUID.randomUUID().toString(),
)

class UserRepository(
  private val db: WaterSystemDatabase,
) {
  private val tenantDao = db.tenantDao()
  private val userDao = db.userDao()
  private val wellDao = db.wellDao()
  private val auditLogDao = db.auditLogDao()
  private val syncOutboxDao = db.syncOutboxDao()

  fun observeTenantUsers(actor: ActorContext, targetTenantId: String): Flow<List<UserEntity>> {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.USERS,
      action = PermissionAction.VIEW,
      targetTenantId = targetTenantId,
    )
    return userDao.observeUsersByTenant(targetTenantId)
  }

  fun observeActiveUserCount(actor: ActorContext, targetTenantId: String): Flow<Int> {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.USERS,
      action = PermissionAction.VIEW,
      targetTenantId = targetTenantId,
    )
    return userDao.observeActiveUserCount(targetTenantId)
  }

  suspend fun getUserForActor(
    actor: ActorContext,
    userUid: String,
    targetTenantId: String,
  ): UserEntity {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.USERS,
      action = PermissionAction.VIEW,
      targetTenantId = targetTenantId,
    )
    return userDao.getUserByUidAndTenant(userUid, targetTenantId)
      ?: throw IllegalArgumentException("المستخدم غير موجود ضمن هذه المؤسسة.")
  }

  suspend fun createEmployee(
    actor: ActorContext,
    request: CreateEmployeeRequest,
  ): UserEntity {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.USERS,
      action = PermissionAction.ADD,
      targetTenantId = request.targetTenantId,
    )
    if (request.role == UserRole.DEVELOPER && !actor.isDeveloper) {
      throw TenantIsolationException("لا يمكن تعيين دور المطور من داخل إدارة المؤسسة.")
    }
    require(request.fullName.isNotBlank()) { "الاسم الكامل للموظف مطلوب." }
    require(request.phone.isNotBlank()) { "رقم هاتف الموظف مطلوب." }

    val existingOutbox = syncOutboxDao.getByIdempotencyKey(request.idempotencyKey)
    if (existingOutbox != null) {
      userDao.getUserByUidAndTenant(existingOutbox.entityId, request.targetTenantId)?.let { return it }
    }

    tenantDao.getTenantById(request.targetTenantId)
      ?: throw IllegalArgumentException("المؤسسة غير موجودة.")

    if (userDao.getUserByPhone(request.phone.trim()) != null) {
      throw IllegalArgumentException("رقم الهاتف مسجل لحساب آخر.")
    }

    // Verify all assigned wells actually belong to this tenant (no cross-tenant well link!)
    request.assignedWellIds.forEach { wellId ->
      wellDao.getWellByIdAndTenant(wellId, request.targetTenantId)
        ?: throw TenantIsolationException("تم رفض الربط: البئر ($wellId) لا يتبع المؤسسة المستهدفة.")
    }

    val now = System.currentTimeMillis()
    val uid = UUID.randomUUID().toString()
    val user =
      UserEntity(
        uid = uid,
        tenantId = request.targetTenantId,
        fullName = request.fullName.trim(),
        phone = request.phone.trim(),
        role = request.role.name,
        assignedWellIdsCsv = request.assignedWellIds.joinToString(","),
        status = RecordStatus.ACTIVE.name,
        createdAt = now,
        updatedAt = now,
        createdBy = actor.userUid,
        updatedBy = actor.userUid,
      )

    val payloadJson =
      JSONObject()
        .put("uid", user.uid)
        .put("tenantId", user.tenantId)
        .put("fullName", user.fullName)
        .put("role", user.role)
        .toString()

    db.withTransaction {
      userDao.insertUser(user)
      auditLogDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = request.targetTenantId,
          wellId = null,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CREATE_USER",
          entityType = "User",
          entityId = uid,
          previousValuesJson = null,
          newValuesJson = payloadJson,
          reason = "إضافة موظف جديد للمؤسسة",
          source = "LOCAL",
          createdAt = now,
        )
      )
      syncOutboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = request.targetTenantId,
          wellId = null,
          userUid = actor.userUid,
          entityType = "User",
          entityId = uid,
          operation = "UPSERT",
          payloadJson = payloadJson,
          idempotencyKey = request.idempotencyKey,
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )
    }

    return user
  }

  suspend fun updateEmployee(
    actor: ActorContext,
    targetTenantId: String,
    userUid: String,
    fullName: String,
    role: UserRole,
    assignedWellIds: Set<String>,
    status: RecordStatus,
  ): UserEntity {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.USERS,
      action = PermissionAction.EDIT,
      targetTenantId = targetTenantId,
    )
    if (role == UserRole.DEVELOPER && !actor.isDeveloper) {
      throw TenantIsolationException("لا يمكن ترقية موظف إلى دور المطور.")
    }
    require(fullName.isNotBlank()) { "الاسم الكامل مطلوب." }
    val existing =
      userDao.getUserByUidAndTenant(userUid, targetTenantId)
        ?: throw IllegalArgumentException("الموظف غير موجود في هذه المؤسسة.")
    assignedWellIds.forEach { wellId ->
      wellDao.getWellByIdAndTenant(wellId, targetTenantId)
        ?: throw TenantIsolationException("تم رفض الربط: البئر ($wellId) لا يتبع المؤسسة المستهدفة.")
    }

    val now = System.currentTimeMillis()
    val updated =
      existing.copy(
        fullName = fullName.trim(),
        role = role.name,
        assignedWellIdsCsv = assignedWellIds.joinToString(","),
        status = status.name,
        updatedAt = now,
        updatedBy = actor.userUid,
      )
    db.withTransaction {
      userDao.updateUser(updated)
      auditLogDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = targetTenantId,
          wellId = null,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "UPDATE_USER",
          entityType = "User",
          entityId = userUid,
          previousValuesJson = JSONObject().put("role", existing.role).put("status", existing.status).toString(),
          newValuesJson = JSONObject().put("role", updated.role).put("status", updated.status).toString(),
          reason = "تحديث بيانات وصلاحيات الموظف",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return updated
  }
}
