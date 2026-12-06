package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "wells",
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
    Index(value = ["tenantId", "code"], unique = true),
    Index(value = ["managerUid"]),
  ],
)
data class WellEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val managerUid: String,
  val code: String,
  val name: String,
  val location: String = "",
  val supervisorName: String = "",
  val supervisorPhone: String = "",
  val operatingSystemType: String = "SOLAR",
  val calculationMethod: String = "TIME",
  val status: String = "ACTIVE",
  val createdAt: Long,
  val updatedAt: Long,
  val createdBy: String,
  val updatedBy: String,
  val defaultCurrency: String = "YER",
  val operatingSystemOptionId: String? = null,
  val calculationMethodOptionId: String? = null,
)
