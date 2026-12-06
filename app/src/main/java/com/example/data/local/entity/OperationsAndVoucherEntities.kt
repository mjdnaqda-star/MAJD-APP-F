package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "operations",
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
  indices = [Index(value = ["tenantId", "wellId"]), Index(value = ["status"])],
)
data class OperationEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String,
  val operatorUid: String,
  val energySource: String,
  val fuelReadingStart: Double? = null,
  val fuelReadingEnd: Double? = null,
  val notes: String = "",
  val status: String = "RUNNING",
  val startedAt: Long,
  val endedAt: Long? = null,
  val createdAt: Long,
  val updatedAt: Long,
  val createdBy: String,
)

@Entity(
  tableName = "deliveries",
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
    ForeignKey(
      entity = BeneficiaryEntity::class,
      parentColumns = ["id"],
      childColumns = ["beneficiaryId"],
      onDelete = ForeignKey.RESTRICT,
    ),
  ],
  indices = [
    Index(value = ["tenantId", "wellId"]),
    Index(value = ["beneficiaryId"]),
    Index(value = ["voucherId"]),
    Index(value = ["operationId"]),
  ],
)
data class DeliveryEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String,
  val operationId: String? = null,
  val beneficiaryId: String,
  val voucherId: String,
  val executorUid: String,
  val deliveredAt: Long,
  val status: String = "DELIVERED",
  val notes: String = "",
  val createdAt: Long,
  val createdBy: String,
)

@Entity(
  tableName = "vouchers",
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
    ForeignKey(
      entity = BeneficiaryEntity::class,
      parentColumns = ["id"],
      childColumns = ["beneficiaryId"],
      onDelete = ForeignKey.RESTRICT,
    ),
  ],
  indices = [
    Index(value = ["voucherNumber"], unique = true),
    Index(value = ["idempotencyKey"], unique = true),
    Index(value = ["tenantId", "wellId"]),
    Index(value = ["tenantId", "beneficiaryId"]),
    Index(value = ["tenantId", "createdAt"]),
  ],
)
data class VoucherEntity(
  @PrimaryKey val id: String,
  val voucherNumber: String,
  val tenantId: String,
  val wellId: String,
  val beneficiaryId: String,
  val operationId: String? = null,
  val createdBy: String,
  val createdByName: String,
  val createdByRole: String,
  val createdAt: Long,
  val updatedAt: Long,
  val wellNameSnapshot: String,
  val wellCodeSnapshot: String,
  val beneficiaryNameSnapshot: String,
  val beneficiaryPhoneSnapshot: String,
  val calculationMethodId: String,
  val calculationMethodNameSnapshot: String,
  val status: String,
  val currency: String,
  val subtotal: Double,
  val adjustmentTotal: Double = 0.0,
  val total: Double,
  val paidAmount: Double,
  val remainingAmount: Double,
  val notes: String = "",
  val idempotencyKey: String,
)

@Entity(
  tableName = "voucher_items",
  foreignKeys = [
    ForeignKey(
      entity = VoucherEntity::class,
      parentColumns = ["id"],
      childColumns = ["voucherId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [Index(value = ["voucherId"]), Index(value = ["tenantId"])],
)
data class VoucherItemEntity(
  @PrimaryKey val id: String,
  val voucherId: String,
  val tenantId: String,
  val wellId: String,
  val itemType: String,
  val unitOptionId: String,
  val unitNameSnapshot: String,
  val quantityOrDuration: Double,
  val conversionFactor: Double,
  val unitPriceSnapshot: Double,
  val currency: String,
  val lineTotal: Double,
  val createdAt: Long,
)
