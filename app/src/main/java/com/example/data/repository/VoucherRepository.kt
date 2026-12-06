package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.CashboxTransactionEntity
import com.example.data.local.entity.DeliveryEntity
import com.example.data.local.entity.PaymentEntity
import com.example.data.local.entity.SettlementEntity
import com.example.data.local.entity.SyncOutboxEntity
import com.example.data.local.entity.VoucherEntity
import com.example.data.local.entity.VoucherItemEntity
import com.example.domain.calculation.VoucherLineInput
import com.example.domain.calculation.WaterCalculationEngine
import com.example.domain.model.DomainModule
import com.example.domain.model.PermissionAction
import com.example.domain.model.RecordStatus
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationGuard
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

data class CreateVoucherRequest(
  val tenantId: String,
  val wellId: String,
  val beneficiaryId: String,
  val operationId: String? = null,
  val calculationMethodId: String,
  val items: List<VoucherLineInput>,
  val initialPaidAmount: Double = 0.0,
  val initialCashboxId: String? = null,
  val paymentMethod: String = "CASH",
  val notes: String = "",
  val approveImmediately: Boolean = true,
  val idempotencyKey: String = UUID.randomUUID().toString(),
)

data class VoucherCreatedResult(
  val voucher: VoucherEntity,
  val items: List<VoucherItemEntity>,
  val delivery: DeliveryEntity,
  val initialPayment: PaymentEntity? = null,
)

