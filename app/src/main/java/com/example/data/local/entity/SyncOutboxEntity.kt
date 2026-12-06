package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "sync_outbox",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [
    Index(value = ["tenantId", "status"]),
    Index(value = ["idempotencyKey"], unique = true),
  ],
)
data class SyncOutboxEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String? = null,
  val userUid: String,
  val entityType: String,
  val entityId: String,
  val operation: String,
  val payloadJson: String,
  val idempotencyKey: String,
  val status: String = "PENDING",
  val retryCount: Int = 0,
  val lastError: String? = null,
  val createdAt: Long,
  val updatedAt: Long,
)
