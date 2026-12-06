package com.example.data.repository

import androidx.room.withTransaction
import com.example.BuildConfig
import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.AttachmentEntity
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.EmployeeTaskEntity
import com.example.data.local.entity.InventoryEntity
import com.example.data.local.entity.MaintenanceEntity
import com.example.data.local.entity.NotificationEntity
import com.example.data.local.entity.SyncOutboxEntity
import com.example.domain.model.DomainModule
import com.example.domain.model.PermissionAction
import com.example.domain.model.RecordStatus
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationGuard
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

data class ReportFilter(
  val wellId: String? = null,
  val beneficiaryId: String? = null,
  val employeeUid: String? = null,
  val currency: String? = null,
  val fromTimestamp: Long? = null,
  val toTimestamp: Long? = null,
)

data class BeneficiaryBalanceSummary(
  val beneficiaryId: String,
  val fullName: String,
  val phone: String,
  val voucherCount: Int,
  val totalBilledByCurrency: Map<String, Double>,
  val totalPaidByCurrency: Map<String, Double>,
  val remainingDebtByCurrency: Map<String, Double>,
)

data class WellPerformanceSummary(
  val wellId: String,
  val wellName: String,
  val operatingType: String,
  val operationCount: Int,
  val deliveryCount: Int,
  val voucherCount: Int,
  val revenueByCurrency: Map<String, Double>,
  val collectedByCurrency: Map<String, Double>,
  val expensesByCurrency: Map<String, Double>,
)

data class ComprehensiveReport(
  val voucherCount: Int,
  val paidVoucherCount: Int,
  val partialVoucherCount: Int,
  val unpaidVoucherCount: Int,
  val cancelledVoucherCount: Int,
  val operationCount: Int,
  val deliveryCount: Int,
  val expenseCount: Int,
  val revenueByCurrency: Map<String, Double>,
  val collectedByCurrency: Map<String, Double>,
  val receivablesByCurrency: Map<String, Double>,
  val expensesByCurrency: Map<String, Double>,
  val netProfitByCurrency: Map<String, Double>,
  val cashboxTotalsByCurrency: Map<String, Double>,
  val wellSummaries: List<WellPerformanceSummary>,
  val beneficiarySummaries: List<BeneficiaryBalanceSummary>,
)

data class DeveloperDiagnosticsSnapshot(
  val applicationId: String,
  val versionName: String,
  val versionCode: Int,
  val dbName: String,
  val dbVersion: Int,
  val tenantCount: Int,
  val totalUsersCount: Int,
  val lastSyncErrorSummary: String?,
  val recentAuditCount: Int,
)

