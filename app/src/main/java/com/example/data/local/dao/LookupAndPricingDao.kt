package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.LookupOptionEntity
import com.example.data.local.entity.WellPricingEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LookupAndPricingDao {
  @Query("SELECT * FROM lookup_options WHERE tenantId = :tenantId ORDER BY category ASC, createdAt ASC")
  fun observeLookupsByTenant(tenantId: String): Flow<List<LookupOptionEntity>>

  @Query("SELECT * FROM lookup_options WHERE tenantId = :tenantId AND category = :category ORDER BY createdAt ASC")
  fun observeLookupsByCategory(tenantId: String, category: String): Flow<List<LookupOptionEntity>>

  @Query("SELECT * FROM lookup_options WHERE tenantId = :tenantId AND category = :category AND isActive = 1 ORDER BY createdAt ASC")
  suspend fun getActiveLookupsByCategory(tenantId: String, category: String): List<LookupOptionEntity>

  @Query("SELECT * FROM lookup_options WHERE id = :id AND tenantId = :tenantId LIMIT 1")
  suspend fun getLookupByIdAndTenant(id: String, tenantId: String): LookupOptionEntity?

  @Query("SELECT * FROM lookup_options WHERE tenantId = :tenantId AND category = :category AND name = :name LIMIT 1")
  suspend fun getLookupByName(tenantId: String, category: String, name: String): LookupOptionEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertLookup(option: LookupOptionEntity)

  @Update
  suspend fun updateLookup(option: LookupOptionEntity)

  @Query("SELECT COUNT(*) FROM voucher_items WHERE unitOptionId = :optionId AND tenantId = :tenantId")
  suspend fun countVoucherItemsUsingOption(optionId: String, tenantId: String): Int

  @Query("SELECT COUNT(*) FROM wells WHERE tenantId = :tenantId AND (operatingSystemOptionId = :optionId OR calculationMethodOptionId = :optionId)")
  suspend fun countWellsUsingOption(optionId: String, tenantId: String): Int

  @Query("SELECT * FROM well_pricings WHERE tenantId = :tenantId AND wellId = :wellId ORDER BY effectiveFrom DESC")
  fun observePricingsForWell(tenantId: String, wellId: String): Flow<List<WellPricingEntity>>

  @Query("SELECT * FROM well_pricings WHERE tenantId = :tenantId AND wellId = :wellId AND isActive = 1 ORDER BY effectiveFrom DESC")
  suspend fun getActivePricingsForWell(tenantId: String, wellId: String): List<WellPricingEntity>

  @Query("SELECT * FROM well_pricings WHERE tenantId = :tenantId AND isActive = 1 ORDER BY effectiveFrom DESC")
  fun observeAllActivePricingsByTenant(tenantId: String): Flow<List<WellPricingEntity>>

  @Query("SELECT * FROM well_pricings WHERE id = :id AND tenantId = :tenantId LIMIT 1")
  suspend fun getPricingByIdAndTenant(id: String, tenantId: String): WellPricingEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertPricing(pricing: WellPricingEntity)

  @Update
  suspend fun updatePricing(pricing: WellPricingEntity)
}
