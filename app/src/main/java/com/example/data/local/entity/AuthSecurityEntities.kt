package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "user_sessions",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [Index(value = ["tenantId"]), Index(value = ["userUid"])],
)
data class UserSessionEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val userUid: String,
  val deviceId: String,
  val tokenHash: String,
  val isActive: Boolean = true,
  val createdAt: Long,
  val expiresAt: Long,
  val revokedAt: Long? = null,
)

@Entity(
  tableName = "trusted_devices",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [Index(value = ["tenantId"]), Index(value = ["userUid", "deviceFingerprint"], unique = true)],
)
data class TrustedDeviceEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val userUid: String,
  val deviceFingerprint: String,
  val deviceModel: String,
  val status: String = "TRUSTED",
  val lastSeenAt: Long,
  val createdAt: Long,
)

@Entity(
  tableName = "invitations",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [
    Index(value = ["tenantId"]),
    Index(value = ["inviteCode"], unique = true),
    Index(value = ["targetPhone"]),
  ],
)
data class InvitationEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val inviteCode: String,
  val targetPhone: String,
  val targetName: String,
  val role: String,
  val assignedWellIdsCsv: String = "",
  val permissionsCsv: String = "",
  val status: String = "PENDING",
  val createdBy: String,
  val createdAt: Long,
  val expiresAt: Long,
  val usedAt: Long? = null,
  val usedByUid: String? = null,
)
