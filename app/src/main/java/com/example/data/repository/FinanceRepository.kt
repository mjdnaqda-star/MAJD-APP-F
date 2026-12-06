package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.CashboxEntity
import com.example.data.local.entity.CashboxTransactionEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.FuelEntity
import com.example.data.local.entity.PaymentEntity
import com.example.data.local.entity.SyncOutboxEntity
import com.example.domain.model.CurrencyCode
import com.example.domain.model.DomainModule
import com.example.domain.model.PermissionAction
import com.example.domain.model.RecordStatus
import com.example.domain.model.WellOperatingType
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationGuard
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

data class RecordPaymentRequest(
  val tenantId: String,
  val voucherId: String,
  val cashboxId: String,
  val amount: Double,
  val currency: String,
  val paymentMethod: String = "CASH",
  val referenceNumber: String = "",
  val notes: String = "",
  val idempotencyKey: String = UUID.randomUUID().toString(),
)

data class RecordExpenseRequest(
  val tenantId: String,
  val wellId: String? = null,
  val cashboxId: String,
  val expenseType: String,
  val amount: Double,
  val currency: String,
  val vendorName: String = "",
  val description: String,
  val attachmentId: String? = null,
  val idempotencyKey: String = UUID.randomUUID().toString(),
)

data class RecordFuelRequest(
  val tenantId: String,
  val wellId: String,
  val fuelType: String,
  val quantityLiters: Double,
  val unitPrice: Double,
  val currency: String,
  val supplierName: String = "",
  val consumedLiters: Double = 0.0,
  val readingNotes: String = "",
  val deductFromCashboxId: String? = null,
  val idempotencyKey: String = UUID.randomUUID().toString(),
)

