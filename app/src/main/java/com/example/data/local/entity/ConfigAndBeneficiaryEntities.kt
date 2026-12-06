package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "lookup_options",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [
    Index(value = ["tenantId", "category"]),
    Index(value = ["tenantId", "category", "name"], unique = true),
  ],
)
data class LookupOptionEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String? = null,
  val category: String,
  val name: String,
  val code: String,
  val conversionFactor: Double = 1.0,
  val defaultPrice: Double = 0.0,
  val isActive: Boolean = true,
  val isSystemDefault: Boolean = false,
  val createdAt: Long,
  val updatedAt: Long,
  val createdBy: String,
)

@Entity(
  tableName = "well_pricings",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    ),
    ForeignKey(
      entity = WellEntity::class,
      parentColumns = ["id"],
      childColumns = ["wellId"],
      onDelete = ForeignKey.RESTRICT,
    ),
  ],
  indices = [
    Index(value = ["tenantId", "wellId"]),
    Index(value = ["wellId", "unitOptionId"]),
  ],
)
data class WellPricingEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String,
  val unitOptionId: String,
  val unitNameSnapshot: String,
  val methodType: String,
  val unitPrice: Double,
  val currency: String = "YER",
  val effectiveFrom: Long,
  val isActive: Boolean = true,
  val createdAt: Long,
  val createdBy: String,
)

@Entity(
  tableName = "beneficiaries",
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
    Index(value = ["tenantId", "phone"]),
  ],
)
data class BeneficiaryEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String? = null,
  val code: String,
  val fullName: String,
  val phone: String,
  val address: String = "",
  val notes: String = "",
  val status: String = "ACTIVE",
  val createdAt: Long,
  val updatedAt: Long,
  val createdBy: String,
  val updatedBy: String,
)
