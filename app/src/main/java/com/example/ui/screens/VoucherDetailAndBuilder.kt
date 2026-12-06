package com.example.ui.screens

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.PaymentEntity
import com.example.data.local.entity.SettlementEntity
import com.example.data.local.entity.VoucherItemEntity
import com.example.domain.calculation.VoucherLineInput
import com.example.domain.calculation.WaterCalculationEngine
import com.example.domain.model.UserRole
import com.example.printing.BondedPrinterDevice
import com.example.ui.components.BadgeTone
import com.example.ui.components.GoldOutlinedButton
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.GoldTextField
import com.example.ui.components.LuxuryCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.formatArabicTimestamp
import com.example.ui.components.formatMoney
import com.example.ui.components.runWithSensitiveOpGuard
import com.example.ui.components.statusArabicLabel
import com.example.ui.components.statusTone
import com.example.ui.theme.BrightGold
import com.example.viewmodel.FullWorkspaceData
import com.example.viewmodel.WaterAppViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateVoucherDialog(
  data: FullWorkspaceData,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (
    wellId: String,
    benId: String,
    opId: String?,
    methodId: String,
    lines: List<VoucherLineInput>,
    initialPay: Double,
    cashboxId: String?,
    notes: String,
    approve: Boolean,
  ) -> Unit,
) {
  val activeWells = data.wells.filter { it.status == "ACTIVE" }
  val activeBens = data.beneficiaries.filter { it.status == "ACTIVE" }
  val timeUnits = data.lookups.filter { it.isActive && it.category == "TIME_UNIT" }
  val qtyUnits = data.lookups.filter { it.isActive && it.category == "QUANTITY_UNIT" }
  val allUnits = timeUnits + qtyUnits
  val methods = data.lookups.filter { it.isActive && it.category == "CALCULATION_METHOD" }

  var selectedWell by remember { mutableStateOf(activeWells.firstOrNull()) }
  var selectedBen by remember { mutableStateOf(activeBens.firstOrNull()) }
  var selectedMethod by remember {
    mutableStateOf(
      methods.firstOrNull { it.code == selectedWell?.calculationMethod || it.id == selectedWell?.calculationMethod }
        ?: methods.firstOrNull()
    )
  }
  var selectedUnit by remember { mutableStateOf(allUnits.firstOrNull()) }
  var qtyText by rememberSaveable { mutableStateOf("1") }
  var priceText by rememberSaveable { mutableStateOf("1000") }
  val addedLines = remember { mutableStateListOf<VoucherLineInput>() }

  var initialPaidText by rememberSaveable { mutableStateOf("0") }
  var selectedCashbox by remember { mutableStateOf(data.cashboxes.firstOrNull { it.status == "ACTIVE" }) }
  var notes by rememberSaveable { mutableStateOf("") }
  var approveNow by remember { mutableStateOf(true) }

  // Auto-sync calculation method and well-unit tariff from active WellPricingEntity
  val matchedPricing =
    data.pricings.firstOrNull {
      it.isActive && it.wellId == selectedWell?.id && it.unitOptionId == selectedUnit?.id
    }

  LaunchedEffect(selectedWell?.id) {
    selectedWell?.let { w ->
      val m = methods.firstOrNull { it.code == w.calculationMethod || it.id == w.calculationMethod }
      if (m != null) selectedMethod = m
    }
  }

  LaunchedEffect(matchedPricing?.id) {
    if (matchedPricing != null) {
      priceText = matchedPricing.unitPrice.toString()
      val matchingBox = data.cashboxes.firstOrNull { it.status == "ACTIVE" && it.currency == matchedPricing.currency }
      if (matchingBox != null) selectedCashbox = matchingBox
    }
  }

  val currency = matchedPricing?.currency ?: (data.activeTenant?.defaultCurrency ?: "YER")
  val liveSubtotal =
    try {
      val linesToCalc =
        if (addedLines.isNotEmpty()) addedLines.toList()
        else listOfNotNull(
          selectedUnit?.let { u ->
            VoucherLineInput(
              itemType = if (u.category == "TIME_UNIT") "TIME" else "QUANTITY",
              unitOptionId = u.id,
              unitName = u.name,
              quantityOrDuration = qtyText.toDoubleOrNull() ?: 0.0,
              conversionFactor = u.conversionFactor,
              unitPrice = priceText.toDoubleOrNull() ?: 0.0,
              currency = currency,
            )
          }
        )
      if (linesToCalc.isNotEmpty() && linesToCalc.all { it.quantityOrDuration > 0.0 }) {
        WaterCalculationEngine.calculateVoucher(linesToCalc).subtotal
      } else {
        0.0
      }
    } catch (_: Exception) {
      0.0
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("إنشاء سند تسليم مياه") },
    text = {
      Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("1. البئر (مربوط تلقائيًا بالمؤسسة):", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          activeWells.forEach { w ->
            FilterChip(selected = selectedWell?.id == w.id, onClick = { selectedWell = w }, label = { Text(w.name) })
          }
        }
        Text("2. المستفيد:", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          activeBens.forEach { b ->
            FilterChip(selected = selectedBen?.id == b.id, onClick = { selectedBen = b }, label = { Text(b.fullName) })
          }
        }
        Text("3. طريقة الاحتساب والوحدة والكمية/المدة:", style = MaterialTheme.typography.labelMedium)
        if (methods.isNotEmpty()) {
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            methods.forEach { m ->
              FilterChip(selected = selectedMethod?.id == m.id, onClick = { selectedMethod = m }, label = { Text(m.name) })
            }
          }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          allUnits.forEach { u ->
            FilterChip(selected = selectedUnit?.id == u.id, onClick = { selectedUnit = u }, label = { Text(u.name) })
          }
        }
        if (matchedPricing != null) {
          StatusBadge("تعرفة البئر المفعلة: ${formatMoney(matchedPricing.unitPrice, matchedPricing.currency)}", BadgeTone.EMERALD)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          GoldTextField(qtyText, { qtyText = it }, "الكمية / المدة", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
          GoldTextField(priceText, { priceText = it }, "السعر ($currency)", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
        }
        GoldOutlinedButton(
          text = "إضافة كبند مستقل (للمختلط أو متعدد الوحدات)",
          onClick = {
            val u = selectedUnit ?: return@GoldOutlinedButton
            val q = qtyText.toDoubleOrNull() ?: return@GoldOutlinedButton
            val p = priceText.toDoubleOrNull() ?: return@GoldOutlinedButton
            if (q > 0.0) {
              addedLines += VoucherLineInput(
                itemType = if (u.category == "TIME_UNIT") "TIME" else "QUANTITY",
                unitOptionId = u.id,
                unitName = u.name,
                quantityOrDuration = q,
                conversionFactor = u.conversionFactor,
                unitPrice = p,
                currency = currency,
              )
            }
          },
          modifier = Modifier.fillMaxWidth(),
        )
        addedLines.forEachIndexed { i, l ->
          Text("${i + 1}. ${l.unitName}: ${l.quantityOrDuration} × ${l.unitPrice} (${l.currency})", style = MaterialTheme.typography.bodySmall)
        }
        StatusBadge("الإجمالي المحسوب: ${formatMoney(liveSubtotal, currency)}", BadgeTone.GOLD)

        if (data.cashboxes.isNotEmpty() && data.actor.role != UserRole.WORKER) {
          GoldTextField(initialPaidText, { initialPaidText = it }, "دفعة محصلة فورًا (اختياري)", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          val matchingBoxes = data.cashboxes.filter { it.currency == currency && it.status == "ACTIVE" }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            matchingBoxes.forEach { box ->
              FilterChip(selected = selectedCashbox?.id == box.id, onClick = { selectedCashbox = box }, label = { Text("${box.name} (${box.currency})") })
            }
          }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          Checkbox(checked = approveNow, onCheckedChange = { approveNow = it })
          Text("اعتماد السند فورًا (وإلا يُحفظ كمسودة)", style = MaterialTheme.typography.bodySmall)
        }
        GoldTextField(notes, { notes = it }, "ملاحظات السند")
      }
    },
    confirmButton = {
      GoldPrimaryButton(
        text = "إصدار السند",
        enabled = !isBusy && selectedWell != null && selectedBen != null && liveSubtotal >= 0.0,
        onClick = {
          val w = selectedWell ?: return@GoldPrimaryButton
          val b = selectedBen ?: return@GoldPrimaryButton
          val linesToSubmit =
            if (addedLines.isNotEmpty()) addedLines.toList()
            else {
              val u = selectedUnit ?: return@GoldPrimaryButton
              listOf(
                VoucherLineInput(
                  itemType = if (u.category == "TIME_UNIT") "TIME" else "QUANTITY",
                  unitOptionId = u.id,
                  unitName = u.name,
                  quantityOrDuration = qtyText.toDoubleOrNull() ?: 1.0,
                  conversionFactor = u.conversionFactor,
                  unitPrice = priceText.toDoubleOrNull() ?: 0.0,
                  currency = currency,
                )
              )
            }
          val runningOp = data.operations.firstOrNull { it.wellId == w.id && it.status == "RUNNING" }
          val paid = if (data.actor.role == UserRole.WORKER) 0.0 else (initialPaidText.toDoubleOrNull() ?: 0.0)
          onSubmit(
            w.id,
            b.id,
            runningOp?.id,
            selectedMethod?.id ?: w.calculationMethod,
            linesToSubmit,
            paid,
            if (paid > 0.0) selectedCashbox?.id else null,
            notes,
            approveNow,
          )
        },
        modifier = Modifier.testTag("confirm_create_voucher_button"),
      )
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoucherDetailPane(
  data: FullWorkspaceData,
  voucherId: String,
  viewModel: WaterAppViewModel,
  bondedPrinters: List<BondedPrinterDevice>,
  onRequestBluetoothPermissionAndLoad: () -> Unit,
  onPickAttachmentFor: (ownerType: String, ownerId: String) -> Unit,
  onBack: () -> Unit,
  isBusy: Boolean,
) {
  val context = LocalContext.current
  val voucher = data.vouchers.firstOrNull { it.id == voucherId } ?: return
  var items by remember { mutableStateOf<List<VoucherItemEntity>>(emptyList()) }
  var payments by remember { mutableStateOf<List<PaymentEntity>>(emptyList()) }
  var settlements by remember { mutableStateOf<List<SettlementEntity>>(emptyList()) }
  var showSettlementDialog by remember { mutableStateOf(false) }
  var showCancelDialog by remember { mutableStateOf(false) }
  var showPayDialog by remember { mutableStateOf(false) }
  var reverseTarget by remember { mutableStateOf<PaymentEntity?>(null) }
  var showBluetoothDialog by remember { mutableStateOf(false) }

  val voucherAttachments = data.attachments.filter { it.ownerEntityType == "Voucher" && it.ownerEntityId == voucher.id }
  val canAdminister = data.actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER)
  val canCollect = data.actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.ACCOUNTANT)

  LaunchedEffect(voucherId, voucher.updatedAt, data.payments.size) {
    items = viewModel.getItemsForVoucher(voucherId)
    payments = viewModel.getPaymentsForVoucher(voucherId)
    settlements = viewModel.getSettlementsForVoucher(voucherId)
  }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    TextButton(onClick = onBack) { Text("← العودة لقائمة السندات") }

    LuxuryCard(highlighted = true) {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text(voucher.voucherNumber, style = MaterialTheme.typography.titleLarge, color = BrightGold, fontWeight = FontWeight.Bold)
          StatusBadge(statusArabicLabel(voucher.status), statusTone(voucher.status))
        }
        Text("البئر (نسخة تاريخية): ${voucher.wellNameSnapshot} (${voucher.wellCodeSnapshot})", style = MaterialTheme.typography.bodyMedium)
        Text("المستفيد: ${voucher.beneficiaryNameSnapshot} • ${voucher.beneficiaryPhoneSnapshot}", style = MaterialTheme.typography.bodyMedium)
        Text("طريقة الاحتساب: ${voucher.calculationMethodNameSnapshot} • المُصدر: ${voucher.createdByName}", style = MaterialTheme.typography.bodySmall)
        Text("التاريخ: ${formatArabicTimestamp(voucher.createdAt)}", style = MaterialTheme.typography.labelSmall)
        if (voucher.notes.isNotBlank()) {
          Text("ملاحظات: ${voucher.notes}", style = MaterialTheme.typography.bodySmall)
        }
      }
    }

    SectionHeader("البنود المسجلة (غير قابلة للتعديل الرجعي)")
    items.forEach { item ->
      LuxuryCard {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Column {
            Text(item.unitNameSnapshot, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text("الكمية/المدة: ${item.quantityOrDuration} × ${formatMoney(item.unitPriceSnapshot, item.currency)}", style = MaterialTheme.typography.bodySmall)
          }
          Text(formatMoney(item.lineTotal, item.currency), style = MaterialTheme.typography.titleSmall, color = BrightGold, fontWeight = FontWeight.Bold)
        }
      }
    }

    LuxuryCard {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("المجموع الفرعي: ${formatMoney(voucher.subtotal, voucher.currency)}")
        Text("التسويات/التعديلات: ${formatMoney(voucher.adjustmentTotal, voucher.currency)}")
        Text("الإجمالي النهائي: ${formatMoney(voucher.total, voucher.currency)}", color = BrightGold, fontWeight = FontWeight.Bold)
        Text("المدفوع: ${formatMoney(voucher.paidAmount, voucher.currency)}")
        Text("المتبقي: ${formatMoney(voucher.remainingAmount, voucher.currency)}", fontWeight = FontWeight.Bold)
      }
    }

    // Direct Payment Collection from Voucher Detail
    if (canCollect && voucher.status in setOf("UNPAID", "PARTIAL") && voucher.remainingAmount > 0.0 && data.cashboxes.any { it.currency == voucher.currency && it.status == "ACTIVE" }) {
      GoldPrimaryButton(
        text = "تحصيل دفعة على هذا السند",
        icon = Icons.Rounded.Payments,
        enabled = !isBusy,
        onClick = { showPayDialog = true },
        modifier = Modifier.fillMaxWidth().testTag("voucher_detail_collect_button"),
      )
    }

    // PDF, Share, Print & Bluetooth Thermal Actions
    SectionHeader("التصدير والطباعة والمرفقات")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
      GoldPrimaryButton(
        text = "مشاركة PDF",
        icon = Icons.Rounded.Share,
        onClick = {
          viewModel.generateAndPrintOrShareVoucher(
            activity = context as? Activity,
            voucher = voucher,
            items = items,
            tenantName = data.activeTenant?.name ?: "",
            settings = data.settings,
            shareOnly = true,
          )
        },
        modifier = Modifier.weight(1f),
      )
      GoldOutlinedButton(
        text = "طباعة PDF",
        icon = Icons.Rounded.Print,
        onClick = {
          viewModel.generateAndPrintOrShareVoucher(
            activity = context as? Activity,
            voucher = voucher,
            items = items,
            tenantName = data.activeTenant?.name ?: "",
            settings = data.settings,
            shareOnly = false,
          )
        },
        modifier = Modifier.weight(1f),
      )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
      GoldOutlinedButton(
        text = "طباعة حرارية",
        icon = Icons.Rounded.Bluetooth,
        onClick = {
          onRequestBluetoothPermissionAndLoad()
          showBluetoothDialog = true
        },
        modifier = Modifier.weight(1f),
      )
      GoldOutlinedButton(
        text = "إرفاق صورة (${voucherAttachments.size})",
        icon = Icons.Rounded.AttachFile,
        onClick = { onPickAttachmentFor("Voucher", voucher.id) },
        modifier = Modifier.weight(1f),
      )
    }

    if (voucherAttachments.isNotEmpty()) {
      voucherAttachments.forEach { att ->
        LuxuryCard {
          Text("مرفق: ${att.fileName} (${att.sizeBytes / 1024} KB)", style = MaterialTheme.typography.bodySmall)
        }
      }
    }

    if (canAdminister && voucher.status != "CANCELLED") {
      SectionHeader("إجراءات الاعتماد والتسوية والإلغاء")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        if (voucher.status == "DRAFT") {
          GoldPrimaryButton(
            text = "اعتماد السند",
            enabled = !isBusy,
            onClick = { viewModel.approveDraftVoucher(voucher.id) },
          )
        }
        GoldOutlinedButton(
          text = "تسوية / تعديل مبرر",
          icon = Icons.Rounded.EditNote,
          enabled = !isBusy,
          onClick = { showSettlementDialog = true },
        )
        GoldOutlinedButton(
          text = "إلغاء السند",
          icon = Icons.Rounded.Cancel,
          enabled = !isBusy,
          onClick = { showCancelDialog = true },
          modifier = Modifier.testTag("cancel_voucher_button"),
        )
      }
    }

    if (settlements.isNotEmpty()) {
      SectionHeader("سجل التسويات بعد الاعتماد")
      settlements.forEach { s ->
        LuxuryCard {
          Text("${s.settlementType}: ${formatMoney(s.amount, s.currency)} — السبب: ${s.reason}", style = MaterialTheme.typography.bodySmall)
          Text("من ${s.previousTotal} إلى ${s.newTotal}", style = MaterialTheme.typography.labelSmall)
        }
      }
    }

    if (payments.isNotEmpty()) {
      SectionHeader("المدفوعات المسجلة على السند")
      payments.forEach { p ->
        LuxuryCard {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text(formatMoney(p.amount, p.currency), fontWeight = FontWeight.Bold, color = BrightGold)
              if (p.isReversed) StatusBadge("معكوسة", BadgeTone.CRIMSON)
              else Text(formatArabicTimestamp(p.paidAt), style = MaterialTheme.typography.labelSmall)
            }
            Text("المرجع: ${p.referenceNumber} • الطريقة: ${p.paymentMethod}", style = MaterialTheme.typography.bodySmall)
            if (!p.isReversed && canAdminister) {
              TextButton(onClick = { reverseTarget = p }) { Text("عكس الدفعة") }
            }
          }
        }
      }
    }
  }

  if (showPayDialog) {
    val matchingBoxes = data.cashboxes.filter { it.currency == voucher.currency && it.status == "ACTIVE" }
    var selectedBox by remember { mutableStateOf(matchingBoxes.firstOrNull()) }
    var amountText by rememberSaveable { mutableStateOf(voucher.remainingAmount.toString()) }
    var method by remember { mutableStateOf("CASH") }
    var refNo by rememberSaveable { mutableStateOf("") }
    var payNotes by rememberSaveable { mutableStateOf("") }

    AlertDialog(
      onDismissRequest = { showPayDialog = false },
      title = { Text("تحصيل دفعة للسند ${voucher.voucherNumber}") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("الصندوق (${voucher.currency}):", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            matchingBoxes.forEach { box ->
              FilterChip(selected = selectedBox?.id == box.id, onClick = { selectedBox = box }, label = { Text(box.name) })
            }
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("CASH" to "نقدي", "TRANSFER" to "حوالة", "BANK" to "بنكي").forEach { (mCode, mLbl) ->
              FilterChip(selected = method == mCode, onClick = { method = mCode }, label = { Text(mLbl) })
            }
          }
          GoldTextField(amountText, { amountText = it }, "المبلغ المحصل", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          GoldTextField(refNo, { refNo = it }, "رقم المرجع (اختياري)")
          GoldTextField(payNotes, { payNotes = it }, "ملاحظات")
        }
      },
      confirmButton = {
        GoldPrimaryButton("اعتماد الدفعة", enabled = !isBusy && selectedBox != null, onClick = {
          val box = selectedBox ?: return@GoldPrimaryButton
          viewModel.recordPayment(voucher.id, box.id, amountText.toDoubleOrNull() ?: 0.0, voucher.currency, method, payNotes, refNo)
          showPayDialog = false
        })
      },
      dismissButton = { TextButton(onClick = { showPayDialog = false }) { Text("إلغاء") } },
    )
  }

  if (showSettlementDialog) {
    var sType by remember { mutableStateOf("DISCOUNT") }
    var amtText by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }

    AlertDialog(
      onDismissRequest = { showSettlementDialog = false },
      title = { Text("تسوية / تعديل السند بعد الاعتماد") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = sType == "DISCOUNT", onClick = { sType = "DISCOUNT" }, label = { Text("خصم") })
            FilterChip(selected = sType == "SURCHARGE", onClick = { sType = "SURCHARGE" }, label = { Text("إضافة رسوم") })
          }
          GoldTextField(amtText, { amtText = it }, "المبلغ", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          GoldTextField(reason, { reason = it }, "سبب التعديل (إلزامي لسجل التدقيق)")
        }
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "حفظ التسوية",
          enabled = !isBusy && reason.isNotBlank(),
          onClick = {
            val parsedAmt = amtText.toDoubleOrNull() ?: 0.0
            showSettlementDialog = false
            runWithSensitiveOpGuard(
              context = context,
              requireBiometric = data.settings?.requireBiometricForSensitiveOps == true,
              actionTitle = "تأكيد تسوية السند",
              onError = { viewModel.reportUiMessage(it) },
            ) {
              viewModel.addVoucherSettlement(voucher.id, sType, parsedAmt, reason)
            }
          },
        )
      },
      dismissButton = { TextButton(onClick = { showSettlementDialog = false }) { Text("إلغاء") } },
    )
  }

  if (showCancelDialog) {
    var cancelReason by rememberSaveable { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showCancelDialog = false },
      title = { Text("إلغاء السند ${voucher.voucherNumber}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("الإلغاء يحفظ السند في سجل التدقيق ولا يسمح به إذا كانت هناك مدفوعات غير معكوسة.", style = MaterialTheme.typography.bodySmall)
          GoldTextField(cancelReason, { cancelReason = it }, "سبب الإلغاء (إلزامي)")
        }
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "تأكيد الإلغاء",
          enabled = !isBusy && cancelReason.isNotBlank(),
          onClick = {
            showCancelDialog = false
            runWithSensitiveOpGuard(
              context = context,
              requireBiometric = data.settings?.requireBiometricForSensitiveOps == true,
              actionTitle = "تأكيد إلغاء السند",
              onError = { viewModel.reportUiMessage(it) },
            ) {
              viewModel.cancelVoucher(voucher.id, cancelReason)
            }
          },
          modifier = Modifier.testTag("confirm_cancel_voucher_button"),
        )
      },
      dismissButton = { TextButton(onClick = { showCancelDialog = false }) { Text("تراجع") } },
    )
  }

  val pendingRev = reverseTarget
  if (pendingRev != null) {
    var revReason by rememberSaveable { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { reverseTarget = null },
      title = { Text("عكس الدفعة (${formatMoney(pendingRev.amount, pendingRev.currency)})") },
      text = { GoldTextField(revReason, { revReason = it }, "سبب عكس الدفعة (إلزامي)") },
      confirmButton = {
        GoldPrimaryButton("تأكيد العكس", enabled = !isBusy && revReason.isNotBlank(), onClick = {
          val target = pendingRev
          reverseTarget = null
          runWithSensitiveOpGuard(
            context = context,
            requireBiometric = data.settings?.requireBiometricForSensitiveOps == true,
            actionTitle = "تأكيد عكس الدفعة",
            onError = { viewModel.reportUiMessage(it) },
          ) {
            viewModel.reversePayment(target.id, revReason)
          }
        })
      },
      dismissButton = { TextButton(onClick = { reverseTarget = null }) { Text("إلغاء") } },
    )
  }

  if (showBluetoothDialog) {
    AlertDialog(
      onDismissRequest = { showBluetoothDialog = false },
      title = { Text("اختيار طابعة البلوتوث") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (bondedPrinters.isEmpty()) {
            Text("لا توجد طابعات بلوتوث مقترنة ظاهرة حاليًا. تأكد من اقتران الطابعة في إعدادات الهاتف وتفعيل البلوتوث.", style = MaterialTheme.typography.bodySmall)
          } else {
            bondedPrinters.forEach { d ->
              LuxuryCard(onClick = {
                viewModel.printToBluetooth(d.address, voucher, items, data.activeTenant?.name ?: "")
                showBluetoothDialog = false
              }) {
                Text(d.name, fontWeight = FontWeight.Bold)
                Text(d.address, style = MaterialTheme.typography.labelSmall)
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { onRequestBluetoothPermissionAndLoad() }) { Text("تحديث القائمة") }
      },
      dismissButton = {
        TextButton(onClick = { showBluetoothDialog = false }) { Text("إغلاق") }
      },
    )
  }
}
