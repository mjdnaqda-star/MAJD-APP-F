package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "cashboxes",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [Index(value = ["tenantId"]), Index(value = ["tenantId", "code"], unique = true)],
)
data class CashboxEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val code: String,
  val name: String,
  val currency: String,
  val balance: Double = 0.0,
  val custodianUid: String,
  val status: String = "ACTIVE",
  val createdAt: Long,
  val updatedAt: Long,
  val createdBy: String,
)

@Entity(
  tableName = "payments",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    ),
    ForeignKey(
      entity = VoucherEntity::class,
      parentColumns = ["id"],
      childColumns = ["voucherId"],
      onDelete = ForeignKey.RESTRICT,
    ),
    ForeignKey(
      entity = CashboxEntity::class,
      parentColumns = ["id"],
      childColumns = ["cashboxId"],
      onDelete = ForeignKey.RESTRICT,
    ),
  ],
  indices = [
    Index(value = ["tenantId", "voucherId"]),
    Index(value = ["tenantId", "beneficiaryId"]),
    Index(value = ["idempotencyKey"], unique = true),
  ],
)
data class PaymentEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String,
  val voucherId: String,
  val beneficiaryId: String,
  val cashboxId: String,
  val receivedBy: String,
  val amount: Double,
  val currency: String,
  val paymentMethod: String = "CASH",
  val referenceNumber: String = "",
  val notes: String = "",
  val paidAt: Long,
  val isReversed: Boolean = false,
  val reversalOfPaymentId: String? = null,
  val idempotencyKey: String,
  val createdAt: Long,
)

@Entity(
  tableName = "settlements",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    ),
    ForeignKey(
      entity = VoucherEntity::class,
      parentColumns = ["id"],
      childColumns = ["voucherId"],
      onDelete = ForeignKey.RESTRICT,
    ),
  ],
  indices = [Index(value = ["tenantId", "voucherId"]), Index(value = ["idempotencyKey"], unique = true)],
)
data class SettlementEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String,
  val voucherId: String,
  val beneficiaryId: String,
  val settlementType: String,
  val amount: Double,
  val currency: String,
  val reason: String,
  val previousTotal: Double,
  val newTotal: Double,
  val createdBy: String,
  val createdAt: Long,
  val idempotencyKey: String,
)

@Entity(
  tableName = "cashbox_transactions",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    ),
    ForeignKey(
      entity = CashboxEntity::class,
      parentColumns = ["id"],
      childColumns = ["cashboxId"],
      onDelete = ForeignKey.RESTRICT,
    ),
  ],
  indices = [Index(value = ["tenantId", "cashboxId"]), Index(value = ["idempotencyKey"], unique = true)],
)
data class CashboxTransactionEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val cashboxId: String,
  val relatedCashboxId: String? = null,
  val transactionType: String,
  val amount: Double,
  val currency: String,
  val referenceType: String,
  val referenceId: String,
  val description: String,
  val createdBy: String,
  val createdAt: Long,
  val idempotencyKey: String,
)

@Entity(
  tableName = "expenses",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    ),
    ForeignKey(
      entity = CashboxEntity::class,
      parentColumns = ["id"],
      childColumns = ["cashboxId"],
      onDelete = ForeignKey.RESTRICT,
    ),
  ],
  indices = [Index(value = ["tenantId", "wellId"]), Index(value = ["idempotencyKey"], unique = true)],
)
data class ExpenseEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String? = null,
  val cashboxId: String,
  val expenseType: String,
  val amount: Double,
  val currency: String,
  val vendorName: String = "",
  val description: String,
  val attachmentId: String? = null,
  val status: String = "APPROVED",
  val expenseDate: Long,
  val createdBy: String,
  val approvedBy: String,
  val createdAt: Long,
  val idempotencyKey: String,
)
