package com.example.domain.security

import com.example.domain.model.DomainModule
import com.example.domain.model.PermissionAction
import com.example.domain.model.UserRole

object TenantIsolationGuard {

  fun requireActiveSession(actor: ActorContext) {
    if (!actor.isSessionActive || actor.userUid.isBlank()) {
      throw TenantIsolationException("الجلسة غير نشطة أو المستخدم غير مصرح له.")
    }
    if (!actor.isDeveloper && actor.tenantId.isBlank()) {
      throw TenantIsolationException("لا يمكن تنفيذ العملية دون ارتباط صريح بمؤسسة.")
    }
  }

  fun requireDeveloper(actor: ActorContext) {
    requireActiveSession(actor)
    if (!actor.isDeveloper) {
      throw TenantIsolationException("هذه العملية محصورة بصلاحيات المطور فقط.")
    }
  }

  fun requireTenantAccess(actor: ActorContext, targetTenantId: String) {
    requireActiveSession(actor)
    if (targetTenantId.isBlank()) {
      throw TenantIsolationException("معرّف المؤسسة المستهدفة غير صالح.")
    }
    if (!actor.isDeveloper && actor.tenantId != targetTenantId) {
      throw TenantIsolationException(
        "تم رفض الوصول: لا يملك المستخدم (${actor.userUid}) صلاحية الوصول إلى بيانات مؤسسة أخرى ($targetTenantId)."
      )
    }
  }

  fun requireWellAccess(
    actor: ActorContext,
    wellTenantId: String,
    wellId: String,
  ) {
    requireTenantAccess(actor, wellTenantId)
    if (wellId.isBlank()) {
      throw TenantIsolationException("معرّف البئر غير صالح.")
    }
    if (actor.role == UserRole.WORKER && actor.assignedWellIds.isNotEmpty() && wellId !in actor.assignedWellIds) {
      throw TenantIsolationException(
        "تم رفض الوصول: العامل غير مصرح له بالوصول إلى هذا البئر ($wellId)."
      )
    }
  }

  fun requirePermission(
    actor: ActorContext,
    module: DomainModule,
    action: PermissionAction,
    targetTenantId: String,
  ) {
    requireTenantAccess(actor, targetTenantId)
    val allowed =
      when (actor.role) {
        UserRole.DEVELOPER -> true
        UserRole.MANAGER ->
          module != DomainModule.DEVELOPER_CENTER &&
            !(module == DomainModule.TENANTS && action == PermissionAction.ADD)
        UserRole.ACCOUNTANT ->
          when (module) {
            DomainModule.VOUCHERS,
            DomainModule.PAYMENTS,
            DomainModule.CASHBOXES,
            DomainModule.EXPENSES,
            DomainModule.REPORTS -> action in setOf(
              PermissionAction.VIEW,
              PermissionAction.ADD,
              PermissionAction.COLLECT,
              PermissionAction.PRINT,
              PermissionAction.SHARE,
            )
            DomainModule.WELLS,
            DomainModule.AUDIT -> action == PermissionAction.VIEW
            else -> false
          }
        UserRole.WORKER ->
          when (module) {
            DomainModule.WELLS -> action == PermissionAction.VIEW
            DomainModule.OPERATIONS,
            DomainModule.DELIVERIES -> action in setOf(PermissionAction.VIEW, PermissionAction.ADD, PermissionAction.EDIT)
            DomainModule.VOUCHERS -> action in setOf(PermissionAction.VIEW, PermissionAction.ADD, PermissionAction.PRINT, PermissionAction.SHARE)
            else -> false
          }
      }
    if (!allowed) {
      throw TenantIsolationException(
        "صلاحية غير كافية: الدور ${actor.role.arabicLabel} لا يملك إجراء $action على $module."
      )
    }
  }
}