class VoucherRepository(
  private val db: WaterSystemDatabase,
) {
  private val tenantDao = db.tenantDao()
  private val wellDao = db.wellDao()
  private val beneficiaryDao = db.beneficiaryDao()
  private val lookupDao = db.lookupAndPricingDao()
  private val opDao = db.operationAndDeliveryDao()
  private val voucherDao = db.voucherDao()
  private val financeDao = db.financeDao()
  private val auditDao = db.auditLogDao()
  private val outboxDao = db.syncOutboxDao()

  fun observeVouchers(actor: ActorContext, tenantId: String): Flow<List<VoucherEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.VOUCHERS, PermissionAction.VIEW, tenantId)
    return voucherDao.observeVouchersByTenant(tenantId)
  }

  fun observeVoucherItems(actor: ActorContext, tenantId: String, voucherId: String): Flow<List<VoucherItemEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.VOUCHERS, PermissionAction.VIEW, tenantId)
    return voucherDao.observeItemsForVoucher(voucherId, tenantId)
  }

  fun observeDeliveries(actor: ActorContext, tenantId: String): Flow<List<DeliveryEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.DELIVERIES, PermissionAction.VIEW, tenantId)
    return opDao.observeDeliveriesByTenant(tenantId)
  }

  fun observeSettlementsForVoucher(
    actor: ActorContext,
    tenantId: String,
    voucherId: String,
  ): Flow<List<SettlementEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.VOUCHERS, PermissionAction.VIEW, tenantId)
    return financeDao.observeSettlementsForVoucher(voucherId, tenantId)
  }

  suspend fun getVoucherWithItems(
    actor: ActorContext,
    tenantId: String,
    voucherId: String,
  ): Pair<VoucherEntity, List<VoucherItemEntity>> {
    TenantIsolationGuard.requirePermission(actor, DomainModule.VOUCHERS, PermissionAction.VIEW, tenantId)
    val voucher =
      voucherDao.getVoucherByIdAndTenant(voucherId, tenantId)
        ?: throw IllegalArgumentException("السند غير موجود في هذه المؤسسة.")
    val items = voucherDao.getItemsForVoucher(voucherId, tenantId)
    return voucher to items
  }

  suspend fun createDeliveryAndVoucher(
    actor: ActorContext,
    request: CreateVoucherRequest,
  ): VoucherCreatedResult {
    TenantIsolationGuard.requirePermission(actor, DomainModule.VOUCHERS, PermissionAction.ADD, request.tenantId)
    TenantIsolationGuard.requireWellAccess(actor, request.tenantId, request.wellId)

    voucherDao.getVoucherByIdempotencyKey(request.idempotencyKey)?.let { existing ->
      val existingItems = voucherDao.getItemsForVoucher(existing.id, existing.tenantId)
      return VoucherCreatedResult(
        voucher = existing,
        items = existingItems,
        delivery = DeliveryEntity(
          id = "idempotent-${existing.id}",
          tenantId = existing.tenantId,
          wellId = existing.wellId,
          operationId = existing.operationId,
          beneficiaryId = existing.beneficiaryId,
          voucherId = existing.id,
          executorUid = existing.createdBy,
          deliveredAt = existing.createdAt,
          status = "DELIVERED",
          notes = existing.notes,
          createdAt = existing.createdAt,
          createdBy = existing.createdBy,
        ),
        initialPayment = null,
      )
    }

    val tenant =
      tenantDao.getTenantById(request.tenantId)
        ?: throw IllegalArgumentException("المؤسسة غير موجودة.")
    if (tenant.status != RecordStatus.ACTIVE.name) {
      throw IllegalStateException("المؤسسة غير نشطة.")
    }

    val well =
      wellDao.getWellByIdAndTenant(request.wellId, request.tenantId)
        ?: throw IllegalArgumentException("البئر غير موجود ضمن هذه المؤسسة.")
    if (well.status != RecordStatus.ACTIVE.name) {
      throw IllegalStateException("لا يمكن إصدار سند لبئر موقوف أو مؤرشف.")
    }

    val beneficiary =
      beneficiaryDao.getByIdAndTenant(request.beneficiaryId, request.tenantId)
        ?: throw IllegalArgumentException("المستفيد غير موجود ضمن هذه المؤسسة.")
    if (beneficiary.status != RecordStatus.ACTIVE.name) {
      throw IllegalStateException("المستفيد موقوف أو مؤرشف.")
    }

    if (request.operationId != null) {
      val op =
        opDao.getOperationByIdAndTenant(request.operationId, request.tenantId)
          ?: throw IllegalArgumentException("عملية الضخ المرتبطة غير موجودة.")
      require(op.wellId == well.id) { "عملية الضخ لا تتبع البئر المختار." }
    }

    val summary = WaterCalculationEngine.calculateVoucher(request.items)
    val currency = summary.lines.first().input.currency
    val subtotalBd = BigDecimal.valueOf(summary.subtotal).setScale(2, RoundingMode.HALF_UP)

    require(request.initialPaidAmount >= 0.0) { "المبلغ المدفوع لا يمكن أن يكون سالبًا." }
    val paidBd = BigDecimal.valueOf(request.initialPaidAmount).setScale(2, RoundingMode.HALF_UP)
    if (paidBd > subtotalBd) {
      throw IllegalArgumentException("المبلغ المدفوع عند الإصدار أكبر من إجمالي السند.")
    }

    if (paidBd > BigDecimal.ZERO) {
      val cashboxId =
        request.initialCashboxId
          ?: throw IllegalArgumentException("يجب تحديد الصندوق المستلم عند تحصيل دفعة مالية.")
      val cashbox =
        financeDao.getCashboxByIdAndTenant(cashboxId, request.tenantId)
          ?: throw IllegalArgumentException("الصندوق غير موجود في هذه المؤسسة.")
      require(cashbox.status == RecordStatus.ACTIVE.name) { "الصندوق المختار غير نشط." }
      require(cashbox.currency == currency) {
        "عملة الصندوق (${cashbox.currency}) لا تطابق عملة السند ($currency)."
      }
      if (!request.approveImmediately) {
        throw IllegalStateException("لا يمكن تسجيل تحصيل مالي على سند مسودة غير معتمد.")
      }
    }

    val methodOption = lookupDao.getLookupByIdAndTenant(request.calculationMethodId, request.tenantId)
    val methodNameSnapshot = methodOption?.name ?: when (well.calculationMethod) {
      "QUANTITY" -> "بالكمية"
      "MIXED" -> "مختلط"
      else -> "بالوقت"
    }

    val now = System.currentTimeMillis()
    val voucherId = UUID.randomUUID().toString()
    val remainingBd = subtotalBd.subtract(paidBd).setScale(2, RoundingMode.HALF_UP)
    val initialStatus =
      when {
        !request.approveImmediately -> "DRAFT"
        remainingBd.compareTo(BigDecimal.ZERO) == 0 -> "PAID"
        paidBd.compareTo(BigDecimal.ZERO) > 0 -> "PARTIAL"
        else -> "UNPAID"
      }

    var builtVoucher: VoucherEntity? = null
    var builtItems: List<VoucherItemEntity> = emptyList()
    var builtDelivery: DeliveryEntity? = null
    var builtPayment: PaymentEntity? = null

    db.withTransaction {
      val dateStamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))
      val prefix = "DEL-$dateStamp-"
      var seq = voucherDao.countVouchersWithPrefix(prefix) + 1
      var voucherNumber = "$prefix%04d".format(Locale.US, seq)
      while (voucherDao.getVoucherByNumber(voucherNumber) != null) {
        seq++
        voucherNumber = "$prefix%04d".format(Locale.US, seq)
      }

      val voucher =
        VoucherEntity(
          id = voucherId,
          voucherNumber = voucherNumber,
          tenantId = request.tenantId,
          wellId = well.id,
          beneficiaryId = beneficiary.id,
          operationId = request.operationId,
          createdBy = actor.userUid,
          createdByName = actor.fullName,
          createdByRole = actor.role.name,
          createdAt = now,
          updatedAt = now,
          wellNameSnapshot = well.name,
          wellCodeSnapshot = well.code,
          beneficiaryNameSnapshot = beneficiary.fullName,
          beneficiaryPhoneSnapshot = beneficiary.phone,
          calculationMethodId = request.calculationMethodId,
          calculationMethodNameSnapshot = methodNameSnapshot,
          status = initialStatus,
          currency = currency,
          subtotal = subtotalBd.toDouble(),
          adjustmentTotal = 0.0,
          total = subtotalBd.toDouble(),
          paidAmount = paidBd.toDouble(),
          remainingAmount = remainingBd.toDouble(),
          notes = request.notes.trim(),
          idempotencyKey = request.idempotencyKey,
        )

      val items =
        summary.lines.map { line ->
          VoucherItemEntity(
            id = UUID.randomUUID().toString(),
            voucherId = voucherId,
            tenantId = request.tenantId,
            wellId = well.id,
            itemType = line.input.itemType,
            unitOptionId = line.input.unitOptionId,
            unitNameSnapshot = line.input.unitName,
            quantityOrDuration = line.input.quantityOrDuration,
            conversionFactor = line.input.conversionFactor,
            unitPriceSnapshot = line.input.unitPrice,
            currency = currency,
            lineTotal = line.lineTotal,
            createdAt = now,
          )
        }

      val delivery =
        DeliveryEntity(
          id = UUID.randomUUID().toString(),
          tenantId = request.tenantId,
          wellId = well.id,
          operationId = request.operationId,
          beneficiaryId = beneficiary.id,
          voucherId = voucherId,
          executorUid = actor.userUid,
          deliveredAt = now,
          status = if (request.approveImmediately) "DELIVERED" else "PENDING",
          notes = request.notes.trim(),
          createdAt = now,
          createdBy = actor.userUid,
        )

      voucherDao.insertVoucher(voucher)
      voucherDao.insertVoucherItems(items)
      opDao.insertDelivery(delivery)

      var paymentEntity: PaymentEntity? = null
      if (paidBd > BigDecimal.ZERO && request.initialCashboxId != null) {
        val cashbox = financeDao.getCashboxByIdAndTenant(request.initialCashboxId, request.tenantId)!!
        val paymentId = UUID.randomUUID().toString()
        val pay =
          PaymentEntity(
            id = paymentId,
            tenantId = request.tenantId,
            wellId = well.id,
            voucherId = voucherId,
            beneficiaryId = beneficiary.id,
            cashboxId = cashbox.id,
            receivedBy = actor.userUid,
            amount = paidBd.toDouble(),
            currency = currency,
            paymentMethod = request.paymentMethod,
            referenceNumber = voucherNumber,
            notes = "دفعة مصاحبة لإصدار السند $voucherNumber",
            paidAt = now,
            idempotencyKey = "init-pay:${request.idempotencyKey}",
            createdAt = now,
          )
        financeDao.insertPayment(pay)
        financeDao.insertCashboxTransaction(
          CashboxTransactionEntity(
            id = UUID.randomUUID().toString(),
            tenantId = request.tenantId,
            cashboxId = cashbox.id,
            transactionType = "RECEIPT",
            amount = paidBd.toDouble(),
            currency = currency,
            referenceType = "PAYMENT",
            referenceId = paymentId,
            description = "تحصيل مع السند $voucherNumber - ${beneficiary.fullName}",
            createdBy = actor.userUid,
            createdAt = now,
            idempotencyKey = "init-cbx:${request.idempotencyKey}",
          )
        )
        val newBalance = BigDecimal.valueOf(cashbox.balance).add(paidBd).setScale(2, RoundingMode.HALF_UP).toDouble()
        financeDao.updateCashbox(cashbox.copy(balance = newBalance, updatedAt = now))
        paymentEntity = pay
      }

      val auditPayload =
        JSONObject()
          .put("voucherNumber", voucherNumber)
          .put("total", voucher.total)
          .put("paidAmount", voucher.paidAmount)
          .put("currency", currency)
          .put("status", voucher.status)
          .toString()

      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = request.tenantId,
          wellId = well.id,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CREATE_VOUCHER",
          entityType = "Voucher",
          entityId = voucherId,
          previousValuesJson = null,
          newValuesJson = auditPayload,
          reason = "إصدار سند تسليم مياه مرتبط بالبئر والمستفيد والصندوق",
          source = "LOCAL",
          createdAt = now,
        )
      )

      outboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = request.tenantId,
          wellId = well.id,
          userUid = actor.userUid,
          entityType = "Voucher",
          entityId = voucherId,
          operation = "CREATE",
          payloadJson = auditPayload,
          idempotencyKey = "outbox-voucher:${request.idempotencyKey}",
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )

      builtVoucher = voucher
      builtItems = items
      builtDelivery = delivery
      builtPayment = paymentEntity
    }

    return VoucherCreatedResult(
      voucher = builtVoucher!!,
      items = builtItems,
      delivery = builtDelivery!!,
      initialPayment = builtPayment,
    )
  }

  suspend fun approveDraftVoucher(
    actor: ActorContext,
    tenantId: String,
    voucherId: String,
  ): VoucherEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.VOUCHERS, PermissionAction.APPROVE, tenantId)
    val existing =
      voucherDao.getVoucherByIdAndTenant(voucherId, tenantId)
        ?: throw IllegalArgumentException("السند غير موجود.")
    if (existing.status != "DRAFT") {
      throw IllegalStateException("السند معتمد مسبقًا أو ملغى.")
    }
    val now = System.currentTimeMillis()
    val newStatus = if (existing.remainingAmount <= 0.0) "PAID" else if (existing.paidAmount > 0.0) "PARTIAL" else "UNPAID"
    val updated = existing.copy(status = newStatus, updatedAt = now)
    db.withTransaction {
      voucherDao.updateVoucher(updated)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = existing.wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "APPROVE_VOUCHER",
          entityType = "Voucher",
          entityId = voucherId,
          previousValuesJson = JSONObject().put("status", existing.status).toString(),
          newValuesJson = JSONObject().put("status", newStatus).toString(),
          reason = "اعتماد مسودة السند",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return updated
  }

  /**
   * Post-approval adjustment/settlement that preserves original immutable items and records explicit delta + audit log.
   */
  suspend fun addVoucherSettlementOrAmendment(
    actor: ActorContext,
    tenantId: String,
    voucherId: String,
    settlementType: String, // "SURCHARGE" or "DISCOUNT"
    amount: Double,
    reason: String,
    idempotencyKey: String = UUID.randomUUID().toString(),
  ): VoucherEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.VOUCHERS, PermissionAction.EDIT, tenantId)
    require(reason.isNotBlank()) { "يجب إدخال سبب واضح للتسوية أو التعديل بعد الاعتماد." }
    require(amount > 0.0) { "مبلغ التسوية يجب أن يكون أكبر من صفر." }

    financeDao.getSettlementByIdempotency(idempotencyKey)?.let {
      return voucherDao.getVoucherByIdAndTenant(voucherId, tenantId)!!
    }

    val existing =
      voucherDao.getVoucherByIdAndTenant(voucherId, tenantId)
        ?: throw IllegalArgumentException("السند غير موجود.")
    if (existing.status == "CANCELLED") {
      throw IllegalStateException("لا يمكن تعديل سند ملغى.")
    }

    val delta =
      when (settlementType.uppercase()) {
        "DISCOUNT" -> -amount
        "SURCHARGE", "AMENDMENT" -> amount
        else -> throw IllegalArgumentException("نوع التسوية غير مدعوم.")
      }

    val newAdjustmentBd = BigDecimal.valueOf(existing.adjustmentTotal).add(BigDecimal.valueOf(delta)).setScale(2, RoundingMode.HALF_UP)
    val newTotalBd = BigDecimal.valueOf(existing.subtotal).add(newAdjustmentBd).setScale(2, RoundingMode.HALF_UP)
    val paidBd = BigDecimal.valueOf(existing.paidAmount).setScale(2, RoundingMode.HALF_UP)
    if (newTotalBd < paidBd) {
      throw IllegalStateException("لا يمكن أن يصبح إجمالي السند بعد الخصم أقل من المبلغ المحصل فعليًا (${paidBd.toDouble()}).")
    }
    val newRemainingBd = newTotalBd.subtract(paidBd).setScale(2, RoundingMode.HALF_UP)
    val newStatus =
      when {
        existing.status == "DRAFT" -> "DRAFT"
        newRemainingBd.compareTo(BigDecimal.ZERO) == 0 -> "PAID"
        paidBd.compareTo(BigDecimal.ZERO) > 0 -> "PARTIAL"
        else -> "UNPAID"
      }

    val now = System.currentTimeMillis()
    val settlement =
      SettlementEntity(
        id = UUID.randomUUID().toString(),
        tenantId = tenantId,
        wellId = existing.wellId,
        voucherId = voucherId,
        beneficiaryId = existing.beneficiaryId,
        settlementType = settlementType.uppercase(),
        amount = amount,
        currency = existing.currency,
        reason = reason.trim(),
        previousTotal = existing.total,
        newTotal = newTotalBd.toDouble(),
        createdBy = actor.userUid,
        createdAt = now,
        idempotencyKey = idempotencyKey,
      )
    val updated =
      existing.copy(
        adjustmentTotal = newAdjustmentBd.toDouble(),
        total = newTotalBd.toDouble(),
        remainingAmount = newRemainingBd.toDouble(),
        status = newStatus,
        updatedAt = now,
      )

    db.withTransaction {
      financeDao.insertSettlement(settlement)
      voucherDao.updateVoucher(updated)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = existing.wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "VOUCHER_SETTLEMENT",
          entityType = "Voucher",
          entityId = voucherId,
          previousValuesJson = JSONObject().put("total", existing.total).put("status", existing.status).toString(),
          newValuesJson = JSONObject().put("total", updated.total).put("status", updated.status).put("settlementType", settlement.settlementType).toString(),
          reason = reason.trim(),
          source = "LOCAL",
          createdAt = now,
        )
      )
      outboxDao.insertOutbox(
        SyncOutboxEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = existing.wellId,
          userUid = actor.userUid,
          entityType = "Settlement",
          entityId = settlement.id,
          operation = "CREATE",
          payloadJson = JSONObject().put("voucherId", voucherId).put("newTotal", updated.total).toString(),
          idempotencyKey = "outbox-settlement:$idempotencyKey",
          status = "PENDING",
          createdAt = now,
          updatedAt = now,
        )
      )
    }
    return updated
  }

  suspend fun cancelVoucher(
    actor: ActorContext,
    tenantId: String,
    voucherId: String,
    reason: String,
  ): VoucherEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.VOUCHERS, PermissionAction.CANCEL, tenantId)
    require(reason.isNotBlank()) { "يجب توثيق سبب إلغاء السند." }
    val existing =
      voucherDao.getVoucherByIdAndTenant(voucherId, tenantId)
        ?: throw IllegalArgumentException("السند غير موجود.")
    if (existing.status == "CANCELLED") {
      throw IllegalStateException("السند ملغى مسبقًا.")
    }
    if (existing.paidAmount > 0.0) {
      throw IllegalStateException("لا يمكن إلغاء سند عليه مدفوعات نشطة؛ اعكس الدفعات أولاً للحفاظ على تطابق الصندوق.")
    }
    val now = System.currentTimeMillis()
    val updated = existing.copy(status = "CANCELLED", remainingAmount = 0.0, updatedAt = now)
    db.withTransaction {
      voucherDao.updateVoucher(updated)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = existing.wellId,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CANCEL_VOUCHER",
          entityType = "Voucher",
          entityId = voucherId,
          previousValuesJson = JSONObject().put("status", existing.status).put("total", existing.total).toString(),
          newValuesJson = JSONObject().put("status", "CANCELLED").toString(),
          reason = reason.trim(),
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return updated
  }
}
