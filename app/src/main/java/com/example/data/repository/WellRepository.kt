package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.SyncOutboxEntity
import com.example.data.local.entity.WellEntity
import com.example.domain.model.CalculationMethodType
import com.example.domain.model.DomainModule
import com.example.domain.model.PermissionAction
import com.example.domain.model.RecordStatus
import com.example.domain.model.UserRole
import com.example.domain.model.WellOperatingType
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationGuard
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

data class CreateWellRequest(
  val targetTenantId: String,
  val code: String,
  val name: String,
  val location: String = "",
  val supervisorName: String = "",
  val supervisorPhone: String = "",
  val operatingSystemType: WellOperatingType = WellOperatingType.SOLAR,
  val calculationMethod: CalculationMethodType = CalculationMethodType.TIME,
  val idempotencyKey: String = UUID.randomUUID().toString(),
)

class WellRepository(
  private val db: WaterSystemDatabase,
) {
  private val tenantDao = db.tenantDao()
  private val wellDao = db.wellDao()
  private val auditLogDao = db.auditLogDao()
  private val syncOutboxDao = db.syncOutboxDao()

  fun observeWells(actor: ActorContext, targetTenantId: String): Flow<List<WellEntity>> {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.WELLS,
      action = PermissionAction.VIEW,
      targetTenantId = targetTenantId,
    )
    return wellDao.observeWellsByTenant(targetTenantId).map { wells ->
      if (actor.role == UserRole.WORKER && actor.assignedWellIds.isNotEmpty()) {
        wells.filter { it.id in actor.assignedWellIds }
      } else {
        wells
      }
    }
  }

  fun observeActiveWellCount(actor: ActorContext, targetTenantId: String): Flow<Int> {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.WELLS,
      action = PermissionAction.VIEW,
      targetTenantId = targetTenantId,
    )
    return wellDao.observeActiveWellCount(targetTenantId)
  }

  suspend fun getWellForActor(
    actor: ActorContext,
    wellId: String,
    targetTenantId: String,
  ): WellEntity {
    TenantIsolationGuard.requireWellAccess(actor, targetTenantId, wellId)
    return wellDao.getWellByIdAndTenant(wellId, targetTenantId)
      ?: throw IllegalArgumentException("البئر غير موجود ضمن هذه المؤسسة.")
  }

  suspend fun createWell(
    actor: ActorContext,
    request: CreateWellRequest,
  ): WellEntity {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.WELLS,
      action = PermissionAction.ADD,
      targetTenantId = request.targetTenantId,
    )
    require(request.code.isNotBlank()) { "رمز البئر مطلوب." }
    require(request.name.isNotBlank()) { "اسم البئر مطلوب." }

    val existingOutbox = syncOutboxDao.getByIdempotencyKey(request.idempotencyKey)
    if (existingOutbox != null) {
      wellDao.getWellByIdAndTenant(existingOutbox.entityId, request.targetTenantId)?.let { return it }
    }

    val tenant =
      tenantDao.getTenantById(request.targetTenantId)
        ?: throw IllegalArgumentException("لا يمكن إنشاء بئر لمؤسسة غير موجودة.")

    if (wellDao.getWellByCodeAndTenant(request.code.trim(), request.targetTenantId) != null) {
      throw IllegalArgumentException("رمز البئر مسجل مسبقًا في هذه المؤسسة: ${request.code}")
    }

    val now = System.currentTimeMillis()
    val wellId = UUID.randomUUID().toString()
    val well =
      WellEntity(
        id = wellId,
        tenantId = tenant.id,
        managerUid = tenant.managerUid,
        code = request.code.trim(),
        name = request.name.trim(),
        location = request.location.trim(),
        supervisorName = request.supervisorName.trim(),
        supervisorPhone = request.supervisorPhone.trim(),
        operatingSystemType = request.operatingSystemType.name,
        calculationMethod = request.calculationMethod.name,
        status = RecordStatus.ACTIVE.name,
        createdAt = now,
        updatedAt = now,
        createdBy = actor.userUid,
        updatedBy = actor.userUid,
      )

    val payloadJson =
      JSONObject()
        .put("wellId", well.id)
        .put("tenantId", well.tenantId)
        .put("code", well.code)
        .put("name", well.name)
        .put("operatingSystemType", well.operatingSystemType)
        .put("calculationMethod", well.calculationMethod)
        .toString()

    db.withTransaction {
      wellDao.insertWell(well)
      auditLogDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenant.id,
          wellId = well.id,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CREATE_WELL",
          entityType = "Well",
          entityId = well.id,
          previousValuesJson = null,
          newValuesJson = payloadJson,
          reason = "إضافة بئر جديد للمؤسسة",
          source = "LOCAL",
          createdAt = now,
        )
      )
      syncOutboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenant.id,
          wellId = well.id,
          userUid = actor.userUid,
          entityType = "Well",
          entityId = well.id,
          operation = "UPSERT",
          payloadJson = payloadJson,
          idempotencyKey = request.idempotencyKey,
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )
    }
    return well
  }

  suspend fun changeWellStatus(
    actor: ActorContext,
    targetTenantId: String,
    wellId: String,
    newStatus: RecordStatus,
    reason: String,
    idempotencyKey: String = UUID.randomUUID().toString(),
  ): WellEntity {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.WELLS,
      action = PermissionAction.EDIT,
      targetTenantId = targetTenantId,
    )
    require(reason.isNotBlank()) { "يجب توثيق سبب تعديل حالة البئر." }
    val existing =
      wellDao.getWellByIdAndTenant(wellId, targetTenantId)
        ?: throw IllegalArgumentException("البئر غير موجود في هذه المؤسسة.")
    if (syncOutboxDao.getByIdempotencyKey(idempotencyKey) != null) return existing

    val now = System.currentTimeMillis()
    val updated = existing.copy(status = newStatus.name, updatedAt = now, updatedBy = actor.userUid)

    db.withTransaction {
      wellDao.updateWell(updated)
      auditLogDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = targetTenantId,
          wellId = wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CHANGE_WELL_STATUS",
          entityType = "Well",
          entityId = wellId,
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
          wellId = wellId,
          userUid = actor.userUid,
          entityType = "Well",
          entityId = wellId,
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

  suspend fun updateWellDetails(
    actor: ActorContext,
    targetTenantId: String,
    wellId: String,
    name: String,
    location: String,
    supervisorName: String,
    supervisorPhone: String,
    operatingSystemType: WellOperatingType,
    calculationMethod: CalculationMethodType,
  ): WellEntity {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.WELLS,
      action = PermissionAction.EDIT,
      targetTenantId = targetTenantId,
    )
    require(name.isNotBlank()) { "اسم البئر مطلوب." }
    val existing =
      wellDao.getWellByIdAndTenant(wellId, targetTenantId)
        ?: throw IllegalArgumentException("البئر غير موجود في هذه المؤسسة.")

    val now = System.currentTimeMillis()
    val updated =
      existing.copy(
        name = name.trim(),
        location = location.trim(),
        supervisorName = supervisorName.trim(),
        supervisorPhone = supervisorPhone.trim(),
        operatingSystemType = operatingSystemType.name,
        calculationMethod = calculationMethod.name,
        updatedAt = now,
        updatedBy = actor.userUid,
      )
    db.withTransaction {
      wellDao.updateWell(updated)
      auditLogDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = targetTenantId,
          wellId = wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "UPDATE_WELL",
          entityType = "Well",
          entityId = wellId,
          previousValuesJson = JSONObject().put("name", existing.name).put("operatingSystemType", existing.operatingSystemType).toString(),
          newValuesJson = JSONObject().put("name", updated.name).put("operatingSystemType", updated.operatingSystemType).toString(),
          reason = "تحديث بيانات ونظام البئر",
          source = "LOCAL",
          createdAt = now,
        )
      )
      syncOutboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = targetTenantId,
          wellId = wellId,
          userUid = actor.userUid,
          entityType = "Well",
          entityId = wellId,
          operation = "UPSERT",
          payloadJson = JSONObject().put("wellId", wellId).put("name", updated.name).toString(),
          idempotencyKey = "well-upd:$wellId:$now",
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )
    }
    return updated
  }
}
