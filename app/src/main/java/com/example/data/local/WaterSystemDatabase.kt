package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.local.dao.AuditLogDao
import com.example.data.local.dao.AuthAndSecurityDao
import com.example.data.local.dao.BeneficiaryDao
import com.example.data.local.dao.FinanceDao
import com.example.data.local.dao.LookupAndPricingDao
import com.example.data.local.dao.OperationAndDeliveryDao
import com.example.data.local.dao.SupportAndSystemDao
import com.example.data.local.dao.SyncOutboxDao
import com.example.data.local.dao.TenantDao
import com.example.data.local.dao.UserDao
import com.example.data.local.dao.VoucherDao
import com.example.data.local.dao.WellDao
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.AttachmentEntity
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.BackupMetadataEntity
import com.example.data.local.entity.BeneficiaryEntity
import com.example.data.local.entity.CashboxEntity
import com.example.data.local.entity.CashboxTransactionEntity
import com.example.data.local.entity.DeliveryEntity
import com.example.data.local.entity.EmployeeTaskEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.FuelEntity
import com.example.data.local.entity.InventoryEntity
import com.example.data.local.entity.InvitationEntity
import com.example.data.local.entity.LookupOptionEntity
import com.example.data.local.entity.MaintenanceEntity
import com.example.data.local.entity.NotificationEntity
import com.example.data.local.entity.OperationEntity
import com.example.data.local.entity.PaymentEntity
import com.example.data.local.entity.SettlementEntity
import com.example.data.local.entity.SyncOutboxEntity
import com.example.data.local.entity.SyncStateEntity
import com.example.data.local.entity.TenantEntity
import com.example.data.local.entity.TrustedDeviceEntity
import com.example.data.local.entity.UserEntity
import com.example.data.local.entity.UserSessionEntity
import com.example.data.local.entity.VoucherEntity
import com.example.data.local.entity.VoucherItemEntity
import com.example.data.local.entity.WellEntity
import com.example.data.local.entity.WellPricingEntity

@Database(
  entities = [
    TenantEntity::class,
    UserEntity::class,
    UserSessionEntity::class,
    TrustedDeviceEntity::class,
    InvitationEntity::class,
    WellEntity::class,
    LookupOptionEntity::class,
    WellPricingEntity::class,
    BeneficiaryEntity::class,
    OperationEntity::class,
    DeliveryEntity::class,
    VoucherEntity::class,
    VoucherItemEntity::class,
    PaymentEntity::class,
    SettlementEntity::class,
    CashboxEntity::class,
    CashboxTransactionEntity::class,
    ExpenseEntity::class,
    FuelEntity::class,
    InventoryEntity::class,
    MaintenanceEntity::class,
    EmployeeTaskEntity::class,
    NotificationEntity::class,
    AttachmentEntity::class,
    AuditLogEntity::class,
    SyncOutboxEntity::class,
    SyncStateEntity::class,
    BackupMetadataEntity::class,
    AppSettingsEntity::class,
  ],
  version = 2,
  exportSchema = false,
)
abstract class WaterSystemDatabase : RoomDatabase() {
  abstract fun tenantDao(): TenantDao

  abstract fun userDao(): UserDao

  abstract fun wellDao(): WellDao

  abstract fun auditLogDao(): AuditLogDao

  abstract fun syncOutboxDao(): SyncOutboxDao

  abstract fun authAndSecurityDao(): AuthAndSecurityDao

  abstract fun lookupAndPricingDao(): LookupAndPricingDao

  abstract fun beneficiaryDao(): BeneficiaryDao

  abstract fun operationAndDeliveryDao(): OperationAndDeliveryDao

  abstract fun voucherDao(): VoucherDao

  abstract fun financeDao(): FinanceDao

  abstract fun supportAndSystemDao(): SupportAndSystemDao

  companion object {
    const val DB_NAME = "water_system_manager.db"
    const val DB_VERSION = 2

    @Volatile private var INSTANCE: WaterSystemDatabase? = null

    fun getInstance(context: Context): WaterSystemDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          WaterSystemDatabase::class.java,
          DB_NAME,
        )
          .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
          .build()
          .also { INSTANCE = it }
      }
    }
  }
}
