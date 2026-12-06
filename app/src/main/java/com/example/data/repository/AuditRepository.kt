package com.example.data.repository

import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.SyncOutboxEntity
import com.example.domain.model.DomainModule
import com.example.domain.model.PermissionAction
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationGuard
import kotlinx.coroutines.flow.Flow

class AuditRepository(
  db: WaterSystemDatabase,
) {
  private val auditLogDao = db.auditLogDao()
  private val syncOutboxDao = db.syncOutboxDao()

  fun observeAuditLogs(actor: ActorContext, targetTenantId: String): Flow<List<AuditLogEntity>> {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.AUDIT,
      action = PermissionAction.VIEW,
      targetTenantId = targetTenantId,
    )
    return auditLogDao.observeAuditLogsByTenant(targetTenantId)
  }

  fun observeAuditCount(actor: ActorContext, targetTenantId: String): Flow<Int> {
    TenantIsolationGuard.requirePermission(
      actor = actor,
      module = DomainModule.AUDIT,
      action = PermissionAction.VIEW,
      targetTenantId = targetTenantId,
    )
    return auditLogDao.observeAuditCount(targetTenantId)
  }

  fun observeOutbox(actor: ActorContext, targetTenantId: String): Flow<List<SyncOutboxEntity>> {
    TenantIsolationGuard.requireTenantAccess(actor, targetTenantId)
    return syncOutboxDao.observeOutboxByTenant(targetTenantId)
  }

  fun observePendingOutboxCount(actor: ActorContext, targetTenantId: String): Flow<Int> {
    TenantIsolationGuard.requireTenantAccess(actor, targetTenantId)
    return syncOutboxDao.observePendingCountByTenant(targetTenantId)
  }
}
