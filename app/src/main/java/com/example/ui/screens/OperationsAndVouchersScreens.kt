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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.BeneficiaryEntity
import com.example.data.local.entity.OperationEntity
import com.example.domain.model.RecordStatus
import com.example.domain.model.UserRole
import com.example.domain.model.WellOperatingType
import com.example.printing.BondedPrinterDevice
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
import com.example.ui.components.statusArabicLabel
import com.example.ui.components.statusTone
import com.example.ui.theme.BrightGold
import com.example.viewmodel.FullWorkspaceData
import com.example.viewmodel.WaterAppViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BeneficiariesScreen(
  data: FullWorkspaceData,
  viewModel: WaterAppViewModel,
  isBusy: Boolean,
) {
  val canEdit = data.actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER)
  var showAddDialog by remember { mutableStateOf(false) }
  var editingBen by remember { mutableStateOf<BeneficiaryEntity?>(null) }
  var statementBen by remember { mutableStateOf<BeneficiaryEntity?>(null) }
  var searchQuery by rememberSaveable { mutableStateOf("") }

  val filtered =
    data.beneficiaries.filter {
      searchQuery.isBlank() || it.fullName.contains(searchQuery, true) || it.phone.contains(searchQuery) || it.code.contains(searchQuery, true)
    }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    GoldHeroBanner(
      title = "المستفيدون",
      subtitle = "إدارة قاعدة بيانات المستفيدين ومتابعة مديونياتهم وكشوف حساباتهم المرتبطة بالسندات.",
      badgeText = "الإجمالي: ${data.beneficiaries.size}",
      icon = Icons.Rounded.People,
    )
    GoldPrimaryButton(
      text = "إضافة مستفيد جديد",
      icon = Icons.Rounded.Add,
      onClick = { showAddDialog = true },
      modifier = Modifier.fillMaxWidth().testTag("add_beneficiary_button"),
    )
    GoldTextField(searchQuery, { searchQuery = it }, "بحث بالاسم أو الهاتف أو الرمز")

    filtered.forEach { ben ->
      val benVouchers = data.vouchers.filter { it.beneficiaryId == ben.id && it.status !in setOf("DRAFT", "CANCELLED") }
      val debt = benVouchers.sumOf { it.remainingAmount }
      val currency = benVouchers.firstOrNull()?.currency ?: (data.activeTenant?.defaultCurrency ?: "YER")
      LuxuryCard(onClick = { statementBen = ben }) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
              Text(ben.fullName, style = MaterialTheme.typography.titleMedium, color = BrightGold, fontWeight = FontWeight.Bold)
              Text("الرمز: ${ben.code} • الهاتف: ${ben.phone}", style = MaterialTheme.typography.bodySmall)
              if (ben.address.isNotBlank()) Text("العنوان: ${ben.address}", style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
              StatusBadge(statusArabicLabel(ben.status), statusTone(ben.status))
              Spacer(Modifier.height(4.dp))
              Text("المتبقي: ${formatMoney(debt, currency)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { statementBen = ben }) { Text("كشف الحساب (${benVouchers.size})") }
            if (canEdit) {
              TextButton(onClick = { editingBen = ben }) { Text("تعديل البيانات") }
            }
          }
        }
      }
    }
  }

  if (showAddDialog) {
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var wellId by remember { mutableStateOf<String?>(data.wells.firstOrNull()?.id) }

    AlertDialog(
      onDismissRequest = { showAddDialog = false },
      title = { Text("تسجيل مستفيد جديد") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          GoldTextField(code, { code = it }, "رمز المستفيد (مثال: B-101)")
          GoldTextField(name, { name = it }, "الاسم الكامل")
          GoldTextField(phone, { phone = it }, "رقم الهاتف", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
          GoldTextField(address, { address = it }, "العنوان")
          Text("ربط ببئر (اختياري):", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.wells.forEach { w ->
              FilterChip(selected = wellId == w.id, onClick = { wellId = if (wellId == w.id) null else w.id }, label = { Text(w.name) })
            }
          }
        }
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "حفظ المستفيد",
          enabled = !isBusy,
          onClick = {
            viewModel.createBeneficiary(code, name, phone, address, wellId)
            showAddDialog = false
          },
        )
      },
      dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("إلغاء") } },
    )
  }

  val targetEditBen = editingBen
  if (targetEditBen != null) {
    var name by rememberSaveable(targetEditBen.id) { mutableStateOf(targetEditBen.fullName) }
    var phone by rememberSaveable(targetEditBen.id) { mutableStateOf(targetEditBen.phone) }
    var address by rememberSaveable(targetEditBen.id) { mutableStateOf(targetEditBen.address) }
    var notes by rememberSaveable(targetEditBen.id) { mutableStateOf(targetEditBen.notes) }
    var wellId by remember(targetEditBen.id) { mutableStateOf(targetEditBen.wellId) }
    var status by remember(targetEditBen.id) { mutableStateOf(RecordStatus.fromString(targetEditBen.status)) }

    AlertDialog(
      onDismissRequest = { editingBen = null },
      title = { Text("تعديل بيانات «${targetEditBen.fullName}»") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          GoldTextField(name, { name = it }, "الاسم الكامل")
          GoldTextField(phone, { phone = it }, "رقم الهاتف", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
          GoldTextField(address, { address = it }, "العنوان")
          GoldTextField(notes, { notes = it }, "ملاحظات")
          Text("البئر المرتبط:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.wells.forEach { w ->
              FilterChip(selected = wellId == w.id, onClick = { wellId = if (wellId == w.id) null else w.id }, label = { Text(w.name) })
            }
          }
          Text("الحالة:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RecordStatus.entries.forEach { st ->
              FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st.arabicLabel) })
            }
          }
        }
      },
      confirmButton = {
        GoldPrimaryButton("حفظ التعديل", enabled = !isBusy && name.isNotBlank() && phone.isNotBlank(), onClick = {
          viewModel.updateBeneficiary(targetEditBen.id, name, phone, address, notes, wellId, status)
          editingBen = null
        })
      },
      dismissButton = { TextButton(onClick = { editingBen = null }) { Text("إلغاء") } },
    )
  }

  val targetStmtBen = statementBen
  if (targetStmtBen != null) {
    val benVouchers = data.vouchers.filter { it.beneficiaryId == targetStmtBen.id }
    val activeVouchers = benVouchers.filter { it.status !in setOf("DRAFT", "CANCELLED") }
    val currency = activeVouchers.firstOrNull()?.currency ?: (data.activeTenant?.defaultCurrency ?: "YER")
    val totalBilled = activeVouchers.sumOf { it.total }
    val totalPaid = activeVouchers.sumOf { it.paidAmount }
    val totalRemaining = activeVouchers.sumOf { it.remainingAmount }

    AlertDialog(
      onDismissRequest = { statementBen = null },
      title = { Text("كشف حساب: ${targetStmtBen.fullName}") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("إجمالي المفوتر: ${formatMoney(totalBilled, currency)}", fontWeight = FontWeight.Bold)
          Text("إجمالي المدفوع: ${formatMoney(totalPaid, currency)}")
          Text("المتبقي المستحق: ${formatMoney(totalRemaining, currency)}", color = BrightGold, fontWeight = FontWeight.Bold)
          Spacer(Modifier.height(6.dp))
          if (benVouchers.isEmpty()) {
            Text("لا توجد سندات مسجلة لهذا المستفيد.", style = MaterialTheme.typography.bodySmall)
          } else {
            benVouchers.forEach { v ->
              LuxuryCard {
                Text("${v.voucherNumber} • ${statusArabicLabel(v.status)}", color = BrightGold, fontWeight = FontWeight.Bold)
                Text("الإجمالي: ${formatMoney(v.total, v.currency)} | متبقي: ${formatMoney(v.remainingAmount, v.currency)}", style = MaterialTheme.typography.bodySmall)
                Text(formatArabicTimestamp(v.createdAt), style = MaterialTheme.typography.labelSmall)
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { statementBen = null }) { Text("إغلاق") }
      },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OperationsAndPumpingScreen(
  data: FullWorkspaceData,
  viewModel: WaterAppViewModel,
  isBusy: Boolean,
  onOpenVouchers: () -> Unit,
) {
  var selectedTab by rememberSaveable { mutableIntStateOf(0) }
  var showStartDialog by remember { mutableStateOf(false) }
  var finishTargetOp by remember { mutableStateOf<OperationEntity?>(null) }

  Column(modifier = Modifier.fillMaxSize()) {
    TabRow(selectedTabIndex = selectedTab) {
      Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("دورات التشغيل (${data.operations.size})") })
      Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("سجل التسليمات (${data.deliveries.size})") })
    }

    Column(
      modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      GoldHeroBanner(
        title = "التشغيل والضخ والتسليم",
        subtitle = "تكييف الحقول تلقائيًا حسب نظام تشغيل البئر (شمسي / ديزل / مختلط).",
        badgeText = "دورات نشطة: ${data.operations.count { it.status == "RUNNING" }}",
        icon = Icons.Rounded.Opacity,
      )

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        GoldPrimaryButton(
          text = "بدء تشغيل بئر",
          icon = Icons.Rounded.PlayArrow,
          onClick = { showStartDialog = true },
          modifier = Modifier.weight(1f).testTag("start_operation_button"),
        )
        GoldOutlinedButton(
          text = "إصدار سند تسليم",
          icon = Icons.Rounded.ReceiptLong,
          onClick = onOpenVouchers,
          modifier = Modifier.weight(1f),
        )
      }

      if (selectedTab == 0) {
        SectionHeader("سجل دورات التشغيل", "ربط مباشر بالآبار والسندات")
        data.operations.forEach { op ->
          val wellName = data.wells.firstOrNull { it.id == op.wellId }?.name ?: op.wellId
          LuxuryCard(highlighted = op.status == "RUNNING") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(wellName, style = MaterialTheme.typography.titleMedium, color = BrightGold, fontWeight = FontWeight.Bold)
                  Text("الطاقة: ${WellOperatingType.fromString(op.energySource).arabicLabel}", style = MaterialTheme.typography.bodySmall)
                  Text("البدء: ${formatArabicTimestamp(op.startedAt)}", style = MaterialTheme.typography.labelSmall)
                  if (op.endedAt != null) {
                    Text("الانتهاء: ${formatArabicTimestamp(op.endedAt)}", style = MaterialTheme.typography.labelSmall)
                  }
                }
                StatusBadge(statusArabicLabel(op.status), statusTone(op.status))
              }
              if (op.energySource != "SOLAR" && op.fuelReadingStart != null) {
                val endPart = op.fuelReadingEnd?.let { " | عند الانتهاء: $it لتر" } ?: ""
                Text("قراءة الوقود عند البدء: ${op.fuelReadingStart} لتر$endPart", style = MaterialTheme.typography.bodySmall)
              }
              if (op.notes.isNotBlank()) {
                Text("ملاحظات: ${op.notes}", style = MaterialTheme.typography.labelSmall)
              }
              if (op.status == "RUNNING") {
                GoldOutlinedButton(
                  text = "إنهاء دورة التشغيل",
                  icon = Icons.Rounded.Stop,
                  enabled = !isBusy,
                  onClick = { finishTargetOp = op },
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
          }
        }
      } else {
        SectionHeader("سجل التسليمات المرتبطة بالضخ والسندات")
        if (data.deliveries.isEmpty()) {
          LuxuryCard { Text("لا توجد تسليمات مياه مسجلة بعد. يتم إنشاء التسليم تلقائيًا عند إصدار السند.") }
        } else {
          data.deliveries.forEach { d ->
            val wellName = data.wells.firstOrNull { it.id == d.wellId }?.name ?: d.wellId
            val benName = data.beneficiaries.firstOrNull { it.id == d.beneficiaryId }?.fullName ?: d.beneficiaryId
            val voucher = data.vouchers.firstOrNull { it.id == d.voucherId }
            val voucherNo = voucher?.voucherNumber ?: d.voucherId
            LuxuryCard {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("$benName • $wellName", color = BrightGold, fontWeight = FontWeight.Bold)
                  val summaryText =
                    voucher?.let { "${it.calculationMethodNameSnapshot} • الإجمالي: ${formatMoney(it.total, it.currency)}" }
                      ?: "تسليم مياه مسجل"
                  Text(summaryText, style = MaterialTheme.typography.bodySmall)
                  Text("السند المرتبط: $voucherNo • ${formatArabicTimestamp(d.deliveredAt)}", style = MaterialTheme.typography.labelSmall)
                  if (d.notes.isNotBlank()) {
                    Text("ملاحظات: ${d.notes}", style = MaterialTheme.typography.labelSmall)
                  }
                }
                StatusBadge(statusArabicLabel(d.status), statusTone(d.status))
              }
            }
          }
        }
      }
    }
  }

  if (showStartDialog) {
    val activeWells = data.wells.filter { it.status == "ACTIVE" }
    var selectedWell by remember { mutableStateOf(activeWells.firstOrNull()) }
    var fuelStart by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }

    AlertDialog(
      onDismissRequest = { showStartDialog = false },
      title = { Text("بدء دورة ضخ جديدة") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("اختر البئر النشط:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            activeWells.forEach { w ->
              FilterChip(selected = selectedWell?.id == w.id, onClick = { selectedWell = w }, label = { Text(w.name) })
            }
          }
          val isSolar = selectedWell?.operatingSystemType == "SOLAR"
          if (!isSolar && selectedWell != null) {
            GoldTextField(fuelStart, { fuelStart = it }, "قراءة عداد الديزل قبل التشغيل (لتر)", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          } else if (selectedWell != null) {
            StatusBadge("بئر طاقة شمسية — تم إخفاء حقول الوقود تلقائيًا", BadgeTone.EMERALD)
          }
          GoldTextField(notes, { notes = it }, "ملاحظات التشغيل")
        }
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "بدء الضخ",
          enabled = !isBusy && selectedWell != null,
          onClick = {
            selectedWell?.let { w ->
              viewModel.startOperation(w.id, w.operatingSystemType, fuelStart.toDoubleOrNull(), notes)
            }
            showStartDialog = false
          },
        )
      },
      dismissButton = { TextButton(onClick = { showStartDialog = false }) { Text("إلغاء") } },
    )
  }

  val targetOp = finishTargetOp
  if (targetOp != null) {
    val isSolar = targetOp.energySource.uppercase() == "SOLAR"
    var fuelEnd by rememberSaveable(targetOp.id) { mutableStateOf("") }
    var closeNotes by rememberSaveable(targetOp.id) { mutableStateOf("") }

    AlertDialog(
      onDismissRequest = { finishTargetOp = null },
      title = { Text("إنهاء دورة التشغيل") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (!isSolar) {
            GoldTextField(fuelEnd, { fuelEnd = it }, "قراءة عداد الوقود عند الانتهاء (لتر)", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          } else {
            StatusBadge("بئر طاقة شمسية — لا يلزم إدخال قراءة وقود", BadgeTone.EMERALD)
          }
          GoldTextField(closeNotes, { closeNotes = it }, "ملاحظات الإغلاق (اختياري)")
        }
      },
      confirmButton = {
        GoldPrimaryButton("إنهاء الدورة", enabled = !isBusy, onClick = {
          viewModel.finishOperation(targetOp.id, fuelEnd.toDoubleOrNull(), closeNotes)
          finishTargetOp = null
        })
      },
      dismissButton = { TextButton(onClick = { finishTargetOp = null }) { Text("إلغاء") } },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VouchersWorkspaceScreen(
  data: FullWorkspaceData,
  viewModel: WaterAppViewModel,
  selectedVoucherId: String?,
  bondedPrinters: List<BondedPrinterDevice>,
  onRequestBluetoothPermissionAndLoad: () -> Unit,
  onPickAttachmentFor: (ownerType: String, ownerId: String) -> Unit,
  isBusy: Boolean,
) {
  var showBuilderDialog by remember { mutableStateOf(false) }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var statusFilter by rememberSaveable { mutableStateOf("ALL") }

  val selectedVoucher = data.vouchers.firstOrNull { it.id == selectedVoucherId }

  if (selectedVoucher != null) {
    VoucherDetailPane(
      data = data,
      voucherId = selectedVoucher.id,
      viewModel = viewModel,
      bondedPrinters = bondedPrinters,
      onRequestBluetoothPermissionAndLoad = onRequestBluetoothPermissionAndLoad,
      onPickAttachmentFor = onPickAttachmentFor,
      onBack = { viewModel.selectVoucherDetail(null) },
      isBusy = isBusy,
    )
    return
  }

  val filteredVouchers =
    data.vouchers.filter { v ->
      (statusFilter == "ALL" || v.status == statusFilter) &&
        (searchQuery.isBlank() ||
          v.voucherNumber.contains(searchQuery, true) ||
          v.beneficiaryNameSnapshot.contains(searchQuery, true) ||
          v.wellNameSnapshot.contains(searchQuery, true))
    }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    GoldHeroBanner(
      title = "السندات والفواتير",
      subtitle = "كل سند يوثّق البئر، المستفيد، الوحدة، السعر التاريخي، والدفع تلقائيًا.",
      badgeText = "إجمالي السندات: ${data.vouchers.size}",
      icon = Icons.Rounded.ReceiptLong,
    )

    GoldPrimaryButton(
      text = "إصدار سند تسليم مياه جديد",
      icon = Icons.Rounded.Add,
      onClick = { showBuilderDialog = true },
      modifier = Modifier.fillMaxWidth().testTag("new_voucher_button"),
    )

    GoldTextField(searchQuery, { searchQuery = it }, "بحث برقم السند أو اسم المستفيد أو البئر")

    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      listOf("ALL" to "الكل", "UNPAID" to "غير مدفوع", "PARTIAL" to "جزئي", "PAID" to "مدفوع", "DRAFT" to "مسودة", "CANCELLED" to "ملغى")
        .forEach { (code, label) ->
          FilterChip(selected = statusFilter == code, onClick = { statusFilter = code }, label = { Text(label) })
        }
    }

    filteredVouchers.forEach { v ->
      LuxuryCard(onClick = { viewModel.selectVoucherDetail(v.id) }) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Column(modifier = Modifier.weight(1f)) {
            Text(v.voucherNumber, style = MaterialTheme.typography.titleMedium, color = BrightGold, fontWeight = FontWeight.Bold)
            Text("${v.beneficiaryNameSnapshot} • ${v.wellNameSnapshot}", style = MaterialTheme.typography.bodySmall)
            Text(formatArabicTimestamp(v.createdAt), style = MaterialTheme.typography.labelSmall)
          }
          Column(horizontalAlignment = Alignment.End) {
            StatusBadge(statusArabicLabel(v.status), statusTone(v.status))
            Spacer(Modifier.height(4.dp))
            Text(formatMoney(v.total, v.currency), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (v.remainingAmount > 0.0) {
              Text("متبقي: ${formatMoney(v.remainingAmount, v.currency)}", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }
  }

  if (showBuilderDialog) {
    CreateVoucherDialog(
      data = data,
      isBusy = isBusy,
      onDismiss = { showBuilderDialog = false },
      onSubmit = { wellId, benId, opId, methodId, lines, initialPay, cashboxId, notes, approve ->
        viewModel.createDeliveryVoucher(wellId, benId, opId, methodId, lines, initialPay, cashboxId, notes, approve)
        showBuilderDialog = false
      },
    )
  }
}
