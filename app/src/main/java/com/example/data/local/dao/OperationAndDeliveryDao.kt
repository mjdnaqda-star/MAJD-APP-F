package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.DeliveryEntity
import com.example.data.local.entity.OperationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface OperationAndDeliveryDao {
  @Query("SELECT * FROM operations WHERE tenantId = :tenantId ORDER BY startedAt DESC")
  fun observeOperationsByTenant(tenantId: String): Flow<List<OperationEntity>>

  @Query("SELECT * FROM operations WHERE tenantId = :tenantId AND wellId = :wellId AND status = 'RUNNING' LIMIT 1")
  suspend fun getRunningOperationForWell(tenantId: String, wellId: String): OperationEntity?

  @Query("SELECT * FROM operations WHERE id = :id AND tenantId = :tenantId LIMIT 1")
  suspend fun getOperationByIdAndTenant(id: String, tenantId: String): OperationEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertOperation(operation: OperationEntity)

  @Update
  suspend fun updateOperation(operation: OperationEntity)

  @Query("SELECT * FROM deliveries WHERE tenantId = :tenantId ORDER BY deliveredAt DESC")
  fun observeDeliveriesByTenant(tenantId: String): Flow<List<DeliveryEntity>>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertDelivery(delivery: DeliveryEntity)
}
