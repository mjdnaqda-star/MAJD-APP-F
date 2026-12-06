package com.example.domain.security

import com.example.domain.model.UserRole

data class ActorContext(
  val userUid: String,
  val tenantId: String,
  val role: UserRole,
  val fullName: String,
  val assignedWellIds: Set<String> = emptySet(),
  val isSessionActive: Boolean = true,
) {
  val isDeveloper: Boolean
    get() = role == UserRole.DEVELOPER
}

class TenantIsolationException(message: String) : SecurityException(message)
