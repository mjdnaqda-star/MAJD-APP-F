package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.AuditLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AuditLogDao {
  @Query("SELECT * FROM audit_logs WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  fun observeAuditLogsByTenant(tenantId: String): Flow<List<AuditLogEntity>>

  @Query("SELECT * FROM audit_logs WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  suspend fun getAuditLogsByTenant(tenantId: String): List<AuditLogEntity>

  @Query("SELECT COUNT(*) FROM audit_logs WHERE tenantId = :tenantId")
  fun observeAuditCount(tenantId: String): Flow<Int>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertAuditLog(entry: AuditLogEntity)
}
