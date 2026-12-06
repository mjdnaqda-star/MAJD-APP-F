package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.WellEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WellDao {
  @Query("SELECT * FROM wells WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  fun observeWellsByTenant(tenantId: String): Flow<List<WellEntity>>

  @Query("SELECT * FROM wells WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  suspend fun getWellsByTenant(tenantId: String): List<WellEntity>

  @Query("SELECT * FROM wells WHERE id = :wellId AND tenantId = :tenantId LIMIT 1")
  suspend fun getWellByIdAndTenant(wellId: String, tenantId: String): WellEntity?

  @Query("SELECT * FROM wells WHERE code = :code AND tenantId = :tenantId LIMIT 1")
  suspend fun getWellByCodeAndTenant(code: String, tenantId: String): WellEntity?

  @Query("SELECT COUNT(*) FROM wells WHERE tenantId = :tenantId")
  fun observeWellCount(tenantId: String): Flow<Int>

  @Query("SELECT COUNT(*) FROM wells WHERE tenantId = :tenantId AND status = 'ACTIVE'")
  fun observeActiveWellCount(tenantId: String): Flow<Int>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertWell(well: WellEntity)

  @Update
  suspend fun updateWell(well: WellEntity)
}
