package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.data.local.entity.CashboxEntity
import com.example.data.local.entity.PaymentEntity
import com.example.domain.model.CurrencyCode
import com.example.domain.model.RecordStatus
import com.example.domain.model.UserRole
import com.example.domain.model.WellOperatingType
import com.example.ui.components.BadgeTone
import com.example.ui.components.GoldHeroBanner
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
fun PaymentsCollectionScreen(
  data: FullWorkspaceData,
  viewModel: WaterAppViewModel,
  isBusy: Boolean,
) {
  val context = LocalContext.current
  val canReverse = data.actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER)
  var showCollectDialog by remember { mutableStateOf(false) }
  var reverseTarget by remember { mutableStateOf<PaymentEntity?>(null) }

  val collectibleVouchers = data.vouchers.filter { it.status in setOf("UNPAID", "PARTIAL") && it.remainingAmount > 0.0 }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    GoldHeroBanner(
      title = "المدفوعات والتحصيل",
      subtitle = "تحصيل ذري مرتبط بالسند والصندوق وكشف التدقيق دون تجاوز المتبقي.",
      badgeText = "سندات مفتوحة للتحصيل: ${collectibleVouchers.size}",
      icon = Icons.Rounded.Payments,
    )

    GoldPrimaryButton(
      text = "تسجيل دفعة تحصيل جديدة",
      icon = Icons.Rounded.Add,
      enabled = collectibleVouchers.isNotEmpty() && data.cashboxes.any { it.status == "ACTIVE" },
      onClick = { showCollectDialog = true },
      modifier = Modifier.fillMaxWidth().testTag("record_payment_button"),
    )

    SectionHeader("السندات المستحقة للتحصيل")
    if (collectibleVouchers.isEmpty()) {
      LuxuryCard { Text("جميع السندات المعتمدة محصلة بالكامل.") }
    } else {
      collectibleVouchers.forEach { v ->
        LuxuryCard {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
              Text(v.voucherNumber, color = BrightGold, fontWeight = FontWeight.Bold)
              Text(v.beneficiaryNameSnapshot, style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
              Text("المتبقي: ${formatMoney(v.remainingAmount, v.currency)}", fontWeight = FontWeight.Bold)
              Text("الإجمالي: ${formatMoney(v.total, v.currency)}", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }

    SectionHeader("سجل التحصيلات الأخيرة")
    data.payments.take(20).forEach { p ->
      val methodLabel = when (p.paymentMethod) {
        "TRANSFER" -> "حوالة"
        "BANK" -> "إيداع بنكي"
        else -> "نقدي"
      }
      LuxuryCard {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
              Text(formatMoney(p.amount, p.currency), color = BrightGold, fontWeight = FontWeight.Bold)
              Text("المرجع: ${p.referenceNumber} • الطريقة: $methodLabel", style = MaterialTheme.typography.bodySmall)
              if (p.notes.isNotBlank()) Text(p.notes, style = MaterialTheme.typography.labelSmall)
            }
            Column(horizontalAlignment = Alignment.End) {
              if (p.isReversed) {
                StatusBadge("معكوسة", BadgeTone.CRIMSON)
              }
              Text(formatArabicTimestamp(p.paidAt), style = MaterialTheme.typography.labelSmall)
            }
          }
          if (!p.isReversed && canReverse) {
            TextButton(onClick = { reverseTarget = p }) {
              Text("عكس الدفعة")
            }
          }
        }
      }
    }
  }

  if (showCollectDialog) {
    var selectedVoucher by remember { mutableStateOf(collectibleVouchers.firstOrNull()) }
    var selectedCashbox by remember {
      mutableStateOf(
        data.cashboxes.firstOrNull { it.status == "ACTIVE" && it.currency == (selectedVoucher?.currency ?: "YER") }
      )
    }
    var method by remember { mutableStateOf("CASH") }
    var referenceNumber by rememberSaveable { mutableStateOf("") }
    var amountText by rememberSaveable { mutableStateOf(selectedVoucher?.remainingAmount?.toString() ?: "") }
    var notes by rememberSaveable { mutableStateOf("") }

    AlertDialog(
      onDismissRequest = { showCollectDialog = false },
      title = { Text("تحصيل دفعة مالية") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("اختر السند:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            collectibleVouchers.forEach { v ->
              FilterChip(
                selected = selectedVoucher?.id == v.id,
                onClick = {
                  selectedVoucher = v
                  amountText = v.remainingAmount.toString()
                  selectedCashbox = data.cashboxes.firstOrNull { it.status == "ACTIVE" && it.currency == v.currency }
                },
                label = { Text("${v.voucherNumber} (${v.remainingAmount} ${v.currency})") },
              )
            }
          }
          Text("الصندوق المستلم (نفس العملة):", style = MaterialTheme.typography.labelMedium)
          val matchingBoxes = data.cashboxes.filter { it.currency == selectedVoucher?.currency && it.status == "ACTIVE" }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            matchingBoxes.forEach { box ->
              FilterChip(selected = selectedCashbox?.id == box.id, onClick = { selectedCashbox = box }, label = { Text("${box.name} (${box.currency})") })
            }
          }
          Text("طريقة الدفع:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("CASH" to "نقدي", "TRANSFER" to "حوالة", "BANK" to "بنكي").forEach { (mCode, mLbl) ->
              FilterChip(selected = method == mCode, onClick = { method = mCode }, label = { Text(mLbl) })
            }
          }
          GoldTextField(amountText, { amountText = it }, "المبلغ المحصل", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          GoldTextField(referenceNumber, { referenceNumber = it }, "رقم المرجع / الحوالة (اختياري)")
          GoldTextField(notes, { notes = it }, "ملاحظات التحصيل")
        }
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "اعتماد التحصيل",
          enabled = !isBusy && selectedVoucher != null && selectedCashbox != null,
          onClick = {
            val v = selectedVoucher ?: return@GoldPrimaryButton
            val box = selectedCashbox ?: return@GoldPrimaryButton
            viewModel.recordPayment(v.id, box.id, amountText.toDoubleOrNull() ?: 0.0, v.currency, method, notes, referenceNumber)
            showCollectDialog = false
          },
        )
      },
      dismissButton = { TextButton(onClick = { showCollectDialog = false }) { Text("إلغاء") } },
    )
  }

  val pendingReverse = reverseTarget
  if (pendingReverse != null) {
    var reason by rememberSaveable { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { reverseTarget = null },
      title = { Text("عكس دفعة بمبلغ ${formatMoney(pendingReverse.amount, pendingReverse.currency)}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("سيتم خصم المبلغ من الصندوق وإعادة فتح المتبقي على السند مع قيد تدقيق دائم.", style = MaterialTheme.typography.bodySmall)
          GoldTextField(reason, { reason = it }, "سبب العكس (إلزامي)")
        }
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "تأكيد العكس",
          enabled = !isBusy && reason.isNotBlank(),
          onClick = {
            val target = pendingReverse
            reverseTarget = null
            runWithSensitiveOpGuard(
              context = context,
              requireBiometric = data.settings?.requireBiometricForSensitiveOps == true,
              actionTitle = "تأكيد عكس الدفعة",
              onError = { viewModel.reportUiMessage(it) },
            ) {
              viewModel.reversePayment(target.id, reason)
            }
          },
        )
      },
      dismissButton = { TextButton(onClick = { reverseTarget = null }) { Text("إلغاء") } },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CashboxesAndAccountsScreen(
  data: FullWorkspaceData,
  viewModel: WaterAppViewModel,
  isBusy: Boolean,
) {
  val context = LocalContext.current
  val canEditCashboxes = data.actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER)
  var showCreateBox by remember { mutableStateOf(false) }
  var showTransfer by remember { mutableStateOf(false) }
  var showMovement by remember { mutableStateOf(false) }
  var statusTarget by remember { mutableStateOf<Pair<CashboxEntity, RecordStatus>?>(null) }
  var filterCashboxId by remember { mutableStateOf<String?>(null) }

  val activeBoxes = data.cashboxes.filter { it.status == RecordStatus.ACTIVE.name }
  val filteredTransactions =
    if (filterCashboxId == null) data.cashboxTransactions
    else data.cashboxTransactions.filter { it.cashboxId == filterCashboxId }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    GoldHeroBanner(
      title = "الحسابات المالية والصناديق",
      subtitle = "كل عملة معزولة ماليًا بدقة؛ التحويل بين عملات مختلفة يتطلب سعر صرف موثق.",
      badgeText = "الصناديق النشطة: ${activeBoxes.size} / ${data.cashboxes.size}",
      icon = Icons.Rounded.AccountBalanceWallet,
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
      GoldPrimaryButton("إنشاء صندوق", icon = Icons.Rounded.Add, onClick = { showCreateBox = true }, modifier = Modifier.weight(1f))
      GoldOutlinedButton("تحويل صندوقين", icon = Icons.Rounded.SwapHoriz, enabled = activeBoxes.size >= 2, onClick = { showTransfer = true }, modifier = Modifier.weight(1f))
    }
    GoldOutlinedButton("سند قبض / صرف صندوقي", enabled = activeBoxes.isNotEmpty(), onClick = { showMovement = true }, modifier = Modifier.fillMaxWidth())

    SectionHeader("أرصدة الصناديق")
    data.cashboxes.forEach { box ->
      LuxuryCard(highlighted = box.status == RecordStatus.ACTIVE.name) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
              Text(box.name, style = MaterialTheme.typography.titleMedium, color = BrightGold, fontWeight = FontWeight.Bold)
              Text("الرمز: ${box.code} • العملة: ${box.currency}", style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
              Text(formatMoney(box.balance, box.currency), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
              StatusBadge(statusArabicLabel(box.status), statusTone(box.status))
            }
          }
          if (canEditCashboxes) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (box.status == RecordStatus.ACTIVE.name) {
                TextButton(onClick = { statusTarget = box to RecordStatus.SUSPENDED }) { Text("إيقاف مؤقت") }
                TextButton(onClick = { statusTarget = box to RecordStatus.ARCHIVED }) { Text("أرشفة") }
              } else {
                TextButton(onClick = { statusTarget = box to RecordStatus.ACTIVE }) { Text("إعادة تفعيل") }
              }
            }
          }
        }
      }
    }

    SectionHeader("كشف حركات الصناديق")
    if (data.cashboxes.isNotEmpty()) {
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = filterCashboxId == null, onClick = { filterCashboxId = null }, label = { Text("الكل") })
        data.cashboxes.forEach { b ->
          FilterChip(selected = filterCashboxId == b.id, onClick = { filterCashboxId = b.id }, label = { Text(b.name) })
        }
      }
    }
    filteredTransactions.take(25).forEach { tx ->
      LuxuryCard {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Column(modifier = Modifier.weight(1f)) {
            Text(tx.description, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text("${tx.transactionType} • ${formatArabicTimestamp(tx.createdAt)}", style = MaterialTheme.typography.labelSmall)
          }
          Text(formatMoney(tx.amount, tx.currency), color = BrightGold, fontWeight = FontWeight.Bold)
        }
      }
    }
  }

  val pendingBoxStatus = statusTarget
  if (pendingBoxStatus != null) {
    var reason by rememberSaveable { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { statusTarget = null },
      title = { Text("تحديث حالة «${pendingBoxStatus.first.name}» إلى ${pendingBoxStatus.second.arabicLabel}") },
      text = { GoldTextField(reason, { reason = it }, "السبب (إلزامي)") },
      confirmButton = {
        GoldPrimaryButton("تأكيد", enabled = !isBusy && reason.isNotBlank(), onClick = {
          viewModel.changeCashboxStatus(pendingBoxStatus.first.id, pendingBoxStatus.second, reason)
          statusTarget = null
        })
      },
      dismissButton = { TextButton(onClick = { statusTarget = null }) { Text("إلغاء") } },
    )
  }

  if (showCreateBox) {
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var openBal by rememberSaveable { mutableStateOf("0") }
    var currency by remember { mutableStateOf(CurrencyCode.YER) }

    AlertDialog(
      onDismissRequest = { showCreateBox = false },
      title = { Text("إنشاء صندوق جديد") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          GoldTextField(code, { code = it }, "رمز الصندوق")
          GoldTextField(name, { name = it }, "اسم الصندوق")
          GoldTextField(openBal, { openBal = it }, "الرصيد الافتتاحي", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CurrencyCode.entries.forEach { c -> FilterChip(selected = currency == c, onClick = { currency = c }, label = { Text(c.name) }) }
          }
        }
      },
      confirmButton = {
        GoldPrimaryButton("حفظ", enabled = !isBusy, onClick = {
          viewModel.createCashbox(code, name, currency, openBal.toDoubleOrNull() ?: 0.0)
          showCreateBox = false
        })
      },
      dismissButton = { TextButton(onClick = { showCreateBox = false }) { Text("إلغاء") } },
    )
  }

  if (showMovement) {
    var box by remember { mutableStateOf(activeBoxes.firstOrNull()) }
    var type by remember { mutableStateOf("RECEIPT") }
    var amt by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf("") }

    AlertDialog(
      onDismissRequest = { showMovement = false },
      title = { Text("حركة قبض / صرف صندوقية") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = type == "RECEIPT", onClick = { type = "RECEIPT" }, label = { Text("إيداع / قبض") })
            FilterChip(selected = type == "DISBURSEMENT", onClick = { type = "DISBURSEMENT" }, label = { Text("سحب / صرف") })
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            activeBoxes.forEach { b -> FilterChip(selected = box?.id == b.id, onClick = { box = b }, label = { Text("${b.name} (${b.currency})") }) }
          }
          GoldTextField(amt, { amt = it }, "المبلغ", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          GoldTextField(desc, { desc = it }, "البيان / السبب")
        }
      },
      confirmButton = {
        GoldPrimaryButton("تنفيذ", enabled = !isBusy && box != null, onClick = {
          box?.let { viewModel.recordCashboxMovement(it.id, type, amt.toDoubleOrNull() ?: 0.0, desc) }
          showMovement = false
        })
      },
      dismissButton = { TextButton(onClick = { showMovement = false }) { Text("إلغاء") } },
    )
  }

  if (showTransfer) {
    var fromBox by remember { mutableStateOf(activeBoxes.firstOrNull()) }
    var toBox by remember { mutableStateOf(activeBoxes.getOrNull(1)) }
    var amt by rememberSaveable { mutableStateOf("") }
    var rate by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }

    AlertDialog(
      onDismissRequest = { showTransfer = false },
      title = { Text("تحويل متوازن بين صندوقين") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("من صندوق:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            activeBoxes.forEach { b -> FilterChip(selected = fromBox?.id == b.id, onClick = { fromBox = b }, label = { Text("${b.name} (${b.currency})") }) }
          }
          Text("إلى صندوق:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            activeBoxes.forEach { b -> FilterChip(selected = toBox?.id == b.id, onClick = { toBox = b }, label = { Text("${b.name} (${b.currency})") }) }
          }
          GoldTextField(amt, { amt = it }, "المبلغ المحوّل", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          if (fromBox?.currency != toBox?.currency) {
            GoldTextField(rate, { rate = it }, "سعر الصرف الصريح (${fromBox?.currency} -> ${toBox?.currency})", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          }
          GoldTextField(reason, { reason = it }, "سبب التحويل")
        }
      },
      confirmButton = {
        GoldPrimaryButton("ترحيل التحويل", enabled = !isBusy && fromBox != null && toBox != null, onClick = {
          val f = fromBox
          val t = toBox
          val parsedAmt = amt.toDoubleOrNull() ?: 0.0
          val parsedRate = rate.toDoubleOrNull()
          showTransfer = false
          if (f != null && t != null) {
            runWithSensitiveOpGuard(
              context = context,
              requireBiometric = data.settings?.requireBiometricForSensitiveOps == true,
              actionTitle = "تأكيد التحويل بين الصناديق",
              onError = { viewModel.reportUiMessage(it) },
            ) {
              viewModel.transferBetweenCashboxes(f.id, t.id, parsedAmt, parsedRate, reason)
            }
          }
        })
      },
      dismissButton = { TextButton(onClick = { showTransfer = false }) { Text("إلغاء") } },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpensesAndFuelScreen(
  data: FullWorkspaceData,
  viewModel: WaterAppViewModel,
  onPickAttachmentFor: (ownerType: String, ownerId: String) -> Unit,
  isBusy: Boolean,
) {
  var selectedTab by rememberSaveable { mutableIntStateOf(0) }
  var showAddExpense by remember { mutableStateOf(false) }
  var showAddFuel by remember { mutableStateOf(false) }

  val nonSolarWells = data.wells.filter { it.operatingSystemType != WellOperatingType.SOLAR.name }

  Column(modifier = Modifier.fillMaxSize()) {
    TabRow(selectedTabIndex = selectedTab) {
      Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("المصروفات (${data.expenses.size})") })
      Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("الوقود والطاقة (${data.fuelRecords.size})") })
    }

    Column(
      modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (selectedTab == 0) {
        GoldPrimaryButton("تسجيل مصروف جديد", icon = Icons.Rounded.Add, onClick = { showAddExpense = true }, modifier = Modifier.fillMaxWidth())
        data.expenses.forEach { e ->
          val attCount = data.attachments.count { it.ownerEntityType == "Expense" && it.ownerEntityId == e.id }
          LuxuryCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(e.description, fontWeight = FontWeight.Bold)
                  Text("${e.expenseType} • ${formatArabicTimestamp(e.expenseDate)}", style = MaterialTheme.typography.bodySmall)
                }
                Text(formatMoney(e.amount, e.currency), color = BrightGold, fontWeight = FontWeight.Bold)
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (attCount > 0) {
                  StatusBadge("مرفقات: $attCount", BadgeTone.EMERALD)
                } else {
                  Spacer(Modifier.height(1.dp))
                }
                TextButton(onClick = { onPickAttachmentFor("Expense", e.id) }) {
                  Text("إرفاق فاتورة")
                }
              }
            }
          }
        }
      } else {
        if (nonSolarWells.isEmpty()) {
          LuxuryCard {
            StatusBadge("جميع الآبار تعمل بالطاقة الشمسية", BadgeTone.EMERALD)
            Spacer(Modifier.height(6.dp))
            Text("يتم إخفاء نماذج شراء الديزل تلقائيًا عند عدم وجود آبار ديزل أو مختلطة.", style = MaterialTheme.typography.bodySmall)
          }
        } else {
          GoldPrimaryButton("تسجيل توريد وقود لبئر ديزل/مختلط", icon = Icons.Rounded.LocalGasStation, onClick = { showAddFuel = true }, modifier = Modifier.fillMaxWidth())
        }
        data.fuelRecords.forEach { f ->
          LuxuryCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Column {
                Text("${f.fuelType} — ${f.quantityLiters} لتر", fontWeight = FontWeight.Bold)
                Text(formatArabicTimestamp(f.purchasedAt), style = MaterialTheme.typography.labelSmall)
              }
              Text(formatMoney(f.totalCost, f.currency), color = BrightGold, fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }
  }

  if (showAddExpense) {
    var box by remember { mutableStateOf(data.cashboxes.firstOrNull { it.status == "ACTIVE" }) }
    var wellId by remember { mutableStateOf<String?>(null) }
    var type by remember { mutableStateOf("OPERATIONS") }
    var amount by rememberSaveable { mutableStateOf("") }
    var vendor by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf("") }

    AlertDialog(
      onDismissRequest = { showAddExpense = false },
      title = { Text("تسجيل مصروف مالي") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("الصندوق:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.cashboxes.filter { it.status == "ACTIVE" }.forEach { b -> FilterChip(selected = box?.id == b.id, onClick = { box = b }, label = { Text("${b.name} (${b.currency})") }) }
          }
          Text("ربط ببئر (اختياري):", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.wells.forEach { w -> FilterChip(selected = wellId == w.id, onClick = { wellId = if (wellId == w.id) null else w.id }, label = { Text(w.name) }) }
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("OPERATIONS" to "تشغيل", "MAINTENANCE" to "صيانة", "FUEL" to "وقود").forEach { (c, lbl) ->
              FilterChip(selected = type == c, onClick = { type = c }, label = { Text(lbl) })
            }
          }
          GoldTextField(amount, { amount = it }, "المبلغ", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          GoldTextField(vendor, { vendor = it }, "المورد / المستلم")
          GoldTextField(desc, { desc = it }, "البيان / الوصف")
        }
      },
      confirmButton = {
        GoldPrimaryButton("حفظ المصروف", enabled = !isBusy && box != null, onClick = {
          box?.let { b ->
            viewModel.recordExpense(wellId, b.id, type, amount.toDoubleOrNull() ?: 0.0, b.currency, vendor, desc)
          }
          showAddExpense = false
        })
      },
      dismissButton = { TextButton(onClick = { showAddExpense = false }) { Text("إلغاء") } },
    )
  }

  if (showAddFuel) {
    var well by remember { mutableStateOf(nonSolarWells.firstOrNull()) }
    var box by remember { mutableStateOf(data.cashboxes.firstOrNull { it.status == "ACTIVE" }) }
    var liters by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var supplier by rememberSaveable { mutableStateOf("") }

    AlertDialog(
      onDismissRequest = { showAddFuel = false },
      title = { Text("شراء وقود لبئر ديزل / مختلط") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            nonSolarWells.forEach { w -> FilterChip(selected = well?.id == w.id, onClick = { well = w }, label = { Text(w.name) }) }
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.cashboxes.filter { it.status == "ACTIVE" }.forEach { b -> FilterChip(selected = box?.id == b.id, onClick = { box = b }, label = { Text("${b.name} (${b.currency})") }) }
          }
          GoldTextField(liters, { liters = it }, "الكمية باللتر", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          GoldTextField(price, { price = it }, "سعر اللتر", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          GoldTextField(supplier, { supplier = it }, "المورد")
        }
      },
      confirmButton = {
        GoldPrimaryButton("تسجيل الوقود", enabled = !isBusy && well != null, onClick = {
          well?.let { w ->
            viewModel.recordFuel(w.id, "ديزل", liters.toDoubleOrNull() ?: 0.0, price.toDoubleOrNull() ?: 0.0, box?.currency ?: "YER", supplier, box?.id)
          }
          showAddFuel = false
        })
      },
      dismissButton = { TextButton(onClick = { showAddFuel = false }) { Text("إلغاء") } },
    )
  }
}
