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
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.PriceChange
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import com.example.domain.model.CalculationMethodType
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
import com.example.ui.components.formatMoney
import com.example.ui.components.statusArabicLabel
import com.example.ui.components.statusTone
import com.example.ui.theme.BrightGold
import com.example.viewmodel.FullWorkspaceData
import com.example.viewmodel.WaterAppViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TenantsManagementScreen(
  data: FullWorkspaceData,
  viewModel: WaterAppViewModel,
  isBusy: Boolean,
) {
  var showCreateDialog by remember { mutableStateOf(false) }
  var statusTarget by remember { mutableStateOf<Pair<String, RecordStatus>?>(null) }
  var statusTargetName by remember { mutableStateOf("") }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    GoldHeroBanner(
      title = "إدارة المؤسسات",
      subtitle = "إنشاء مؤسسات المياه، إصدار دعوات المدراء، وضبط الحالة التشغيلية بعزل كامل.",
      badgeText = "عدد المؤسسات: ${data.allTenantsForDeveloper.size}",
      icon = Icons.Rounded.Business,
    )

    GoldPrimaryButton(
      text = "إنشاء مؤسسة وإصدار كود دعوة مدير",
      icon = Icons.Rounded.Add,
      onClick = { showCreateDialog = true },
      modifier = Modifier.fillMaxWidth().testTag("create_tenant_button"),
    )

    if (data.developerInvitations.isNotEmpty()) {
      SectionHeader("دعوات التفعيل الصادرة", "أكواد التفعيل الأول بدون SMS")
      data.developerInvitations.take(6).forEach { inv ->
        LuxuryCard {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
              Text("${inv.targetName} (${inv.targetPhone})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
              Text("كود التفعيل: ${inv.inviteCode}", style = MaterialTheme.typography.titleMedium, color = BrightGold)
              Text("الدور: ${UserRole.fromString(inv.role).arabicLabel}", style = MaterialTheme.typography.bodySmall)
            }
            StatusBadge(statusArabicLabel(inv.status), statusTone(inv.status))
          }
        }
      }
    }

    SectionHeader("قائمة المؤسسات", "اختر مؤسسة لإدارة آبارها وسجلاتها")
    data.allTenantsForDeveloper.forEach { tenant ->
      val isSelected = tenant.id == data.activeTenant?.id
      LuxuryCard(highlighted = isSelected) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
              Text(tenant.name, style = MaterialTheme.typography.titleMedium, color = BrightGold, fontWeight = FontWeight.Bold)
              Text("الرمز: ${tenant.code}  •  المدير: ${tenant.ownerName} (${tenant.phone})", style = MaterialTheme.typography.bodySmall)
            }
            StatusBadge(statusArabicLabel(tenant.status), statusTone(tenant.status))
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GoldOutlinedButton(
              text = if (isSelected) "المؤسسة النشطة" else "فتح سياق المؤسسة",
              onClick = { viewModel.selectDeveloperTenant(tenant.id) },
            )
            if (tenant.status == RecordStatus.ACTIVE.name) {
              TextButton(onClick = {
                statusTarget = tenant.id to RecordStatus.SUSPENDED
                statusTargetName = tenant.name
              }) { Text("إيقاف") }
            } else {
              TextButton(onClick = {
                statusTarget = tenant.id to RecordStatus.ACTIVE
                statusTargetName = tenant.name
              }) { Text("تفعيل") }
            }
            if (tenant.status != RecordStatus.ARCHIVED.name) {
              TextButton(onClick = {
                statusTarget = tenant.id to RecordStatus.ARCHIVED
                statusTargetName = tenant.name
              }) { Text("أرشفة") }
            }
          }
        }
      }
    }
  }

  if (showCreateDialog) {
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var owner by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var currency by remember { mutableStateOf(CurrencyCode.YER) }

    AlertDialog(
      onDismissRequest = { showCreateDialog = false },
      title = { Text("إنشاء مؤسسة جديدة") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          GoldTextField(code, { code = it }, "رمز المؤسسة (مثال: WTR-01)")
          GoldTextField(name, { name = it }, "اسم المؤسسة")
          GoldTextField(owner, { owner = it }, "اسم المدير المسؤول")
          GoldTextField(phone, { phone = it }, "رقم هاتف المدير", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
          GoldTextField(address, { address = it }, "العنوان")
          Text("العملة الافتراضية:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CurrencyCode.entries.forEach { c ->
              FilterChip(selected = currency == c, onClick = { currency = c }, label = { Text("${c.name} (${c.arabicLabel})") })
            }
          }
        }
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "حفظ وإصدار دعوة",
          enabled = !isBusy,
          onClick = {
            viewModel.createTenantAndManagerInvite(code, name, owner, phone, address, currency)
            showCreateDialog = false
          },
        )
      },
      dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("إلغاء") } },
    )
  }

  val pendingTenantStatus = statusTarget
  if (pendingTenantStatus != null) {
    var reason by rememberSaveable { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { statusTarget = null },
      title = { Text("تحديث حالة «$statusTargetName» إلى ${pendingTenantStatus.second.arabicLabel}") },
      text = {
        GoldTextField(reason, { reason = it }, "سبب تغيير الحالة (إلزامي لسجل التدقيق)")
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "تأكيد",
          enabled = !isBusy && reason.isNotBlank(),
          onClick = {
            viewModel.changeTenantStatus(pendingTenantStatus.first, pendingTenantStatus.second, reason)
            statusTarget = null
          },
        )
      },
      dismissButton = { TextButton(onClick = { statusTarget = null }) { Text("إلغاء") } },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WellsConfigAndPricingScreen(
  data: FullWorkspaceData,
  viewModel: WaterAppViewModel,
  selectedPricingWellId: String?,
  isBusy: Boolean,
) {
  var selectedTab by rememberSaveable { mutableIntStateOf(0) }
  var showAddWellDialog by remember { mutableStateOf(false) }
  var editingWell by remember { mutableStateOf<com.example.data.local.entity.WellEntity?>(null) }
  var wellStatusTarget by remember { mutableStateOf<Pair<com.example.data.local.entity.WellEntity, RecordStatus>?>(null) }
  var showAddLookupDialog by remember { mutableStateOf(false) }
  var showSetPriceDialog by remember { mutableStateOf(false) }

  val canEdit = data.actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER)

  Column(modifier = Modifier.fillMaxSize()) {
    TabRow(selectedTabIndex = selectedTab) {
      Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("الآبار (${data.wells.size})") })
      Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("التسعير والوحدات") })
      Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("القوائم الديناميكية") })
    }

    Column(
      modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      when (selectedTab) {
        0 -> {
          if (canEdit) {
            GoldPrimaryButton(
              text = "إضافة بئر جديد",
              icon = Icons.Rounded.WaterDrop,
              onClick = { showAddWellDialog = true },
              modifier = Modifier.fillMaxWidth().testTag("add_well_button"),
            )
          }
          data.wells.forEach { well ->
            val opType = WellOperatingType.fromString(well.operatingSystemType)
            val calc = CalculationMethodType.fromString(well.calculationMethod)
            LuxuryCard {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(well.name, style = MaterialTheme.typography.titleMedium, color = BrightGold, fontWeight = FontWeight.Bold)
                    Text("الرمز: ${well.code} • الموقع: ${well.location.ifBlank { "غير محدد" }}", style = MaterialTheme.typography.bodySmall)
                    if (well.supervisorName.isNotBlank()) {
                      Text("المشرف: ${well.supervisorName} (${well.supervisorPhone})", style = MaterialTheme.typography.labelSmall)
                    }
                  }
                  StatusBadge(statusArabicLabel(well.status), statusTone(well.status))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  StatusBadge("التشغيل: ${opType.arabicLabel}", if (opType == WellOperatingType.SOLAR) BadgeTone.EMERALD else BadgeTone.AMBER)
                  StatusBadge("الاحتساب: ${calc.arabicLabel}", BadgeTone.GOLD)
                }
                if (opType == WellOperatingType.SOLAR) {
                  Text("ملاحظة: بئر طاقة شمسية — لا يتطلب حقول ديزل أو قراءات وقود.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (canEdit) {
                  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { editingWell = well }) { Text("تعديل") }
                    TextButton(onClick = {
                      viewModel.selectWellForPricing(well.id)
                      selectedTab = 1
                    }) { Text("ضبط التسعير") }
                    val nextStatus = if (well.status == RecordStatus.ACTIVE.name) RecordStatus.SUSPENDED else RecordStatus.ACTIVE
                    TextButton(onClick = { wellStatusTarget = well to nextStatus }) {
                      Text(if (nextStatus == RecordStatus.SUSPENDED) "إيقاف" else "تفعيل")
                    }
                    if (well.status != RecordStatus.ARCHIVED.name) {
                      TextButton(onClick = { wellStatusTarget = well to RecordStatus.ARCHIVED }) { Text("أرشفة") }
                    }
                  }
                }
              }
            }
          }
        }

        1 -> {
          SectionHeader("إعداد أسعار البئر حسب الوحدة", "تغيير السعر مستقبلاً لا يغيّر السندات السابقة")
          val currentWellId = selectedPricingWellId?.takeIf { id -> data.wells.any { it.id == id } } ?: data.wells.firstOrNull()?.id
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.wells.forEach { w ->
              FilterChip(
                selected = w.id == currentWellId,
                onClick = { viewModel.selectWellForPricing(w.id) },
                label = { Text(w.name) },
              )
            }
          }
          if (canEdit && data.wells.isNotEmpty()) {
            GoldPrimaryButton(
              text = "إضافة / تحديث سعر وحدة للبئر",
              icon = Icons.Rounded.PriceChange,
              onClick = { showSetPriceDialog = true },
              modifier = Modifier.fillMaxWidth().testTag("set_well_pricing_button"),
            )
          }
          val wellPricings = data.pricings.filter { it.wellId == currentWellId }
          if (wellPricings.isEmpty()) {
            LuxuryCard { Text("لا توجد تعرفات مسجلة لهذا البئر بعد.") }
          } else {
            wellPricings.forEach { p ->
              LuxuryCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  Column {
                    Text(p.unitNameSnapshot, style = MaterialTheme.typography.titleSmall, color = BrightGold, fontWeight = FontWeight.Bold)
                    Text("الطريقة: ${CalculationMethodType.fromString(p.methodType).arabicLabel}", style = MaterialTheme.typography.bodySmall)
                  }
                  Text(formatMoney(p.unitPrice, p.currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }

        2 -> {
          SectionHeader("القوائم الديناميكية القابلة للتعديل", "يمكنك إضافة وحدات أو أنظمة أو تعطيلها دون حذف السجلات التاريخية")
          if (canEdit) {
            GoldPrimaryButton(
              text = "إضافة خيار جديد للقوائم",
              icon = Icons.Rounded.Tune,
              onClick = { showAddLookupDialog = true },
              modifier = Modifier.fillMaxWidth().testTag("add_lookup_button"),
            )
          }
          data.lookups.forEach { opt ->
            LuxuryCard {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(opt.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                  Text("الفئة: ${opt.category} • معامل التحويل: ${opt.conversionFactor}", style = MaterialTheme.typography.bodySmall)
                }
                if (canEdit) {
                  Switch(checked = opt.isActive, onCheckedChange = { viewModel.toggleLookupOption(opt.id, it) })
                } else {
                  StatusBadge(if (opt.isActive) "نشط" else "معطل", if (opt.isActive) BadgeTone.EMERALD else BadgeTone.CRIMSON)
                }
              }
            }
          }
        }
      }
    }
  }

  if (showAddWellDialog) {
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    var supName by rememberSaveable { mutableStateOf("") }
    var supPhone by rememberSaveable { mutableStateOf("") }
    var opType by remember { mutableStateOf(WellOperatingType.SOLAR) }
    var calcMethod by remember { mutableStateOf(CalculationMethodType.TIME) }

    AlertDialog(
      onDismissRequest = { showAddWellDialog = false },
      title = { Text("تسجيل بئر جديد") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          GoldTextField(code, { code = it }, "رمز البئر (مثال: W-01)")
          GoldTextField(name, { name = it }, "اسم البئر")
          GoldTextField(location, { location = it }, "الموقع")
          GoldTextField(supName, { supName = it }, "اسم المشرف")
          GoldTextField(supPhone, { supPhone = it }, "هاتف المشرف", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
          Text("نظام التشغيل (الحقول تتكيف تلقائيًا):", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WellOperatingType.entries.forEach { t ->
              FilterChip(selected = opType == t, onClick = { opType = t }, label = { Text(t.arabicLabel) })
            }
          }
          Text("طريقة الاحتساب:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CalculationMethodType.entries.forEach { m ->
              FilterChip(selected = calcMethod == m, onClick = { calcMethod = m }, label = { Text(m.arabicLabel) })
            }
          }
        }
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "حفظ البئر",
          enabled = !isBusy,
          onClick = {
            viewModel.createWell(code, name, location, supName, supPhone, opType, calcMethod)
            showAddWellDialog = false
          },
        )
      },
      dismissButton = { TextButton(onClick = { showAddWellDialog = false }) { Text("إلغاء") } },
    )
  }

  if (showAddLookupDialog) {
    var category by remember { mutableStateOf("QUANTITY_UNIT") }
    var name by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var factor by rememberSaveable { mutableStateOf("1.0") }

    AlertDialog(
      onDismissRequest = { showAddLookupDialog = false },
      title = { Text("إضافة خيار قائمة ديناميكية") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("TIME_UNIT" to "وحدة وقت", "QUANTITY_UNIT" to "وحدة كمية", "OPERATING_SYSTEM" to "نظام تشغيل", "EXPENSE_TYPE" to "نوع مصروف")
              .forEach { (cat, lbl) ->
                FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(lbl) })
              }
          }
          GoldTextField(name, { name = it }, "الاسم (مثال: ساعة ونصف / بوزة)")
          GoldTextField(code, { code = it }, "الرمز اللاتيني المختصر")
          GoldTextField(factor, { factor = it }, "معامل التحويل (مثال: 0.25 أو 60)", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "إضافة",
          enabled = !isBusy,
          onClick = {
            viewModel.addLookupOption(category, name, code, factor.toDoubleOrNull() ?: 1.0)
            showAddLookupDialog = false
          },
        )
      },
      dismissButton = { TextButton(onClick = { showAddLookupDialog = false }) { Text("إلغاء") } },
    )
  }

  if (showSetPriceDialog) {
    val activeWellId = selectedPricingWellId?.takeIf { id -> data.wells.any { it.id == id } } ?: data.wells.firstOrNull()?.id ?: ""
    val unitChoices = data.lookups.filter { it.isActive && it.category in setOf("TIME_UNIT", "QUANTITY_UNIT") }
    var selectedUnitId by remember { mutableStateOf(unitChoices.firstOrNull()?.id ?: "") }
    var methodType by remember { mutableStateOf(CalculationMethodType.TIME) }
    var priceText by rememberSaveable { mutableStateOf("") }
    var currency by remember { mutableStateOf(CurrencyCode.fromString(data.activeTenant?.defaultCurrency ?: "YER")) }

    AlertDialog(
      onDismissRequest = { showSetPriceDialog = false },
      title = { Text("تعيين سعر وحدة للبئر") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("اختر الوحدة:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            unitChoices.forEach { u ->
              FilterChip(selected = selectedUnitId == u.id, onClick = { selectedUnitId = u.id }, label = { Text(u.name) })
            }
          }
          Text("نوع الاحتساب:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(CalculationMethodType.TIME, CalculationMethodType.QUANTITY).forEach { m ->
              FilterChip(selected = methodType == m, onClick = { methodType = m }, label = { Text(m.arabicLabel) })
            }
          }
          GoldTextField(priceText, { priceText = it }, "سعر الوحدة", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CurrencyCode.entries.forEach { c ->
              FilterChip(selected = currency == c, onClick = { currency = c }, label = { Text(c.name) })
            }
          }
        }
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "حفظ التعرفة",
          enabled = !isBusy && selectedUnitId.isNotBlank() && activeWellId.isNotBlank(),
          onClick = {
            viewModel.setWellPricing(activeWellId, selectedUnitId, methodType, priceText.toDoubleOrNull() ?: 0.0, currency)
            showSetPriceDialog = false
          },
        )
      },
      dismissButton = { TextButton(onClick = { showSetPriceDialog = false }) { Text("إلغاء") } },
    )
  }

  val targetEditWell = editingWell
  if (targetEditWell != null) {
    var name by rememberSaveable(targetEditWell.id) { mutableStateOf(targetEditWell.name) }
    var location by rememberSaveable(targetEditWell.id) { mutableStateOf(targetEditWell.location) }
    var supName by rememberSaveable(targetEditWell.id) { mutableStateOf(targetEditWell.supervisorName) }
    var supPhone by rememberSaveable(targetEditWell.id) { mutableStateOf(targetEditWell.supervisorPhone) }
    var opType by remember(targetEditWell.id) { mutableStateOf(WellOperatingType.fromString(targetEditWell.operatingSystemType)) }
    var calcMethod by remember(targetEditWell.id) { mutableStateOf(CalculationMethodType.fromString(targetEditWell.calculationMethod)) }

    AlertDialog(
      onDismissRequest = { editingWell = null },
      title = { Text("تعديل بيانات البئر (${targetEditWell.code})") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          GoldTextField(name, { name = it }, "اسم البئر")
          GoldTextField(location, { location = it }, "الموقع")
          GoldTextField(supName, { supName = it }, "اسم المشرف")
          GoldTextField(supPhone, { supPhone = it }, "هاتف المشرف", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
          Text("نظام التشغيل:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WellOperatingType.entries.forEach { t ->
              FilterChip(selected = opType == t, onClick = { opType = t }, label = { Text(t.arabicLabel) })
            }
          }
          Text("طريقة الاحتساب:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CalculationMethodType.entries.forEach { m ->
              FilterChip(selected = calcMethod == m, onClick = { calcMethod = m }, label = { Text(m.arabicLabel) })
            }
          }
        }
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "حفظ التعديلات",
          enabled = !isBusy && name.isNotBlank(),
          onClick = {
            viewModel.updateWellDetails(targetEditWell.id, name, location, supName, supPhone, opType, calcMethod)
            editingWell = null
          },
        )
      },
      dismissButton = { TextButton(onClick = { editingWell = null }) { Text("إلغاء") } },
    )
  }

  val pendingWellStatus = wellStatusTarget
  if (pendingWellStatus != null) {
    var reason by rememberSaveable { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { wellStatusTarget = null },
      title = { Text("تغيير حالة «${pendingWellStatus.first.name}» إلى ${pendingWellStatus.second.arabicLabel}") },
      text = { GoldTextField(reason, { reason = it }, "سبب تغيير الحالة (إلزامي)") },
      confirmButton = {
        GoldPrimaryButton(
          text = "تأكيد",
          enabled = !isBusy && reason.isNotBlank(),
          onClick = {
            viewModel.changeWellStatus(pendingWellStatus.first.id, pendingWellStatus.second, reason)
            wellStatusTarget = null
          },
        )
      },
      dismissButton = { TextButton(onClick = { wellStatusTarget = null }) { Text("إلغاء") } },
    )
  }
}