class FinanceRepository(
  private val db: WaterSystemDatabase,
) {
  private val tenantDao = db.tenantDao()
  private val wellDao = db.wellDao()
  private val voucherDao = db.voucherDao()
  private val financeDao = db.financeDao()
  private val supportDao = db.supportAndSystemDao()
  private val auditDao = db.auditLogDao()
  private val outboxDao = db.syncOutboxDao()

  fun observeCashboxes(actor: ActorContext, tenantId: String): Flow<List<CashboxEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.CASHBOXES, PermissionAction.VIEW, tenantId)
    return financeDao.observeCashboxesByTenant(tenantId)
  }

  fun observeCashboxTransactions(actor: ActorContext, tenantId: String): Flow<List<CashboxTransactionEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.CASHBOXES, PermissionAction.VIEW, tenantId)
    return financeDao.observeCashboxTransactionsByTenant(tenantId)
  }

  fun observePayments(actor: ActorContext, tenantId: String): Flow<List<PaymentEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.PAYMENTS, PermissionAction.VIEW, tenantId)
    return financeDao.observePaymentsByTenant(tenantId)
  }

  fun observePaymentsForVoucher(actor: ActorContext, tenantId: String, voucherId: String): Flow<List<PaymentEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.PAYMENTS, PermissionAction.VIEW, tenantId)
    return financeDao.observePaymentsForVoucher(voucherId, tenantId)
  }

  fun observeExpenses(actor: ActorContext, tenantId: String): Flow<List<ExpenseEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.EXPENSES, PermissionAction.VIEW, tenantId)
    return financeDao.observeExpensesByTenant(tenantId)
  }

  fun observeFuelRecords(actor: ActorContext, tenantId: String): Flow<List<FuelEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.EXPENSES, PermissionAction.VIEW, tenantId)
    return supportDao.observeFuelByTenant(tenantId)
  }

  // 13-step atomic collection procedure (Section 8.1)
  suspend fun recordPayment(
    actor: ActorContext,
    request: RecordPaymentRequest,
  ): PaymentEntity {
    // 1. Active user & RBAC
    TenantIsolationGuard.requirePermission(actor, DomainModule.PAYMENTS, PermissionAction.COLLECT, request.tenantId)
    // 2. Tenant check
    val tenant =
      tenantDao.getTenantById(request.tenantId)
        ?: throw IllegalArgumentException("المؤسسة غير موجودة.")
    if (tenant.status != RecordStatus.ACTIVE.name) {
      throw IllegalStateException("لا يمكن التحصيل لمؤسسة موقوفة أو مؤرشفة.")
    }
    // 3. Idempotency check
    financeDao.getPaymentByIdempotency(request.idempotencyKey)?.let { return it }

    // 4. Fetch Voucher & check status
    val voucher =
      voucherDao.getVoucherByIdAndTenant(request.voucherId, request.tenantId)
        ?: throw IllegalArgumentException("السند غير موجود ضمن هذه المؤسسة.")
    TenantIsolationGuard.requireWellAccess(actor, request.tenantId, voucher.wellId)
    if (voucher.status in setOf("DRAFT", "CANCELLED", "PAID")) {
      throw IllegalStateException("حالة السند (${voucher.status}) لا تسمح بتسجيل دفعة جديدة.")
    }

    // 5. Positive amount & currency match
    require(request.amount > 0.0) { "مبلغ الدفعة يجب أن يكون أكبر من صفر." }
    require(request.currency == voucher.currency) {
      "عملة الدفعة (${request.currency}) لا تطابق عملة السند (${voucher.currency})."
    }

    // 6. Cashbox verification
    val cashbox =
      financeDao.getCashboxByIdAndTenant(request.cashboxId, request.tenantId)
        ?: throw IllegalArgumentException("الصندوق المستهدف غير موجود.")
    if (cashbox.status != RecordStatus.ACTIVE.name) {
      throw IllegalStateException("الصندوق غير نشط.")
    }
    require(cashbox.currency == voucher.currency) {
      "عملة الصندوق (${cashbox.currency}) لا تطابق عملة السند (${voucher.currency})."
    }

    var createdPayment: PaymentEntity? = null
    val now = System.currentTimeMillis()

    db.withTransaction {
      // 7. Recompute current paid from actual persisted payments (no stale UI assumptions)
      val existingPayments = financeDao.getPaymentsForVoucher(voucher.id, request.tenantId)
      val effectivePaidSoFar =
        existingPayments
          .filter { !it.isReversed }
          .fold(BigDecimal.ZERO) { acc, p -> acc.add(BigDecimal.valueOf(p.amount)) }
          .setScale(2, RoundingMode.HALF_UP)

      val voucherTotalBd = BigDecimal.valueOf(voucher.total).setScale(2, RoundingMode.HALF_UP)
      val currentRemainingBd = voucherTotalBd.subtract(effectivePaidSoFar).setScale(2, RoundingMode.HALF_UP)
      val paymentAmountBd = BigDecimal.valueOf(request.amount).setScale(2, RoundingMode.HALF_UP)

      // 8. Reject overpayment
      if (paymentAmountBd > currentRemainingBd) {
        throw IllegalArgumentException(
          "المبلغ المدخل (${paymentAmountBd.toDouble()}) يتجاوز المتبقي الفعلي على السند (${currentRemainingBd.toDouble()})."
        )
      }

      val newPaidBd = effectivePaidSoFar.add(paymentAmountBd).setScale(2, RoundingMode.HALF_UP)
      val newRemainingBd = voucherTotalBd.subtract(newPaidBd).setScale(2, RoundingMode.HALF_UP)
      val newVoucherStatus = if (newRemainingBd.compareTo(BigDecimal.ZERO) == 0) "PAID" else "PARTIAL"

      val paymentId = UUID.randomUUID().toString()
      val payment =
        PaymentEntity(
          id = paymentId,
          tenantId = request.tenantId,
          wellId = voucher.wellId,
          voucherId = voucher.id,
          beneficiaryId = voucher.beneficiaryId,
          cashboxId = cashbox.id,
          receivedBy = actor.userUid,
          amount = paymentAmountBd.toDouble(),
          currency = voucher.currency,
          paymentMethod = request.paymentMethod,
          referenceNumber = request.referenceNumber.trim().ifBlank { voucher.voucherNumber },
          notes = request.notes.trim(),
          paidAt = now,
          isReversed = false,
          idempotencyKey = request.idempotencyKey,
          createdAt = now,
        )

      // 9. Insert Payment
      financeDao.insertPayment(payment)

      // 10. Update Voucher
      voucherDao.updateVoucher(
        voucher.copy(
          paidAmount = newPaidBd.toDouble(),
          remainingAmount = newRemainingBd.toDouble(),
          status = newVoucherStatus,
          updatedAt = now,
        )
      )

      // 11. CashboxTransaction & balance
      financeDao.insertCashboxTransaction(
        CashboxTransactionEntity(
          id = UUID.randomUUID().toString(),
          tenantId = request.tenantId,
          cashboxId = cashbox.id,
          transactionType = "RECEIPT",
          amount = paymentAmountBd.toDouble(),
          currency = voucher.currency,
          referenceType = "PAYMENT",
          referenceId = paymentId,
          description = "تحصيل سند ${voucher.voucherNumber} - ${voucher.beneficiaryNameSnapshot}",
          createdBy = actor.userUid,
          createdAt = now,
          idempotencyKey = "pay-cbx:${request.idempotencyKey}",
        )
      )
      val newCashboxBalance =
        BigDecimal.valueOf(cashbox.balance).add(paymentAmountBd).setScale(2, RoundingMode.HALF_UP).toDouble()
      financeDao.updateCashbox(cashbox.copy(balance = newCashboxBalance, updatedAt = now))

      // 12. Audit Log
      val payload =
        JSONObject()
          .put("paymentId", paymentId)
          .put("voucherId", voucher.id)
          .put("amount", payment.amount)
          .put("currency", payment.currency)
          .put("newRemaining", newRemainingBd.toDouble())
          .toString()
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = request.tenantId,
          wellId = voucher.wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "RECORD_PAYMENT",
          entityType = "Payment",
          entityId = paymentId,
          previousValuesJson = JSONObject().put("remainingAmount", currentRemainingBd.toDouble()).toString(),
          newValuesJson = payload,
          reason = "تحصيل دفعة مالية ذرية مرتبطة بالسند والصندوق",
          source = "LOCAL",
          createdAt = now,
        )
      )

      // 13. Outbox
      outboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = request.tenantId,
          wellId = voucher.wellId,
          userUid = actor.userUid,
          entityType = "Payment",
          entityId = paymentId,
          operation = "CREATE",
          payloadJson = payload,
          idempotencyKey = "outbox-pay:${request.idempotencyKey}",
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )

      createdPayment = payment
    }

    return createdPayment!!
  }

  suspend fun createCashbox(
    actor: ActorContext,
    tenantId: String,
    code: String,
    name: String,
    currency: CurrencyCode,
    openingBalance: Double = 0.0,
  ): CashboxEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.CASHBOXES, PermissionAction.ADD, tenantId)
    require(code.isNotBlank()) { "رمز الصندوق مطلوب." }
    require(name.isNotBlank()) { "اسم الصندوق مطلوب." }
    require(openingBalance >= 0.0) { "الرصيد الافتتاحي لا يمكن أن يكون سالبًا." }

    if (financeDao.getCashboxByCodeAndTenant(tenantId, code.trim()) != null) {
      throw IllegalArgumentException("رمز الصندوق مستخدم مسبقًا في هذه المؤسسة.")
    }
    val now = System.currentTimeMillis()
    val cashboxId = UUID.randomUUID().toString()
    val cashbox =
      CashboxEntity(
        id = cashboxId,
        tenantId = tenantId,
        code = code.trim(),
        name = name.trim(),
        currency = currency.name,
        balance = BigDecimal.valueOf(openingBalance).setScale(2, RoundingMode.HALF_UP).toDouble(),
        custodianUid = actor.userUid,
        status = RecordStatus.ACTIVE.name,
        createdAt = now,
        updatedAt = now,
        createdBy = actor.userUid,
      )
    db.withTransaction {
      financeDao.insertCashbox(cashbox)
      if (openingBalance > 0.0) {
        financeDao.insertCashboxTransaction(
          CashboxTransactionEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            cashboxId = cashboxId,
            transactionType = "OPENING_BALANCE",
            amount = cashbox.balance,
            currency = currency.name,
            referenceType = "CASHBOX",
            referenceId = cashboxId,
            description = "رصيد افتتاحي للصندوق ${cashbox.name}",
            createdBy = actor.userUid,
            createdAt = now,
            idempotencyKey = "opening:$cashboxId",
          )
        )
      }
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = null,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CREATE_CASHBOX",
          entityType = "Cashbox",
          entityId = cashboxId,
          previousValuesJson = null,
          newValuesJson = JSONObject().put("name", cashbox.name).put("currency", cashbox.currency).toString(),
          reason = "إنشاء صندوق مالي جديد",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return cashbox
  }

  suspend fun recordCashboxMovement(
    actor: ActorContext,
    tenantId: String,
    cashboxId: String,
    movementType: String, // "RECEIPT", "DISBURSEMENT", "ADJUSTMENT"
    amount: Double,
    description: String,
    idempotencyKey: String = UUID.randomUUID().toString(),
  ): CashboxEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.CASHBOXES, PermissionAction.EDIT, tenantId)
    require(amount > 0.0) { "المبلغ يجب أن يكون أكبر من صفر." }
    require(description.isNotBlank()) { "البيان أو سبب الحركة مطلوب." }

    financeDao.getCashboxTxByIdempotency(idempotencyKey)?.let {
      return financeDao.getCashboxByIdAndTenant(cashboxId, tenantId)!!
    }

    val cashbox =
      financeDao.getCashboxByIdAndTenant(cashboxId, tenantId)
        ?: throw IllegalArgumentException("الصندوق غير موجود.")
    if (cashbox.status != RecordStatus.ACTIVE.name) {
      throw IllegalStateException("الصندوق غير نشط.")
    }

    val amtBd = BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP)
    val currentBalBd = BigDecimal.valueOf(cashbox.balance).setScale(2, RoundingMode.HALF_UP)
    val typeUpper = movementType.uppercase()
    val newBalBd =
      when (typeUpper) {
        "RECEIPT" -> currentBalBd.add(amtBd)
        "DISBURSEMENT" -> {
          if (currentBalBd < amtBd) {
            throw IllegalStateException("رصيد الصندوق الحالي (${currentBalBd.toDouble()}) لا يكفي لصرف (${amtBd.toDouble()}).")
          }
          currentBalBd.subtract(amtBd)
        }
        "ADJUSTMENT" -> currentBalBd.add(amtBd)
        else -> throw IllegalArgumentException("نوع الحركة غير مدعوم.")
      }.setScale(2, RoundingMode.HALF_UP)

    val now = System.currentTimeMillis()
    val updated = cashbox.copy(balance = newBalBd.toDouble(), updatedAt = now)
    db.withTransaction {
      financeDao.insertCashboxTransaction(
        CashboxTransactionEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          cashboxId = cashboxId,
          transactionType = typeUpper,
          amount = amtBd.toDouble(),
          currency = cashbox.currency,
          referenceType = "MANUAL",
          referenceId = cashboxId,
          description = description.trim(),
          createdBy = actor.userUid,
          createdAt = now,
          idempotencyKey = idempotencyKey,
        )
      )
      financeDao.updateCashbox(updated)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = null,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CASHBOX_$typeUpper",
          entityType = "Cashbox",
          entityId = cashboxId,
          previousValuesJson = JSONObject().put("balance", currentBalBd.toDouble()).toString(),
          newValuesJson = JSONObject().put("balance", updated.balance).toString(),
          reason = description.trim(),
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return updated
  }

  suspend fun transferBetweenCashboxes(
    actor: ActorContext,
    tenantId: String,
    fromCashboxId: String,
    toCashboxId: String,
    amount: Double,
    exchangeRate: Double? = null,
    reason: String,
    idempotencyKey: String = UUID.randomUUID().toString(),
  ) {
    TenantIsolationGuard.requirePermission(actor, DomainModule.CASHBOXES, PermissionAction.EDIT, tenantId)
    require(fromCashboxId != toCashboxId) { "لا يمكن التحويل من صندوق إلى نفس الصندوق." }
    require(amount > 0.0) { "مبلغ التحويل يجب أن يكون أكبر من صفر." }
    require(reason.isNotBlank()) { "سبب التحويل مطلوب." }

    if (financeDao.getCashboxTxByIdempotency("tr-out:$idempotencyKey") != null) return

    val from =
      financeDao.getCashboxByIdAndTenant(fromCashboxId, tenantId)
        ?: throw IllegalArgumentException("الصندوق المصدر غير موجود.")
    val to =
      financeDao.getCashboxByIdAndTenant(toCashboxId, tenantId)
        ?: throw IllegalArgumentException("الصندوق المستلم غير موجود.")
    require(from.status == RecordStatus.ACTIVE.name && to.status == RecordStatus.ACTIVE.name) {
      "كلا الصندوقين يجب أن يكونا نشطين."
    }

    val outAmtBd = BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP)
    val fromBalBd = BigDecimal.valueOf(from.balance).setScale(2, RoundingMode.HALF_UP)
    if (fromBalBd < outAmtBd) {
      throw IllegalStateException("رصيد الصندوق المصدر (${fromBalBd.toDouble()}) غير كافٍ للتحويل.")
    }

    val inAmtBd: BigDecimal
    val conversionNote: String
    if (from.currency == to.currency) {
      inAmtBd = outAmtBd
      conversionNote = ""
    } else {
      val rate = exchangeRate ?: throw IllegalArgumentException(
        "العملتان مختلفتان (${from.currency} -> ${to.currency}) ويجب إدخال سعر صرف صريح."
      )
      require(rate > 0.0) { "سعر الصرف يجب أن يكون أكبر من صفر." }
      inAmtBd = outAmtBd.multiply(BigDecimal.valueOf(rate)).setScale(2, RoundingMode.HALF_UP)
      conversionNote = " (سعر الصرف الموثق: $rate)"
    }

    val now = System.currentTimeMillis()
    db.withTransaction {
      financeDao.insertCashboxTransaction(
        CashboxTransactionEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          cashboxId = from.id,
          relatedCashboxId = to.id,
          transactionType = "TRANSFER_OUT",
          amount = outAmtBd.toDouble(),
          currency = from.currency,
          referenceType = "TRANSFER",
          referenceId = to.id,
          description = "تحويل إلى ${to.name}: ${reason.trim()}$conversionNote",
          createdBy = actor.userUid,
          createdAt = now,
          idempotencyKey = "tr-out:$idempotencyKey",
        )
      )
      financeDao.insertCashboxTransaction(
        CashboxTransactionEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          cashboxId = to.id,
          relatedCashboxId = from.id,
          transactionType = "TRANSFER_IN",
          amount = inAmtBd.toDouble(),
          currency = to.currency,
          referenceType = "TRANSFER",
          referenceId = from.id,
          description = "تحويل وارد من ${from.name}: ${reason.trim()}$conversionNote",
          createdBy = actor.userUid,
          createdAt = now,
          idempotencyKey = "tr-in:$idempotencyKey",
        )
      )
      financeDao.updateCashbox(from.copy(balance = fromBalBd.subtract(outAmtBd).toDouble(), updatedAt = now))
      financeDao.updateCashbox(
        to.copy(
          balance = BigDecimal.valueOf(to.balance).add(inAmtBd).setScale(2, RoundingMode.HALF_UP).toDouble(),
          updatedAt = now,
        )
      )
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = null,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CASHBOX_TRANSFER",
          entityType = "Cashbox",
          entityId = from.id,
          previousValuesJson = JSONObject().put("fromBalance", from.balance).put("toBalance", to.balance).toString(),
          newValuesJson = JSONObject().put("outAmount", outAmtBd.toDouble()).put("inAmount", inAmtBd.toDouble()).toString(),
          reason = "${reason.trim()}$conversionNote",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
  }

  suspend fun recordExpense(
    actor: ActorContext,
    request: RecordExpenseRequest,
  ): ExpenseEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.EXPENSES, PermissionAction.ADD, request.tenantId)
    if (request.wellId != null) {
      TenantIsolationGuard.requireWellAccess(actor, request.tenantId, request.wellId)
    }
    require(request.amount > 0.0) { "مبلغ المصروف يجب أن يكون أكبر من صفر." }
    require(request.description.isNotBlank()) { "وصف المصروف مطلوب." }

    financeDao.getExpenseByIdempotency(request.idempotencyKey)?.let { return it }

    val cashbox =
      financeDao.getCashboxByIdAndTenant(request.cashboxId, request.tenantId)
        ?: throw IllegalArgumentException("الصندوق غير موجود.")
    require(cashbox.status == RecordStatus.ACTIVE.name) { "الصندوق غير نشط." }
    require(cashbox.currency == request.currency) {
      "عملة الصندوق (${cashbox.currency}) لا تطابق عملة المصروف (${request.currency})."
    }

    val amtBd = BigDecimal.valueOf(request.amount).setScale(2, RoundingMode.HALF_UP)
    val balBd = BigDecimal.valueOf(cashbox.balance).setScale(2, RoundingMode.HALF_UP)
    if (balBd < amtBd) {
      throw IllegalStateException("رصيد الصندوق (${balBd.toDouble()}) لا يكفي لتغطية المصروف (${amtBd.toDouble()}).")
    }

    val now = System.currentTimeMillis()
    val expenseId = UUID.randomUUID().toString()
    val expense =
      ExpenseEntity(
        id = expenseId,
        tenantId = request.tenantId,
        wellId = request.wellId,
        cashboxId = cashbox.id,
        expenseType = request.expenseType,
        amount = amtBd.toDouble(),
        currency = request.currency,
        vendorName = request.vendorName.trim(),
        description = request.description.trim(),
        attachmentId = request.attachmentId,
        status = "APPROVED",
        expenseDate = now,
        createdBy = actor.userUid,
        approvedBy = actor.userUid,
        createdAt = now,
        idempotencyKey = request.idempotencyKey,
      )

    db.withTransaction {
      financeDao.insertExpense(expense)
      financeDao.insertCashboxTransaction(
        CashboxTransactionEntity(
          id = UUID.randomUUID().toString(),
          tenantId = request.tenantId,
          cashboxId = cashbox.id,
          transactionType = "DISBURSEMENT",
          amount = amtBd.toDouble(),
          currency = request.currency,
          referenceType = "EXPENSE",
          referenceId = expenseId,
          description = "مصروف (${request.expenseType}): ${request.description.trim()}",
          createdBy = actor.userUid,
          createdAt = now,
          idempotencyKey = "exp-cbx:${request.idempotencyKey}",
        )
      )
      financeDao.updateCashbox(cashbox.copy(balance = balBd.subtract(amtBd).toDouble(), updatedAt = now))
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = request.tenantId,
          wellId = request.wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "RECORD_EXPENSE",
          entityType = "Expense",
          entityId = expenseId,
          previousValuesJson = null,
          newValuesJson = JSONObject().put("amount", expense.amount).put("type", expense.expenseType).toString(),
          reason = request.description.trim(),
          source = "LOCAL",
          createdAt = now,
        )
      )
      outboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = request.tenantId,
          wellId = request.wellId,
          userUid = actor.userUid,
          entityType = "Expense",
          entityId = expenseId,
          operation = "CREATE",
          payloadJson = JSONObject().put("id", expenseId).put("amount", expense.amount).toString(),
          idempotencyKey = "outbox-exp:${request.idempotencyKey}",
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )
    }
    return expense
  }

  suspend fun recordFuelPurchase(
    actor: ActorContext,
    request: RecordFuelRequest,
  ): FuelEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.EXPENSES, PermissionAction.ADD, request.tenantId)
    TenantIsolationGuard.requireWellAccess(actor, request.tenantId, request.wellId)

    val well =
      wellDao.getWellByIdAndTenant(request.wellId, request.tenantId)
        ?: throw IllegalArgumentException("البئر غير موجود.")
    if (well.operatingSystemType == WellOperatingType.SOLAR.name) {
      throw IllegalStateException(
        "هذا البئر يعمل بالطاقة الشمسية بالكامل؛ حقل سجل الوقود مخصص للآبار العاملة بالديزل أو المختلطة."
      )
    }
    require(request.quantityLiters > 0.0) { "الكمية باللتر يجب أن تكون أكبر من صفر." }
    require(request.unitPrice >= 0.0) { "سعر اللتر لا يمكن أن يكون سالبًا." }

    val totalCostBd =
      BigDecimal.valueOf(request.quantityLiters)
        .multiply(BigDecimal.valueOf(request.unitPrice))
        .setScale(2, RoundingMode.HALF_UP)

    var linkedExpenseId: String? = null
    if (request.deductFromCashboxId != null && totalCostBd > BigDecimal.ZERO) {
      val exp =
        recordExpense(
          actor = actor,
          request = RecordExpenseRequest(
            tenantId = request.tenantId,
            wellId = request.wellId,
            cashboxId = request.deductFromCashboxId,
            expenseType = "FUEL",
            amount = totalCostBd.toDouble(),
            currency = request.currency,
            vendorName = request.supplierName,
            description = "شراء وقود ${request.fuelType} (${request.quantityLiters} لتر) - ${well.name}",
            idempotencyKey = "fuel-exp:${request.idempotencyKey}",
          ),
        )
      linkedExpenseId = exp.id
    }

    val now = System.currentTimeMillis()
    val fuel =
      FuelEntity(
        id = UUID.randomUUID().toString(),
        tenantId = request.tenantId,
        wellId = request.wellId,
        cashboxId = request.deductFromCashboxId,
        expenseId = linkedExpenseId,
        fuelType = request.fuelType.trim(),
        quantityLiters = request.quantityLiters,
        unitPrice = request.unitPrice,
        totalCost = totalCostBd.toDouble(),
        currency = request.currency,
        supplierName = request.supplierName.trim(),
        consumedLiters = request.consumedLiters,
        readingNotes = request.readingNotes.trim(),
        purchasedAt = now,
        createdBy = actor.userUid,
        createdAt = now,
        idempotencyKey = request.idempotencyKey,
      )
    supportDao.insertFuel(fuel)
    return fuel
  }

  suspend fun reversePayment(
    actor: ActorContext,
    tenantId: String,
    paymentId: String,
    reason: String,
  ): PaymentEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.PAYMENTS, PermissionAction.EDIT, tenantId)
    require(reason.isNotBlank()) { "سبب عكس الدفعة مطلوب لسجل التدقيق." }

    val payment =
      financeDao.getPaymentByIdAndTenant(paymentId, tenantId)
        ?: throw IllegalArgumentException("الدفعة غير موجودة في هذه المؤسسة.")
    if (payment.isReversed) {
      throw IllegalStateException("تم عكس هذه الدفعة مسبقًا.")
    }

    val voucher =
      voucherDao.getVoucherByIdAndTenant(payment.voucherId, tenantId)
        ?: throw IllegalArgumentException("السند المرتبط غير موجود.")
    if (voucher.status == "CANCELLED") {
      throw IllegalStateException("لا يمكن عكس دفعة لسند ملغى بالفعل.")
    }
    val cashbox =
      financeDao.getCashboxByIdAndTenant(payment.cashboxId, tenantId)
        ?: throw IllegalArgumentException("الصندوق المرتبط غير موجود.")

    val payAmtBd = BigDecimal.valueOf(payment.amount).setScale(2, RoundingMode.HALF_UP)
    val cbxBalBd = BigDecimal.valueOf(cashbox.balance).setScale(2, RoundingMode.HALF_UP)
    if (cbxBalBd < payAmtBd) {
      throw IllegalStateException(
        "رصيد الصندوق (${cbxBalBd.toDouble()} ${cashbox.currency}) لا يكفي لعكس الدفعة (${payAmtBd.toDouble()})."
      )
    }

    val now = System.currentTimeMillis()
    val reversed =
      payment.copy(
        isReversed = true,
        notes = buildString {
          if (payment.notes.isNotBlank()) append(payment.notes).append(" | ")
          append("عكس الدفعة: ").append(reason.trim())
        },
      )

    db.withTransaction {
      financeDao.updatePayment(reversed)

      val remainingActivePaid =
        financeDao.getPaymentsForVoucher(voucher.id, tenantId)
          .filter { !it.isReversed && it.id != payment.id }
          .fold(BigDecimal.ZERO) { acc, p -> acc.add(BigDecimal.valueOf(p.amount)) }
          .setScale(2, RoundingMode.HALF_UP)

      val voucherTotalBd = BigDecimal.valueOf(voucher.total).setScale(2, RoundingMode.HALF_UP)
      val newRemainingBd = voucherTotalBd.subtract(remainingActivePaid).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
      val newVoucherStatus =
        when {
          newRemainingBd.compareTo(BigDecimal.ZERO) == 0 -> "PAID"
          remainingActivePaid > BigDecimal.ZERO -> "PARTIAL"
          else -> "UNPAID"
        }

      voucherDao.updateVoucher(
        voucher.copy(
          paidAmount = remainingActivePaid.toDouble(),
          remainingAmount = newRemainingBd.toDouble(),
          status = newVoucherStatus,
          updatedAt = now,
        )
      )

      financeDao.insertCashboxTransaction(
        CashboxTransactionEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          cashboxId = cashbox.id,
          transactionType = "REVERSAL",
          amount = payAmtBd.toDouble(),
          currency = payment.currency,
          referenceType = "PAYMENT_REVERSAL",
          referenceId = payment.id,
          description = "عكس دفعة سند ${voucher.voucherNumber}: ${reason.trim()}",
          createdBy = actor.userUid,
          createdAt = now,
          idempotencyKey = "rev-pay:${payment.id}",
        )
      )
      financeDao.updateCashbox(
        cashbox.copy(
          balance = cbxBalBd.subtract(payAmtBd).setScale(2, RoundingMode.HALF_UP).toDouble(),
          updatedAt = now,
        )
      )

      val payload =
        JSONObject()
          .put("paymentId", payment.id)
          .put("voucherId", voucher.id)
          .put("reversedAmount", payAmtBd.toDouble())
          .put("newVoucherStatus", newVoucherStatus)
          .toString()

      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = voucher.wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "REVERSE_PAYMENT",
          entityType = "Payment",
          entityId = payment.id,
          previousValuesJson = JSONObject().put("isReversed", false).put("paidAmount", voucher.paidAmount).toString(),
          newValuesJson = payload,
          reason = reason.trim(),
          source = "LOCAL",
          createdAt = now,
        )
      )
      outboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = voucher.wellId,
          userUid = actor.userUid,
          entityType = "Payment",
          entityId = payment.id,
          operation = "REVERSE",
          payloadJson = payload,
          idempotencyKey = "outbox-rev:${payment.id}",
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )
    }
    return reversed
  }

  suspend fun changeCashboxStatus(
    actor: ActorContext,
    tenantId: String,
    cashboxId: String,
    newStatus: RecordStatus,
    reason: String,
  ): CashboxEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.CASHBOXES, PermissionAction.EDIT, tenantId)
    require(reason.isNotBlank()) { "سبب تعديل حالة الصندوق مطلوب." }
    val existing =
      financeDao.getCashboxByIdAndTenant(cashboxId, tenantId)
        ?: throw IllegalArgumentException("الصندوق غير موجود.")
    val now = System.currentTimeMillis()
    val updated = existing.copy(status = newStatus.name, updatedAt = now)
    db.withTransaction {
      financeDao.updateCashbox(updated)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = null,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CHANGE_CASHBOX_STATUS",
          entityType = "Cashbox",
          entityId = cashboxId,
          previousValuesJson = JSONObject().put("status", existing.status).toString(),
          newValuesJson = JSONObject().put("status", updated.status).toString(),
          reason = reason.trim(),
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return updated
  }
}
