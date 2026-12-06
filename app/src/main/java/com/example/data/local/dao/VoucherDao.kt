package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.VoucherEntity
import com.example.data.local.entity.VoucherItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VoucherDao {
  @Query("SELECT * FROM vouchers WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  fun observeVouchersByTenant(tenantId: String): Flow<List<VoucherEntity>>

  @Query("SELECT * FROM vouchers WHERE tenantId = :tenantId AND beneficiaryId = :beneficiaryId ORDER BY createdAt DESC")
  fun observeVouchersForBeneficiary(tenantId: String, beneficiaryId: String): Flow<List<VoucherEntity>>

  @Query("SELECT * FROM vouchers WHERE id = :voucherId AND tenantId = :tenantId LIMIT 1")
  suspend fun getVoucherByIdAndTenant(voucherId: String, tenantId: String): VoucherEntity?

  @Query("SELECT * FROM vouchers WHERE voucherNumber = :voucherNumber LIMIT 1")
  suspend fun getVoucherByNumber(voucherNumber: String): VoucherEntity?

  @Query("SELECT * FROM vouchers WHERE idempotencyKey = :idempotencyKey LIMIT 1")
  suspend fun getVoucherByIdempotencyKey(idempotencyKey: String): VoucherEntity?

  @Query("SELECT COUNT(*) FROM vouchers WHERE voucherNumber LIKE :prefix || '%'")
  suspend fun countVouchersWithPrefix(prefix: String): Int

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertVoucher(voucher: VoucherEntity)

  @Update
  suspend fun updateVoucher(voucher: VoucherEntity)

  @Query("SELECT * FROM voucher_items WHERE voucherId = :voucherId AND tenantId = :tenantId ORDER BY createdAt ASC")
  fun observeItemsForVoucher(voucherId: String, tenantId: String): Flow<List<VoucherItemEntity>>

  @Query("SELECT * FROM voucher_items WHERE voucherId = :voucherId AND tenantId = :tenantId ORDER BY createdAt ASC")
  suspend fun getItemsForVoucher(voucherId: String, tenantId: String): List<VoucherItemEntity>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertVoucherItems(items: List<VoucherItemEntity>)
}
