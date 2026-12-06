package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.SyncOutboxEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncOutboxDao {
  @Query("SELECT * FROM sync_outbox WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  fun observeOutboxByTenant(tenantId: String): Flow<List<SyncOutboxEntity>>

  @Query("SELECT * FROM sync_outbox WHERE tenantId = :tenantId AND status = 'PENDING' ORDER BY createdAt ASC")
  suspend fun getPendingOutboxByTenant(tenantId: String): List<SyncOutboxEntity>

  @Query("SELECT COUNT(*) FROM sync_outbox WHERE tenantId = :tenantId AND status = 'PENDING'")
  fun observePendingCountByTenant(tenantId: String): Flow<Int>

  @Query("SELECT * FROM sync_outbox WHERE idempotencyKey = :idempotencyKey LIMIT 1")
  suspend fun getByIdempotencyKey(idempotencyKey: String): SyncOutboxEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertOutbox(entry: SyncOutboxEntity)

  @Query("UPDATE sync_outbox SET status = :status, retryCount = :retryCount, lastError = :lastError, updatedAt = :updatedAt WHERE id = :id AND tenantId = :tenantId")
  suspend fun updateOutboxStatus(
    id: String,
    tenantId: String,
    status: String,
    retryCount: Int,
    lastError: String?,
    updatedAt: Long,
  )
}
