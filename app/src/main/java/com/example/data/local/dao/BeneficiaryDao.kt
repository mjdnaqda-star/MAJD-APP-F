package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.BeneficiaryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BeneficiaryDao {
  @Query("SELECT * FROM beneficiaries WHERE tenantId = :tenantId ORDER BY fullName ASC")
  fun observeBeneficiariesByTenant(tenantId: String): Flow<List<BeneficiaryEntity>>

  @Query("SELECT * FROM beneficiaries WHERE tenantId = :tenantId AND status = 'ACTIVE' ORDER BY fullName ASC")
  suspend fun getActiveBeneficiariesByTenant(tenantId: String): List<BeneficiaryEntity>

  @Query("SELECT * FROM beneficiaries WHERE id = :id AND tenantId = :tenantId LIMIT 1")
  suspend fun getByIdAndTenant(id: String, tenantId: String): BeneficiaryEntity?

  @Query("SELECT * FROM beneficiaries WHERE code = :code AND tenantId = :tenantId LIMIT 1")
  suspend fun getByCodeAndTenant(code: String, tenantId: String): BeneficiaryEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertBeneficiary(beneficiary: BeneficiaryEntity)

  @Update
  suspend fun updateBeneficiary(beneficiary: BeneficiaryEntity)
}
