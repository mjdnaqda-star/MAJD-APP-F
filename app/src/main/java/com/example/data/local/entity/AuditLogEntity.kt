package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "audit_logs",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [
    Index(value = ["tenantId", "createdAt"]),
    Index(value = ["wellId"]),
    Index(value = ["userUid"]),
  ],
)
data class AuditLogEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String? = null,
  val userUid: String,
  val actorRole: String,
  val actionType: String,
  val entityType: String,
  val entityId: String,
  val previousValuesJson: String? = null,
  val newValuesJson: String? = null,
  val reason: String,
  val source: String = "LOCAL",
  val createdAt: Long,
)