class OperationsSupportAndReportsRepository(
  private val db: WaterSystemDatabase,
  private val financeRepository: FinanceRepository,
) {
  private val supportDao = db.supportAndSystemDao()
  private val wellDao = db.wellDao()
  private val voucherDao = db.voucherDao()
  private val financeDao = db.financeDao()
  private val opDao = db.operationAndDeliveryDao()
  private val beneficiaryDao = db.beneficiaryDao()
  private val tenantDao = db.tenantDao()
  private val userDao = db.userDao()
  private val auditDao = db.auditLogDao()
  private val outboxDao = db.syncOutboxDao()

  fun observeInventory(actor: ActorContext, tenantId: String): Flow<List<InventoryEntity>> {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    return supportDao.observeInventoryByTenant(tenantId)
  }

  fun observeMaintenance(actor: ActorContext, tenantId: String): Flow<List<MaintenanceEntity>> {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    return supportDao.observeMaintenanceByTenant(tenantId)
  }

  fun observeTasks(actor: ActorContext, tenantId: String): Flow<List<EmployeeTaskEntity>> {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    return supportDao.observeTasksByTenant(tenantId).map { tasks ->
      if (actor.role.name in setOf("MANAGER", "DEVELOPER")) {
        tasks
      } else {
        tasks.filter { it.assignedToUid == actor.userUid }
      }
    }
  }

  fun observeNotifications(actor: ActorContext, tenantId: String): Flow<List<NotificationEntity>> {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    return supportDao.observeNotificationsByTenant(tenantId).map { list ->
      list.filter { n ->
        val roleOk = n.targetRole == null || n.targetRole == actor.role.name || actor.isDeveloper
        val userOk = n.targetUserUid == null || n.targetUserUid == actor.userUid
        val wellOk =
          n.wellId == null ||
            actor.assignedWellIds.isEmpty() ||
            n.wellId in actor.assignedWellIds ||
            actor.role.name in setOf("MANAGER", "DEVELOPER", "ACCOUNTANT")
        roleOk && userOk && wellOk
      }
    }
  }

  fun observeAttachments(actor: ActorContext, tenantId: String): Flow<List<AttachmentEntity>> {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    return supportDao.observeAttachmentsByTenant(tenantId)
  }

  fun observeSettings(actor: ActorContext, tenantId: String): Flow<AppSettingsEntity?> {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    return supportDao.observeSettings(tenantId)
  }

  suspend fun createInventoryItem(
    actor: ActorContext,
    tenantId: String,
    wellId: String?,
    itemName: String,
    sku: String,
    unitName: String,
    quantityOnHand: Double,
    reorderThreshold: Double,
    unitCost: Double,
    currency: String,
    supplierName: String = "",
  ): InventoryEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.WELLS, PermissionAction.EDIT, tenantId)
    require(itemName.isNotBlank() && sku.isNotBlank()) { "اسم الصنف ورمزه مطلوبان." }
    require(quantityOnHand >= 0.0 && reorderThreshold >= 0.0 && unitCost >= 0.0) { "القيم الرقمية يجب أن تكون موجبة." }
    val now = System.currentTimeMillis()
    val item =
      InventoryEntity(
        id = UUID.randomUUID().toString(),
        tenantId = tenantId,
        wellId = wellId,
        itemName = itemName.trim(),
        sku = sku.trim(),
        unitName = unitName.trim().ifBlank { "قطعة" },
        quantityOnHand = quantityOnHand,
        reorderThreshold = reorderThreshold,
        unitCost = unitCost,
        currency = currency,
        supplierName = supplierName.trim(),
        status = RecordStatus.ACTIVE.name,
        updatedAt = now,
        createdBy = actor.userUid,
      )
    db.withTransaction {
      supportDao.insertInventoryItem(item)
      if (quantityOnHand <= reorderThreshold) {
        supportDao.insertNotification(
          NotificationEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            wellId = wellId,
            targetRole = "MANAGER",
            category = "LOW_STOCK",
            severity = "WARNING",
            title = "تنبيه نقص مخزون: ${item.itemName}",
            body = "الكمية المتوفرة (${item.quantityOnHand} ${item.unitName}) وصلت أو تقل عن حد التنبيه (${item.reorderThreshold}).",
            createdAt = now,
          )
        )
      }
    }
    return item
  }

  suspend fun adjustInventoryStock(
    actor: ActorContext,
    tenantId: String,
    itemId: String,
    delta: Double,
  ): InventoryEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.WELLS, PermissionAction.EDIT, tenantId)
    val existing = supportDao.getInventoryItem(itemId, tenantId)
      ?: throw IllegalArgumentException("الصنف غير موجود.")
    val newQty = existing.quantityOnHand + delta
    if (newQty < 0.0) {
      throw IllegalStateException("الكمية المصروفة تتجاوز الرصيد المتوفر في المخزون.")
    }
    val now = System.currentTimeMillis()
    val updated = existing.copy(quantityOnHand = newQty, updatedAt = now)
    db.withTransaction {
      supportDao.updateInventoryItem(updated)
      if (newQty <= updated.reorderThreshold) {
        supportDao.insertNotification(
          NotificationEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            wellId = updated.wellId,
            targetRole = "MANAGER",
            category = "LOW_STOCK",
            severity = "WARNING",
            title = "نقص مخزون: ${updated.itemName}",
            body = "الرصيد الحالي ${updated.quantityOnHand} ${updated.unitName} أقل من حد الطلب.",
            createdAt = now,
          )
        )
      }
    }
    return updated
  }

  suspend fun reportMaintenance(
    actor: ActorContext,
    tenantId: String,
    wellId: String,
    title: String,
    issueDescription: String,
    estimatedCost: Double,
    currency: String,
  ): MaintenanceEntity {
    TenantIsolationGuard.requireWellAccess(actor, tenantId, wellId)
    require(title.isNotBlank() && issueDescription.isNotBlank()) { "عنوان ووصف العطل مطلوبان." }
    val now = System.currentTimeMillis()
    val req =
      MaintenanceEntity(
        id = UUID.randomUUID().toString(),
        tenantId = tenantId,
        wellId = wellId,
        title = title.trim(),
        issueDescription = issueDescription.trim(),
        reportedAt = now,
        estimatedCost = estimatedCost,
        currency = currency,
        status = "OPEN",
        createdBy = actor.userUid,
        updatedAt = now,
      )
    db.withTransaction {
      supportDao.insertMaintenance(req)
      supportDao.insertNotification(
        NotificationEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = wellId,
          targetRole = "MANAGER",
          category = "MAINTENANCE_ALERT",
          severity = "WARNING",
          title = "بلاغ صيانة جديد: ${req.title}",
          body = req.issueDescription,
          createdAt = now,
        )
      )
    }
    return req
  }

  suspend fun completeMaintenanceWithCost(
    actor: ActorContext,
    tenantId: String,
    maintenanceId: String,
    actualCost: Double,
    cashboxId: String?,
  ): MaintenanceEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.WELLS, PermissionAction.EDIT, tenantId)
    val existing = supportDao.getMaintenanceById(maintenanceId, tenantId)
      ?: throw IllegalArgumentException("طلب الصيانة غير موجود.")
    var linkedExpenseId: String? = existing.expenseId
    if (actualCost > 0.0 && cashboxId != null) {
      val exp =
        financeRepository.recordExpense(
          actor = actor,
          request = RecordExpenseRequest(
            tenantId = tenantId,
            wellId = existing.wellId,
            cashboxId = cashboxId,
            expenseType = "MAINTENANCE",
            amount = actualCost,
            currency = existing.currency,
            description = "تكلفة صيانة: ${existing.title}",
            idempotencyKey = "maint-exp:${existing.id}",
          ),
        )
      linkedExpenseId = exp.id
    }
    val now = System.currentTimeMillis()
    val updated = existing.copy(
      actualCost = actualCost,
      expenseId = linkedExpenseId,
      status = "COMPLETED",
      updatedAt = now,
    )
    supportDao.updateMaintenance(updated)
    return updated
  }

  suspend fun assignEmployeeTask(
    actor: ActorContext,
    tenantId: String,
    wellId: String?,
    assignedToUid: String,
    title: String,
    description: String,
    priority: String,
    dueDateMillis: Long,
  ): EmployeeTaskEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.USERS, PermissionAction.EDIT, tenantId)
    require(title.isNotBlank()) { "عنوان المهمة مطلوب." }
    val now = System.currentTimeMillis()
    val task =
      EmployeeTaskEntity(
        id = UUID.randomUUID().toString(),
        tenantId = tenantId,
        wellId = wellId,
        assignedToUid = assignedToUid,
        title = title.trim(),
        description = description.trim(),
        priority = priority,
        status = "TODO",
        dueDate = dueDateMillis,
        createdBy = actor.userUid,
        createdAt = now,
        updatedAt = now,
      )
    db.withTransaction {
      supportDao.insertTask(task)
      supportDao.insertNotification(
        NotificationEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = wellId,
          targetUserUid = assignedToUid,
          category = "TASK_ASSIGNED",
          severity = "INFO",
          title = "مهمة جديدة: ${task.title}",
          body = task.description.ifBlank { "تم إسناد مهمة تشغيلية إليك." },
          createdAt = now,
        )
      )
    }
    return task
  }

  suspend fun updateTaskStatus(
    actor: ActorContext,
    tenantId: String,
    taskId: String,
    newStatus: String,
    notes: String = "",
  ): EmployeeTaskEntity {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    val task = supportDao.getTaskById(taskId, tenantId)
      ?: throw IllegalArgumentException("المهمة غير موجودة.")
    val updated = task.copy(
      status = newStatus,
      notes = if (notes.isNotBlank()) notes.trim() else task.notes,
      updatedAt = System.currentTimeMillis(),
    )
    supportDao.updateTask(updated)
    return updated
  }

  suspend fun markNotificationRead(actor: ActorContext, tenantId: String, notificationId: String) {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    supportDao.markNotificationRead(notificationId, tenantId)
  }

  suspend fun registerAttachment(
    actor: ActorContext,
    tenantId: String,
    wellId: String?,
    ownerEntityType: String,
    ownerEntityId: String,
    fileName: String,
    localUri: String,
    mimeType: String,
    sizeBytes: Long,
  ): AttachmentEntity {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    val now = System.currentTimeMillis()
    val attachment =
      AttachmentEntity(
        id = UUID.randomUUID().toString(),
        tenantId = tenantId,
        wellId = wellId,
        ownerEntityType = ownerEntityType,
        ownerEntityId = ownerEntityId,
        fileName = fileName,
        localUri = localUri,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        createdBy = actor.userUid,
        createdAt = now,
      )
    supportDao.insertAttachment(attachment)
    return attachment
  }

  suspend fun updateSettings(
    actor: ActorContext,
    tenantId: String,
    darkThemeEnabled: Boolean,
    requireBiometricForSensitiveOps: Boolean,
    receiptHeaderTitle: String,
    receiptContactPhone: String,
    fontScaleMultiplier: Float,
  ): AppSettingsEntity {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    val existing = supportDao.getSettings(tenantId)
    val now = System.currentTimeMillis()
    val updated =
      (existing ?: AppSettingsEntity(
        id = tenantId,
        tenantId = tenantId,
        updatedAt = now,
        updatedBy = actor.userUid,
      )).copy(
        darkThemeEnabled = darkThemeEnabled,
        requireBiometricForSensitiveOps = requireBiometricForSensitiveOps,
        receiptHeaderTitle = receiptHeaderTitle.trim().ifBlank { "إدارة منظومة المياه" },
        receiptContactPhone = receiptContactPhone.trim(),
        fontScaleMultiplier = fontScaleMultiplier.coerceIn(0.85f, 1.3f),
        updatedAt = now,
        updatedBy = actor.userUid,
      )
    supportDao.upsertSettings(updated)
    return updated
  }

  suspend fun buildComprehensiveReport(
    actor: ActorContext,
    tenantId: String,
    filter: ReportFilter = ReportFilter(),
  ): ComprehensiveReport {
    TenantIsolationGuard.requirePermission(actor, DomainModule.REPORTS, PermissionAction.VIEW, tenantId)

    val allVouchers = voucherDao.observeVouchersByTenant(tenantId).first()
    val allPayments = financeDao.observePaymentsByTenant(tenantId).first()
    val allExpenses = financeDao.observeExpensesByTenant(tenantId).first()
    val allCashboxes = financeDao.observeCashboxesByTenant(tenantId).first()
    val allOps = opDao.observeOperationsByTenant(tenantId).first()
    val allDeliveries = opDao.observeDeliveriesByTenant(tenantId).first()
    val allWells = wellDao.observeWellsByTenant(tenantId).first()
    val allBeneficiaries = beneficiaryDao.observeBeneficiariesByTenant(tenantId).first()

    fun inTimeRange(ts: Long): Boolean {
      val afterFrom = filter.fromTimestamp == null || ts >= filter.fromTimestamp
      val beforeTo = filter.toTimestamp == null || ts <= filter.toTimestamp
      return afterFrom && beforeTo
    }

    val filteredVouchers =
      allVouchers.filter { v ->
        (filter.wellId == null || v.wellId == filter.wellId) &&
          (filter.beneficiaryId == null || v.beneficiaryId == filter.beneficiaryId) &&
          (filter.employeeUid == null || v.createdBy == filter.employeeUid) &&
          (filter.currency == null || v.currency == filter.currency) &&
          inTimeRange(v.createdAt)
      }

    val activeVouchers = filteredVouchers.filter { it.status !in setOf("DRAFT", "CANCELLED") }
    val voucherIdsSet = activeVouchers.map { it.id }.toSet()

    val filteredPayments =
      allPayments.filter { p ->
        !p.isReversed &&
          (filter.wellId == null || p.wellId == filter.wellId) &&
          (filter.beneficiaryId == null || p.beneficiaryId == filter.beneficiaryId) &&
          (filter.employeeUid == null || p.receivedBy == filter.employeeUid) &&
          (filter.currency == null || p.currency == filter.currency) &&
          inTimeRange(p.paidAt) &&
          (filter.beneficiaryId == null || p.voucherId in voucherIdsSet)
      }

    val filteredExpenses =
      allExpenses.filter { e ->
        (filter.wellId == null || e.wellId == filter.wellId) &&
          (filter.employeeUid == null || e.createdBy == filter.employeeUid) &&
          (filter.currency == null || e.currency == filter.currency) &&
          inTimeRange(e.expenseDate)
      }

    val revenueByCurrency = sumByCurrency(activeVouchers.map { it.currency to it.total })
    val collectedByCurrency = sumByCurrency(filteredPayments.map { it.currency to it.amount })
    val receivablesByCurrency = sumByCurrency(activeVouchers.map { it.currency to it.remainingAmount })
    val expensesByCurrency = sumByCurrency(filteredExpenses.map { it.currency to it.amount })

    val allCurrencies = (revenueByCurrency.keys + expensesByCurrency.keys).distinct()
    val netProfitByCurrency =
      allCurrencies.associateWith { curr ->
        val rev = BigDecimal.valueOf(revenueByCurrency[curr] ?: 0.0)
        val exp = BigDecimal.valueOf(expensesByCurrency[curr] ?: 0.0)
        rev.subtract(exp).setScale(2, RoundingMode.HALF_UP).toDouble()
      }

    val cashboxTotalsByCurrency =
      sumByCurrency(
        allCashboxes
          .filter { filter.currency == null || it.currency == filter.currency }
          .map { it.currency to it.balance }
      )

    val filteredOps = allOps.filter { (filter.wellId == null || it.wellId == filter.wellId) && inTimeRange(it.startedAt) }
    val filteredDeliveries = allDeliveries.filter {
      (filter.wellId == null || it.wellId == filter.wellId) &&
        (filter.beneficiaryId == null || it.beneficiaryId == filter.beneficiaryId) &&
        inTimeRange(it.deliveredAt)
    }

    val wellSummaries =
      allWells
        .filter { filter.wellId == null || it.id == filter.wellId }
        .map { w ->
          val wVouchers = activeVouchers.filter { it.wellId == w.id }
          val wPayments = filteredPayments.filter { it.wellId == w.id }
          val wExpenses = filteredExpenses.filter { it.wellId == w.id }
          WellPerformanceSummary(
            wellId = w.id,
            wellName = w.name,
            operatingType = w.operatingSystemType,
            operationCount = filteredOps.count { it.wellId == w.id },
            deliveryCount = filteredDeliveries.count { it.wellId == w.id },
            voucherCount = wVouchers.size,
            revenueByCurrency = sumByCurrency(wVouchers.map { it.currency to it.total }),
            collectedByCurrency = sumByCurrency(wPayments.map { it.currency to it.amount }),
            expensesByCurrency = sumByCurrency(wExpenses.map { it.currency to it.amount }),
          )
        }

    val beneficiarySummaries =
      allBeneficiaries
        .filter { filter.beneficiaryId == null || it.id == filter.beneficiaryId }
        .map { b ->
          val bVouchers = activeVouchers.filter { it.beneficiaryId == b.id }
          BeneficiaryBalanceSummary(
            beneficiaryId = b.id,
            fullName = b.fullName,
            phone = b.phone,
            voucherCount = bVouchers.size,
            totalBilledByCurrency = sumByCurrency(bVouchers.map { it.currency to it.total }),
            totalPaidByCurrency = sumByCurrency(bVouchers.map { it.currency to it.paidAmount }),
            remainingDebtByCurrency = sumByCurrency(bVouchers.map { it.currency to it.remainingAmount }),
          )
        }

    return ComprehensiveReport(
      voucherCount = filteredVouchers.size,
      paidVoucherCount = filteredVouchers.count { it.status == "PAID" },
      partialVoucherCount = filteredVouchers.count { it.status == "PARTIAL" },
      unpaidVoucherCount = filteredVouchers.count { it.status == "UNPAID" },
      cancelledVoucherCount = filteredVouchers.count { it.status == "CANCELLED" },
      operationCount = filteredOps.size,
      deliveryCount = filteredDeliveries.size,
      expenseCount = filteredExpenses.size,
      revenueByCurrency = revenueByCurrency,
      collectedByCurrency = collectedByCurrency,
      receivablesByCurrency = receivablesByCurrency,
      expensesByCurrency = expensesByCurrency,
      netProfitByCurrency = netProfitByCurrency,
      cashboxTotalsByCurrency = cashboxTotalsByCurrency,
      wellSummaries = wellSummaries,
      beneficiarySummaries = beneficiarySummaries,
    )
  }

  suspend fun collectDeveloperDiagnostics(actor: ActorContext): DeveloperDiagnosticsSnapshot {
    TenantIsolationGuard.requireDeveloper(actor)
    val tenants = tenantDao.observeAllTenants().first()
    val usersCount = userDao.countAllUsersForDeveloper()
    val firstTenantId = tenants.firstOrNull()?.id
    val syncState = firstTenantId?.let { supportDao.observeSyncState(it).first() }
    val auditCount = firstTenantId?.let { auditDao.getAuditLogsByTenant(it).size } ?: 0

    return DeveloperDiagnosticsSnapshot(
      applicationId = BuildConfig.APPLICATION_ID,
      versionName = BuildConfig.VERSION_NAME,
      versionCode = BuildConfig.VERSION_CODE,
      dbName = WaterSystemDatabase.DB_NAME,
      dbVersion = WaterSystemDatabase.DB_VERSION,
      tenantCount = tenants.size,
      totalUsersCount = usersCount,
      lastSyncErrorSummary = syncState?.lastErrorMessage,
      recentAuditCount = auditCount,
    )
  }

  private fun sumByCurrency(pairs: List<Pair<String, Double>>): Map<String, Double> {
    val map = linkedMapOf<String, BigDecimal>()
    pairs.forEach { (curr, amt) ->
      map[curr] = (map[curr] ?: BigDecimal.ZERO).add(BigDecimal.valueOf(amt))
    }
    return map.mapValues { (_, bd) -> bd.setScale(2, RoundingMode.HALF_UP).toDouble() }
  }
}
