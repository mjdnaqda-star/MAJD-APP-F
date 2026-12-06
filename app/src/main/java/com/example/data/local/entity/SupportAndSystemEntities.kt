package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "fuel_records",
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
  indices = [Index(value = ["tenantId", "wellId"]), Index(value = ["idempotencyKey"], unique = true)],
)
data class FuelEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String,
  val cashboxId: String? = null,
  val expenseId: String? = null,
  val fuelType: String,
  val quantityLiters: Double,
  val unitPrice: Double,
  val totalCost: Double,
  val currency: String,
  val supplierName: String = "",
  val consumedLiters: Double = 0.0,
  val readingNotes: String = "",
  val purchasedAt: Long,
  val createdBy: String,
  val createdAt: Long,
  val idempotencyKey: String,
)

@Entity(
  tableName = "inventory_items",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [Index(value = ["tenantId"]), Index(value = ["tenantId", "sku"], unique = true)],
)
data class InventoryEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String? = null,
  val itemName: String,
  val sku: String,
  val unitName: String,
  val quantityOnHand: Double,
  val reorderThreshold: Double,
  val unitCost: Double,
  val currency: String,
  val supplierName: String = "",
  val status: String = "ACTIVE",
  val updatedAt: Long,
  val createdBy: String,
)

@Entity(
  tableName = "maintenance_requests",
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
data class MaintenanceEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String,
  val title: String,
  val issueDescription: String,
  val reportedAt: Long,
  val assignedToUid: String? = null,
  val estimatedCost: Double = 0.0,
  val actualCost: Double = 0.0,
  val currency: String = "YER",
  val expenseId: String? = null,
  val status: String = "OPEN",
  val attachmentId: String? = null,
  val createdBy: String,
  val updatedAt: Long,
)

@Entity(
  tableName = "employee_tasks",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [Index(value = ["tenantId", "assignedToUid"]), Index(value = ["status"])],
)
data class EmployeeTaskEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String? = null,
  val assignedToUid: String,
  val title: String,
  val description: String,
  val priority: String = "MEDIUM",
  val status: String = "TODO",
  val dueDate: Long,
  val notes: String = "",
  val createdBy: String,
  val createdAt: Long,
  val updatedAt: Long,
)

@Entity(
  tableName = "notifications",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [Index(value = ["tenantId", "createdAt"])],
)
data class NotificationEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String? = null,
  val targetRole: String? = null,
  val targetUserUid: String? = null,
  val category: String,
  val severity: String = "INFO",
  val title: String,
  val body: String,
  val isRead: Boolean = false,
  val createdAt: Long,
)

@Entity(
  tableName = "attachments",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [Index(value = ["tenantId", "ownerEntityId"])],
)
data class AttachmentEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val wellId: String? = null,
  val ownerEntityType: String,
  val ownerEntityId: String,
  val fileName: String,
  val localUri: String,
  val mimeType: String,
  val sizeBytes: Long,
  val cloudStoragePath: String? = null,
  val syncStatus: String = "LOCAL_ONLY",
  val createdBy: String,
  val createdAt: Long,
)

@Entity(
  tableName = "sync_states",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
)
data class SyncStateEntity(
  @PrimaryKey val tenantId: String,
  val lastSyncAt: Long? = null,
  val lastSuccessfulSyncAt: Long? = null,
  val pendingCount: Int = 0,
  val failedCount: Int = 0,
  val lastErrorMessage: String? = null,
  val isOnlineVerified: Boolean = false,
)

@Entity(
  tableName = "backup_metadata",
  foreignKeys = [
    ForeignKey(
      entity = TenantEntity::class,
      parentColumns = ["id"],
      childColumns = ["tenantId"],
      onDelete = ForeignKey.RESTRICT,
    )
  ],
  indices = [Index(value = ["tenantId", "createdAt"])],
)
data class BackupMetadataEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val createdBy: String,
  val fileName: String,
  val filePath: String,
  val sizeBytes: Long,
  val attachmentCount: Int,
  val checksumSha256: String,
  val storageLocation: String = "LOCAL",
  val isVerified: Boolean = true,
  val createdAt: Long,
)

@Entity(
  tableName = "app_settings",
  indices = [Index(value = ["tenantId"], unique = true)],
)
data class AppSettingsEntity(
  @PrimaryKey val id: String,
  val tenantId: String,
  val darkThemeEnabled: Boolean = true,
  val biometricLockEnabled: Boolean = false,
  val requireBiometricForSensitiveOps: Boolean = false,
  val receiptHeaderTitle: String = "إدارة منظومة المياه",
  val receiptContactPhone: String = "",
  val fontScaleMultiplier: Float = 1.0f,
  val updatedAt: Long,
  val updatedBy: String,
)
