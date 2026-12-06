package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.BeneficiaryEntity
import com.example.data.local.entity.LookupOptionEntity
import com.example.data.local.entity.OperationEntity
import com.example.data.local.entity.SyncOutboxEntity
import com.example.data.local.entity.WellPricingEntity
import com.example.domain.model.CalculationMethodType
import com.example.domain.model.CurrencyCode
import com.example.domain.model.DomainModule
import com.example.domain.model.PermissionAction
import com.example.domain.model.RecordStatus
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationGuard
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

class WellConfigAndOperationsRepository(
  private val db: WaterSystemDatabase,
) {
  private val lookupDao = db.lookupAndPricingDao()
  private val wellDao = db.wellDao()
  private val beneficiaryDao = db.beneficiaryDao()
  private val opDao = db.operationAndDeliveryDao()
  private val auditDao = db.auditLogDao()
  private val outboxDao = db.syncOutboxDao()

  fun observeLookups(actor: ActorContext, tenantId: String): Flow<List<LookupOptionEntity>> {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    return lookupDao.observeLookupsByTenant(tenantId)
  }

  fun observePricingsForWell(actor: ActorContext, tenantId: String, wellId: String): Flow<List<WellPricingEntity>> {
    TenantIsolationGuard.requireWellAccess(actor, tenantId, wellId)
    return lookupDao.observePricingsForWell(tenantId, wellId)
  }

  fun observeBeneficiaries(actor: ActorContext, tenantId: String): Flow<List<BeneficiaryEntity>> {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    return beneficiaryDao.observeBeneficiariesByTenant(tenantId)
  }

  fun observeOperations(actor: ActorContext, tenantId: String): Flow<List<OperationEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.OPERATIONS, PermissionAction.VIEW, tenantId)
    return opDao.observeOperationsByTenant(tenantId)
  }

  suspend fun addLookupOption(
    actor: ActorContext,
    tenantId: String,
    category: String,
    name: String,
    code: String,
    conversionFactor: Double = 1.0,
    wellId: String? = null,
  ): LookupOptionEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.WELLS, PermissionAction.EDIT, tenantId)
    require(name.isNotBlank()) { "اسم الخيار مطلوب." }
    require(conversionFactor > 0.0) { "معامل التحويل يجب أن يكون أكبر من صفر." }
    if (lookupDao.getLookupByName(tenantId, category, name.trim()) != null) {
      throw IllegalArgumentException("هذا الخيار موجود مسبقًا في القائمة.")
    }
    val now = System.currentTimeMillis()
    val option =
      LookupOptionEntity(
        id = UUID.randomUUID().toString(),
        tenantId = tenantId,
        wellId = wellId,
        category = category,
        name = name.trim(),
        code = code.trim().ifBlank { name.trim().uppercase() },
        conversionFactor = conversionFactor,
        isActive = true,
        isSystemDefault = false,
        createdAt = now,
        updatedAt = now,
        createdBy = actor.userUid,
      )
    db.withTransaction {
      lookupDao.insertLookup(option)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "ADD_LOOKUP_OPTION",
          entityType = "LookupOption",
          entityId = option.id,
          previousValuesJson = null,
          newValuesJson = JSONObject().put("category", category).put("name", option.name).toString(),
          reason = "إضافة خيار قائمة ديناميكية",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return option
  }

  suspend fun toggleLookupOptionActive(
    actor: ActorContext,
    tenantId: String,
    optionId: String,
    isActive: Boolean,
  ): LookupOptionEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.WELLS, PermissionAction.EDIT, tenantId)
    val existing =
      lookupDao.getLookupByIdAndTenant(optionId, tenantId)
        ?: throw IllegalArgumentException("الخيار غير موجود.")
    val now = System.currentTimeMillis()
    val updated = existing.copy(isActive = isActive, updatedAt = now)
    db.withTransaction {
      lookupDao.updateLookup(updated)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = existing.wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = if (isActive) "ENABLE_LOOKUP_OPTION" else "DISABLE_LOOKUP_OPTION",
          entityType = "LookupOption",
          entityId = optionId,
          previousValuesJson = JSONObject().put("isActive", existing.isActive).toString(),
          newValuesJson = JSONObject().put("isActive", isActive).toString(),
          reason = if (isActive) "تفعيل خيار قائمة" else "تعطيل خيار قائمة مع حفظ السندات التاريخية",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return updated
  }

  suspend fun setWellPricing(
    actor: ActorContext,
    tenantId: String,
    wellId: String,
    unitOptionId: String,
    methodType: CalculationMethodType,
    unitPrice: Double,
    currency: CurrencyCode,
  ): WellPricingEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.WELLS, PermissionAction.EDIT, tenantId)
    TenantIsolationGuard.requireWellAccess(actor, tenantId, wellId)
    require(unitPrice >= 0.0) { "السعر يجب أن يكون صفرًا أو أكبر." }

    wellDao.getWellByIdAndTenant(wellId, tenantId)
      ?: throw IllegalArgumentException("البئر غير موجود في هذه المؤسسة.")
    val unitOption =
      lookupDao.getLookupByIdAndTenant(unitOptionId, tenantId)
        ?: throw IllegalArgumentException("الوحدة المختارة غير موجودة.")

    val now = System.currentTimeMillis()
    val pricing =
      WellPricingEntity(
        id = UUID.randomUUID().toString(),
        tenantId = tenantId,
        wellId = wellId,
        unitOptionId = unitOptionId,
        unitNameSnapshot = unitOption.name,
        methodType = methodType.name,
        unitPrice = unitPrice,
        currency = currency.name,
        effectiveFrom = now,
        isActive = true,
        createdAt = now,
        createdBy = actor.userUid,
      )
    db.withTransaction {
      // Deactivate previous pricing for the same well + unit without mutating old vouchers
      val oldPricings = lookupDao.getActivePricingsForWell(tenantId, wellId)
      oldPricings
        .filter { it.unitOptionId == unitOptionId }
        .forEach { lookupDao.updatePricing(it.copy(isActive = false)) }
      lookupDao.insertPricing(pricing)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "SET_WELL_PRICING",
          entityType = "WellPricing",
          entityId = pricing.id,
          previousValuesJson = null,
          newValuesJson = JSONObject().put("unit", unitOption.name).put("price", unitPrice).put("currency", currency.name).toString(),
          reason = "تحديث تعرفة البئر دون المساس بالسندات السابقة",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return pricing
  }

  suspend fun createBeneficiary(
    actor: ActorContext,
    tenantId: String,
    code: String,
    fullName: String,
    phone: String,
    address: String = "",
    notes: String = "",
    wellId: String? = null,
  ): BeneficiaryEntity {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    require(code.isNotBlank()) { "رمز المستفيد مطلوب." }
    require(fullName.isNotBlank()) { "اسم المستفيد مطلوب." }
    require(phone.isNotBlank()) { "رقم هاتف المستفيد مطلوب." }
    if (beneficiaryDao.getByCodeAndTenant(code.trim(), tenantId) != null) {
      throw IllegalArgumentException("رمز المستفيد مستخدم مسبقًا في هذه المؤسسة.")
    }
    if (wellId != null) {
      wellDao.getWellByIdAndTenant(wellId, tenantId)
        ?: throw IllegalArgumentException("البئر المرتبط غير تابع لهذه المؤسسة.")
    }

    val now = System.currentTimeMillis()
    val beneficiary =
      BeneficiaryEntity(
        id = UUID.randomUUID().toString(),
        tenantId = tenantId,
        wellId = wellId,
        code = code.trim(),
        fullName = fullName.trim(),
        phone = phone.trim(),
        address = address.trim(),
        notes = notes.trim(),
        status = RecordStatus.ACTIVE.name,
        createdAt = now,
        updatedAt = now,
        createdBy = actor.userUid,
        updatedBy = actor.userUid,
      )
    db.withTransaction {
      beneficiaryDao.insertBeneficiary(beneficiary)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CREATE_BENEFICIARY",
          entityType = "Beneficiary",
          entityId = beneficiary.id,
          previousValuesJson = null,
          newValuesJson = JSONObject().put("name", beneficiary.fullName).put("phone", beneficiary.phone).toString(),
          reason = "تسجيل مستفيد جديد",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return beneficiary
  }

  suspend fun updateBeneficiary(
    actor: ActorContext,
    tenantId: String,
    beneficiaryId: String,
    fullName: String,
    phone: String,
    address: String,
    notes: String,
    wellId: String?,
    status: RecordStatus,
  ): BeneficiaryEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.WELLS, PermissionAction.EDIT, tenantId)
    require(fullName.isNotBlank() && phone.isNotBlank()) { "الاسم ورقم الهاتف مطلوبان." }
    val existing =
      beneficiaryDao.getByIdAndTenant(beneficiaryId, tenantId)
        ?: throw IllegalArgumentException("المستفيد غير موجود ضمن هذه المؤسسة.")
    if (wellId != null) {
      wellDao.getWellByIdAndTenant(wellId, tenantId)
        ?: throw IllegalArgumentException("البئر المرتبط غير تابع لهذه المؤسسة.")
    }
    val now = System.currentTimeMillis()
    val updated =
      existing.copy(
        fullName = fullName.trim(),
        phone = phone.trim(),
        address = address.trim(),
        notes = notes.trim(),
        wellId = wellId,
        status = status.name,
        updatedAt = now,
        updatedBy = actor.userUid,
      )
    db.withTransaction {
      beneficiaryDao.updateBeneficiary(updated)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "UPDATE_BENEFICIARY",
          entityType = "Beneficiary",
          entityId = beneficiaryId,
          previousValuesJson = JSONObject().put("name", existing.fullName).put("status", existing.status).toString(),
          newValuesJson = JSONObject().put("name", updated.fullName).put("status", updated.status).toString(),
          reason = "تحديث بيانات المستفيد",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return updated
  }

  suspend fun startOperation(
    actor: ActorContext,
    tenantId: String,
    wellId: String,
    energySource: String,
    fuelReadingStart: Double? = null,
    notes: String = "",
  ): OperationEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.OPERATIONS, PermissionAction.ADD, tenantId)
    TenantIsolationGuard.requireWellAccess(actor, tenantId, wellId)

    val well =
      wellDao.getWellByIdAndTenant(wellId, tenantId)
        ?: throw IllegalArgumentException("البئر غير تابع للمؤسسة.")
    if (well.status != RecordStatus.ACTIVE.name) {
      throw IllegalStateException("لا يمكن تشغيل بئر موقوف أو مؤرشف.")
    }
    if (opDao.getRunningOperationForWell(tenantId, wellId) != null) {
      throw IllegalStateException("توجد عملية تشغيل نشطة حاليًا لهذا البئر.")
    }

    val sanitizedFuelStart =
      if (energySource.uppercase() == "SOLAR") null else fuelReadingStart

    val now = System.currentTimeMillis()
    val operation =
      OperationEntity(
        id = UUID.randomUUID().toString(),
        tenantId = tenantId,
        wellId = wellId,
        operatorUid = actor.userUid,
        energySource = energySource,
        fuelReadingStart = sanitizedFuelStart,
        notes = notes.trim(),
        status = "RUNNING",
        startedAt = now,
        createdAt = now,
        updatedAt = now,
        createdBy = actor.userUid,
      )
    db.withTransaction {
      opDao.insertOperation(operation)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "START_OPERATION",
          entityType = "Operation",
          entityId = operation.id,
          previousValuesJson = null,
          newValuesJson = JSONObject().put("wellId", wellId).put("energySource", energySource).toString(),
          reason = "بدء تسجيل دورة تشغيل وضخ",
          source = "LOCAL",
          createdAt = now,
        )
      )
      outboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = wellId,
          userUid = actor.userUid,
          entityType = "Operation",
          entityId = operation.id,
          operation = "START",
          payloadJson = JSONObject().put("id", operation.id).toString(),
          idempotencyKey = "op-start:${operation.id}",
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )
    }
    return operation
  }

  suspend fun finishOperation(
    actor: ActorContext,
    tenantId: String,
    operationId: String,
    fuelReadingEnd: Double? = null,
    notes: String = "",
  ): OperationEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.OPERATIONS, PermissionAction.EDIT, tenantId)
    val existing =
      opDao.getOperationByIdAndTenant(operationId, tenantId)
        ?: throw IllegalArgumentException("عملية التشغيل غير موجودة.")
    if (existing.status != "RUNNING") {
      throw IllegalStateException("العملية منتهية أو ملغاة بالفعل.")
    }
    val now = System.currentTimeMillis()
    val updated =
      existing.copy(
        fuelReadingEnd = if (existing.energySource.uppercase() == "SOLAR") null else fuelReadingEnd,
        notes = if (notes.isNotBlank()) notes.trim() else existing.notes,
        status = "COMPLETED",
        endedAt = now,
        updatedAt = now,
      )
    db.withTransaction {
      opDao.updateOperation(updated)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = existing.wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "FINISH_OPERATION",
          entityType = "Operation",
          entityId = operationId,
          previousValuesJson = JSONObject().put("status", existing.status).toString(),
          newValuesJson = JSONObject().put("status", "COMPLETED").toString(),
          reason = "إنهاء دورة التشغيل والضخ",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return updated
  }
}
