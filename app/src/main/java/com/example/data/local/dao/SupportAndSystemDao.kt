package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.AttachmentEntity
import com.example.data.local.entity.BackupMetadataEntity
import com.example.data.local.entity.EmployeeTaskEntity
import com.example.data.local.entity.FuelEntity
import com.example.data.local.entity.InventoryEntity
import com.example.data.local.entity.MaintenanceEntity
import com.example.data.local.entity.NotificationEntity
import com.example.data.local.entity.SyncStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SupportAndSystemDao {
  @Query("SELECT * FROM fuel_records WHERE tenantId = :tenantId ORDER BY purchasedAt DESC")
  fun observeFuelByTenant(tenantId: String): Flow<List<FuelEntity>>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertFuel(fuel: FuelEntity)

  @Query("SELECT * FROM inventory_items WHERE tenantId = :tenantId ORDER BY itemName ASC")
  fun observeInventoryByTenant(tenantId: String): Flow<List<InventoryEntity>>

  @Query("SELECT * FROM inventory_items WHERE id = :id AND tenantId = :tenantId LIMIT 1")
  suspend fun getInventoryItem(id: String, tenantId: String): InventoryEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertInventoryItem(item: InventoryEntity)

  @Update
  suspend fun updateInventoryItem(item: InventoryEntity)

  @Query("SELECT * FROM maintenance_requests WHERE tenantId = :tenantId ORDER BY reportedAt DESC")
  fun observeMaintenanceByTenant(tenantId: String): Flow<List<MaintenanceEntity>>

  @Query("SELECT * FROM maintenance_requests WHERE id = :id AND tenantId = :tenantId LIMIT 1")
  suspend fun getMaintenanceById(id: String, tenantId: String): MaintenanceEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertMaintenance(request: MaintenanceEntity)

  @Update
  suspend fun updateMaintenance(request: MaintenanceEntity)

  @Query("SELECT * FROM employee_tasks WHERE tenantId = :tenantId ORDER BY dueDate ASC")
  fun observeTasksByTenant(tenantId: String): Flow<List<EmployeeTaskEntity>>

  @Query("SELECT * FROM employee_tasks WHERE id = :id AND tenantId = :tenantId LIMIT 1")
  suspend fun getTaskById(id: String, tenantId: String): EmployeeTaskEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertTask(task: EmployeeTaskEntity)

  @Update
  suspend fun updateTask(task: EmployeeTaskEntity)

  @Query("SELECT * FROM notifications WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  fun observeNotificationsByTenant(tenantId: String): Flow<List<NotificationEntity>>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertNotification(notification: NotificationEntity)

  @Query("UPDATE notifications SET isRead = 1 WHERE id = :id AND tenantId = :tenantId")
  suspend fun markNotificationRead(id: String, tenantId: String)

  @Query("SELECT * FROM attachments WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  fun observeAttachmentsByTenant(tenantId: String): Flow<List<AttachmentEntity>>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertAttachment(attachment: AttachmentEntity)

  @Query("SELECT * FROM sync_states WHERE tenantId = :tenantId LIMIT 1")
  fun observeSyncState(tenantId: String): Flow<SyncStateEntity?>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSyncState(state: SyncStateEntity)

  @Query("SELECT * FROM backup_metadata WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  fun observeBackupsByTenant(tenantId: String): Flow<List<BackupMetadataEntity>>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertBackupMetadata(meta: BackupMetadataEntity)

  @Query("SELECT * FROM app_settings WHERE tenantId = :tenantId LIMIT 1")
  fun observeSettings(tenantId: String): Flow<AppSettingsEntity?>

  @Query("SELECT * FROM app_settings WHERE tenantId = :tenantId LIMIT 1")
  suspend fun getSettings(tenantId: String): AppSettingsEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSettings(settings: AppSettingsEntity)
}
