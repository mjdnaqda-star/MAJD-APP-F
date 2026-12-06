package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.TenantEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TenantDao {
  @Query("SELECT * FROM tenants ORDER BY createdAt DESC")
  fun observeAllTenants(): Flow<List<TenantEntity>>

  @Query("SELECT * FROM tenants ORDER BY createdAt DESC")
  suspend fun getAllTenants(): List<TenantEntity>

  @Query("SELECT * FROM tenants WHERE id = :tenantId LIMIT 1")
  fun observeTenantById(tenantId: String): Flow<TenantEntity?>

  @Query("SELECT * FROM tenants WHERE id = :tenantId LIMIT 1")
  suspend fun getTenantById(tenantId: String): TenantEntity?

  @Query("SELECT * FROM tenants WHERE code = :code LIMIT 1")
  suspend fun getTenantByCode(code: String): TenantEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertTenant(tenant: TenantEntity)

  @Update
  suspend fun updateTenant(tenant: TenantEntity)

  @Query("SELECT COUNT(*) FROM users WHERE tenantId = :tenantId")
  suspend fun countLinkedUsers(tenantId: String): Int

  @Query("SELECT COUNT(*) FROM wells WHERE tenantId = :tenantId")
  suspend fun countLinkedWells(tenantId: String): Int

  @Query("DELETE FROM tenants WHERE id = :tenantId")
  suspend fun unsafeDeleteTenantForConstraintTestOnly(tenantId: String): Int
}
