package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.CashboxEntity
import com.example.data.local.entity.CashboxTransactionEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.PaymentEntity
import com.example.data.local.entity.SettlementEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FinanceDao {
  @Query("SELECT * FROM cashboxes WHERE tenantId = :tenantId ORDER BY createdAt ASC")
  fun observeCashboxesByTenant(tenantId: String): Flow<List<CashboxEntity>>

  @Query("SELECT * FROM cashboxes WHERE id = :cashboxId AND tenantId = :tenantId LIMIT 1")
  suspend fun getCashboxByIdAndTenant(cashboxId: String, tenantId: String): CashboxEntity?

  @Query("SELECT * FROM cashboxes WHERE tenantId = :tenantId AND code = :code LIMIT 1")
  suspend fun getCashboxByCodeAndTenant(tenantId: String, code: String): CashboxEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertCashbox(cashbox: CashboxEntity)

  @Update
  suspend fun updateCashbox(cashbox: CashboxEntity)

  @Query("SELECT * FROM cashbox_transactions WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  fun observeCashboxTransactionsByTenant(tenantId: String): Flow<List<CashboxTransactionEntity>>

  @Query("SELECT * FROM cashbox_transactions WHERE cashboxId = :cashboxId AND tenantId = :tenantId ORDER BY createdAt DESC")
  fun observeTransactionsForCashbox(cashboxId: String, tenantId: String): Flow<List<CashboxTransactionEntity>>

  @Query("SELECT * FROM cashbox_transactions WHERE idempotencyKey = :key LIMIT 1")
  suspend fun getCashboxTxByIdempotency(key: String): CashboxTransactionEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertCashboxTransaction(tx: CashboxTransactionEntity)

  @Query("SELECT * FROM payments WHERE tenantId = :tenantId ORDER BY paidAt DESC")
  fun observePaymentsByTenant(tenantId: String): Flow<List<PaymentEntity>>

  @Query("SELECT * FROM payments WHERE voucherId = :voucherId AND tenantId = :tenantId ORDER BY paidAt DESC")
  fun observePaymentsForVoucher(voucherId: String, tenantId: String): Flow<List<PaymentEntity>>

  @Query("SELECT * FROM payments WHERE voucherId = :voucherId AND tenantId = :tenantId")
  suspend fun getPaymentsForVoucher(voucherId: String, tenantId: String): List<PaymentEntity>

  @Query("SELECT * FROM payments WHERE id = :paymentId AND tenantId = :tenantId LIMIT 1")
  suspend fun getPaymentByIdAndTenant(paymentId: String, tenantId: String): PaymentEntity?

  @Query("SELECT * FROM payments WHERE idempotencyKey = :key LIMIT 1")
  suspend fun getPaymentByIdempotency(key: String): PaymentEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertPayment(payment: PaymentEntity)

  @Update
  suspend fun updatePayment(payment: PaymentEntity)

  @Query("SELECT * FROM settlements WHERE voucherId = :voucherId AND tenantId = :tenantId ORDER BY createdAt DESC")
  fun observeSettlementsForVoucher(voucherId: String, tenantId: String): Flow<List<SettlementEntity>>

  @Query("SELECT * FROM settlements WHERE voucherId = :voucherId AND tenantId = :tenantId")
  suspend fun getSettlementsForVoucher(voucherId: String, tenantId: String): List<SettlementEntity>

  @Query("SELECT * FROM settlements WHERE idempotencyKey = :key LIMIT 1")
  suspend fun getSettlementByIdempotency(key: String): SettlementEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertSettlement(settlement: SettlementEntity)

  @Query("SELECT * FROM expenses WHERE tenantId = :tenantId ORDER BY expenseDate DESC")
  fun observeExpensesByTenant(tenantId: String): Flow<List<ExpenseEntity>>

  @Query("SELECT * FROM expenses WHERE idempotencyKey = :key LIMIT 1")
  suspend fun getExpenseByIdempotency(key: String): ExpenseEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertExpense(expense: ExpenseEntity)
}
