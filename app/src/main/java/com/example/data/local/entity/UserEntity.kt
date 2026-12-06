package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "users",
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
    Index(value = ["phone"], unique = true),
    Index(value = ["tenantId", "role"]),
  ],
)
data class UserEntity(
  @PrimaryKey val uid: String,
  val tenantId: String,
  val fullName: String,
  val phone: String,
  val role: String,
  val assignedWellIdsCsv: String = "",
  val status: String = "ACTIVE",
  val createdAt: Long,
  val updatedAt: Long,
  val createdBy: String,
  val updatedBy: String,
  val passwordHash: String = "",
  val passwordSalt: String = "",
  val permissionsCsv: String = "",
  val isBiometricEnabled: Boolean = false,
)
