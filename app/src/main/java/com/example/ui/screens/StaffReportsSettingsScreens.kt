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
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Inventory2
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.InventoryEntity
import com.example.data.local.entity.MaintenanceEntity
import com.example.data.local.entity.UserEntity
import com.example.domain.model.RecordStatus
import com.example.domain.model.UserRole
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
fun InventoryAndMaintenanceScreen(
  data: FullWorkspaceData,
  viewModel: WaterAppViewModel,
  onPickAttachmentFor: (ownerType: String, ownerId: String) -> Unit,
  isBusy: Boolean,
) {
  var tab by rememberSaveable { mutableIntStateOf(0) }
  var showAddInv by remember { mutableStateOf(false) }
  var adjustTarget by remember { mutableStateOf<Pair<InventoryEntity, Boolean>?>(null) } // item to isSupply
  var showAddMaint by remember { mutableStateOf(false) }
  var completeMaintTarget by remember { mutableStateOf<MaintenanceEntity?>(null) }

  val canManage = data.actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER)

  Column(modifier = Modifier.fillMaxSize()) {
    TabRow(selectedTabIndex = tab) {
      Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("المخزون (${data.inventory.size})") })
      Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("الصيانة (${data.maintenance.size})") })
    }
    Column(
      modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (tab == 0) {
        if (canManage) {
          GoldPrimaryButton("إضافة صنف مخزوني", icon = Icons.Rounded.Inventory2, onClick = { showAddInv = true }, modifier = Modifier.fillMaxWidth())
        }
        data.inventory.forEach { item ->
          LuxuryCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(item.itemName, color = BrightGold, fontWeight = FontWeight.Bold)
                  Text("الرصيد: ${item.quantityOnHand} ${item.unitName} (حد الطلب: ${item.reorderThreshold})", style = MaterialTheme.typography.bodySmall)
                }
                if (item.quantityOnHand <= item.reorderThreshold) {
                  StatusBadge("نقص مخزون", BadgeTone.CRIMSON)
                } else {
                  StatusBadge("متوفر", BadgeTone.EMERALD)
                }
              }
              if (canManage) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  TextButton(onClick = { adjustTarget = item to true }) { Text("توريد (+)") }
                  TextButton(onClick = { adjustTarget = item to false }) { Text("صرف (−)") }
                }
              }
            }
          }
        }
      } else {
        GoldPrimaryButton("تسجيل بلاغ عطل / صيانة", icon = Icons.Rounded.Build, onClick = { showAddMaint = true }, modifier = Modifier.fillMaxWidth())
        data.maintenance.forEach { m ->
          val wName = data.wells.firstOrNull { it.id == m.wellId }?.name ?: m.wellId
          val attCount = data.attachments.count { it.ownerEntityType == "Maintenance" && it.ownerEntityId == m.id }
          LuxuryCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(m.title, color = BrightGold, fontWeight = FontWeight.Bold)
                StatusBadge(statusArabicLabel(m.status), statusTone(m.status))
              }
              Text("البئر: $wName • ${m.issueDescription}", style = MaterialTheme.typography.bodySmall)
              Text(
                "التكلفة التقديرية: ${formatMoney(m.estimatedCost, m.currency)}" +
                  if (m.actualCost > 0.0) " • الفعلية: ${formatMoney(m.actualCost, m.currency)}" else "",
                style = MaterialTheme.typography.labelSmall,
              )
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onPickAttachmentFor("Maintenance", m.id) }) {
                  Text(if (attCount > 0) "إرفاق صورة ($attCount)" else "إرفاق صورة")
                }
                if (m.status == "OPEN" && canManage) {
                  TextButton(onClick = { completeMaintTarget = m }) {
                    Text("إتمام وصرف الصيانة")
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  if (showAddInv) {
    var name by rememberSaveable { mutableStateOf("") }
    var sku by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf("قطعة") }
    var qty by rememberSaveable { mutableStateOf("10") }
    var threshold by rememberSaveable { mutableStateOf("3") }
    var cost by rememberSaveable { mutableStateOf("0") }
    AlertDialog(
      onDismissRequest = { showAddInv = false },
      title = { Text("إضافة صنف مخزوني") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          GoldTextField(name, { name = it }, "اسم الصنف")
          GoldTextField(sku, { sku = it }, "الرمز SKU")
          GoldTextField(unit, { unit = it }, "الوحدة")
          GoldTextField(qty, { qty = it }, "الكمية", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          GoldTextField(threshold, { threshold = it }, "حد إعادة الطلب", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          GoldTextField(cost, { cost = it }, "تكلفة الوحدة", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
      },
      confirmButton = {
        GoldPrimaryButton("حفظ", enabled = !isBusy, onClick = {
          viewModel.createInventoryItem(
            null,
            name,
            sku,
            unit,
            qty.toDoubleOrNull() ?: 0.0,
            threshold.toDoubleOrNull() ?: 0.0,
            cost.toDoubleOrNull() ?: 0.0,
            data.activeTenant?.defaultCurrency ?: "YER",
          )
          showAddInv = false
        })
      },
      dismissButton = { TextButton(onClick = { showAddInv = false }) { Text("إلغاء") } },
    )
  }

  val targetAdjust = adjustTarget
  if (targetAdjust != null) {
    val (item, isSupply) = targetAdjust
    var qtyText by rememberSaveable(item.id, isSupply) { mutableStateOf("1") }
    AlertDialog(
      onDismissRequest = { adjustTarget = null },
      title = { Text(if (isSupply) "توريد للمخزون: ${item.itemName}" else "صرف من المخزون: ${item.itemName}") },
      text = {
        GoldTextField(qtyText, { qtyText = it }, "الكمية (${item.unitName})", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
      },
      confirmButton = {
        GoldPrimaryButton("تحديث الرصيد", enabled = !isBusy, onClick = {
          val qtyVal = (qtyText.toDoubleOrNull() ?: 0.0).let { if (isSupply) it else -it }
          if (qtyVal != 0.0) viewModel.adjustInventory(item.id, qtyVal)
          adjustTarget = null
        })
      },
      dismissButton = { TextButton(onClick = { adjustTarget = null }) { Text("إلغاء") } },
    )
  }

  if (showAddMaint) {
    var well by remember { mutableStateOf(data.wells.firstOrNull()) }
    var title by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf("") }
    var est by rememberSaveable { mutableStateOf("0") }
    AlertDialog(
      onDismissRequest = { showAddMaint = false },
      title = { Text("بلاغ صيانة لبئر") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.wells.forEach { w -> FilterChip(selected = well?.id == w.id, onClick = { well = w }, label = { Text(w.name) }) }
          }
          GoldTextField(title, { title = it }, "عنوان العطل")
          GoldTextField(desc, { desc = it }, "وصف العطل")
          GoldTextField(est, { est = it }, "التكلفة التقديرية", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
      },
      confirmButton = {
        GoldPrimaryButton("إرسال البلاغ", enabled = !isBusy && well != null, onClick = {
          well?.let { viewModel.reportMaintenance(it.id, title, desc, est.toDoubleOrNull() ?: 0.0, data.activeTenant?.defaultCurrency ?: "YER") }
          showAddMaint = false
        })
      },
      dismissButton = { TextButton(onClick = { showAddMaint = false }) { Text("إلغاء") } },
    )
  }

  val targetMaint = completeMaintTarget
  if (targetMaint != null) {
    val matchingBoxes = data.cashboxes.filter { it.currency == targetMaint.currency && it.status == "ACTIVE" }
    var actualCostText by rememberSaveable(targetMaint.id) { mutableStateOf(targetMaint.estimatedCost.toString()) }
    var selectedBox by remember(targetMaint.id) { mutableStateOf(matchingBoxes.firstOrNull()) }

    AlertDialog(
      onDismissRequest = { completeMaintTarget = null },
      title = { Text("إغلاق وصرف الصيانة: ${targetMaint.title}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          GoldTextField(actualCostText, { actualCostText = it }, "التكلفة الفعلية (${targetMaint.currency})", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
          if (matchingBoxes.isNotEmpty()) {
            Text("الصندوق للصرف (اختياري):", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              matchingBoxes.forEach { b ->
                FilterChip(
                  selected = selectedBox?.id == b.id,
                  onClick = { selectedBox = if (selectedBox?.id == b.id) null else b },
                  label = { Text("${b.name} (${b.currency})") },
                )
              }
            }
          }
        }
      },
      confirmButton = {
        GoldPrimaryButton("إغلاق واعتماد", enabled = !isBusy, onClick = {
          val costVal = actualCostText.toDoubleOrNull() ?: targetMaint.estimatedCost
          viewModel.completeMaintenance(targetMaint.id, costVal, selectedBox?.id)
          completeMaintTarget = null
        })
      },
      dismissButton = { TextButton(onClick = { completeMaintTarget = null }) { Text("إلغاء") } },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StaffAndTasksScreen(
  data: FullWorkspaceData,
  viewModel: WaterAppViewModel,
  isBusy: Boolean,
) {
  val canManageStaff = data.actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER)
  var showAddEmp by remember { mutableStateOf(false) }
  var editingEmp by remember { mutableStateOf<UserEntity?>(null) }
  var showAddTask by remember { mutableStateOf(false) }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    GoldHeroBanner(
      title = "الموظفون والمهام",
      subtitle = "إدارة الموظفين وأكواد التفعيل الأول وتكليف المهام حسب البئر.",
      badgeText = "المهام النشطة: ${data.tasks.count { it.status != "DONE" }}",
      icon = Icons.Rounded.Groups,
    )

    if (canManageStaff) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        GoldPrimaryButton("إضافة موظف + دعوة", icon = Icons.Rounded.Add, onClick = { showAddEmp = true }, modifier = Modifier.weight(1f))
        GoldOutlinedButton("إسناد مهمة", onClick = { showAddTask = true }, modifier = Modifier.weight(1f))
      }

      SectionHeader("الموظفون المسجلون (${data.employees.size})")
      data.employees.forEach { emp ->
        LuxuryCard {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Column(modifier = Modifier.weight(1f)) {
                Text(emp.fullName, color = BrightGold, fontWeight = FontWeight.Bold)
                Text("${emp.phone} • ${UserRole.fromString(emp.role).arabicLabel}", style = MaterialTheme.typography.bodySmall)
              }
              Column(horizontalAlignment = Alignment.End) {
                StatusBadge(if (emp.passwordHash.isBlank()) "بانتظار التفعيل" else "مفعل", if (emp.passwordHash.isBlank()) BadgeTone.AMBER else BadgeTone.EMERALD)
                Spacer(Modifier.height(4.dp))
                StatusBadge(statusArabicLabel(emp.status), statusTone(emp.status))
              }
            }
            if (emp.role != UserRole.DEVELOPER.name) {
              TextButton(onClick = { editingEmp = emp }) { Text("تعديل الموظف والآبار") }
            }
          }
        }
      }

      if (data.invitations.isNotEmpty()) {
        SectionHeader("دعوات الموظفين")
        data.invitations.take(6).forEach { inv ->
          LuxuryCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Column {
                Text("${inv.targetName} (${inv.targetPhone})", fontWeight = FontWeight.Bold)
                Text("الكود: ${inv.inviteCode}", color = BrightGold)
              }
              StatusBadge(statusArabicLabel(inv.status), statusTone(inv.status))
            }
          }
        }
      }
    }

    SectionHeader("المهام التشغيلية")
    data.tasks.forEach { task ->
      val wellName = data.wells.firstOrNull { it.id == task.wellId }?.name
      val assigneeName = data.employees.firstOrNull { it.uid == task.assignedToUid }?.fullName
      LuxuryCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text(task.title, color = BrightGold, fontWeight = FontWeight.Bold)
              if (task.description.isNotBlank()) Text(task.description, style = MaterialTheme.typography.bodySmall)
              val meta = buildString {
                if (assigneeName != null) append("الموظف: $assigneeName")
                if (wellName != null) append(" • البئر: $wellName")
              }
              if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.labelSmall)
            }
            Column(horizontalAlignment = Alignment.End) {
              StatusBadge(statusArabicLabel(task.priority), statusTone(task.priority))
              Spacer(Modifier.height(4.dp))
              StatusBadge(statusArabicLabel(task.status), statusTone(task.status))
            }
          }
          if (task.status != "DONE") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (task.status == "TODO") {
                TextButton(onClick = { viewModel.updateTaskStatus(task.id, "IN_PROGRESS") }) { Text("بدء التنفيذ") }
              }
              TextButton(onClick = { viewModel.updateTaskStatus(task.id, "DONE") }) { Text("إنجاز ✓") }
            }
          }
        }
      }
    }
  }

  if (showAddEmp) {
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var role by remember { mutableStateOf(UserRole.WORKER) }
    var selectedWellIds by remember { mutableStateOf(data.wells.map { it.id }.toSet()) }

    AlertDialog(
      onDismissRequest = { showAddEmp = false },
      title = { Text("إضافة موظف وإصدار كود تفعيل") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          GoldTextField(name, { name = it }, "الاسم الكامل")
          GoldTextField(phone, { phone = it }, "رقم الهاتف", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = role == UserRole.WORKER, onClick = { role = UserRole.WORKER }, label = { Text("عامل") })
            FilterChip(selected = role == UserRole.ACCOUNTANT, onClick = { role = UserRole.ACCOUNTANT }, label = { Text("محاسب") })
          }
          Text("الآبار المسموحة:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.wells.forEach { w ->
              val checked = w.id in selectedWellIds
              FilterChip(
                selected = checked,
                onClick = { selectedWellIds = if (checked) selectedWellIds - w.id else selectedWellIds + w.id },
                label = { Text(w.name) },
              )
            }
          }
        }
      },
      confirmButton = {
        GoldPrimaryButton("حفظ وإصدار الكود", enabled = !isBusy, onClick = {
          viewModel.createEmployeeAndInvite(name, phone, role, selectedWellIds)
          showAddEmp = false
        })
      },
      dismissButton = { TextButton(onClick = { showAddEmp = false }) { Text("إلغاء") } },
    )
  }

  val targetEditEmp = editingEmp
  if (targetEditEmp != null) {
    var name by rememberSaveable(targetEditEmp.uid) { mutableStateOf(targetEditEmp.fullName) }
    var role by remember(targetEditEmp.uid) { mutableStateOf(UserRole.fromString(targetEditEmp.role)) }
    var status by remember(targetEditEmp.uid) { mutableStateOf(RecordStatus.fromString(targetEditEmp.status)) }
    var wellIds by remember(targetEditEmp.uid) {
      mutableStateOf(targetEditEmp.assignedWellIdsCsv.split(",").filter { it.isNotBlank() }.toSet())
    }

    AlertDialog(
      onDismissRequest = { editingEmp = null },
      title = { Text("تعديل بيانات الموظف (${targetEditEmp.phone})") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          GoldTextField(name, { name = it }, "الاسم الكامل")
          Text("الدور:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(UserRole.WORKER, UserRole.ACCOUNTANT, UserRole.MANAGER).forEach { r ->
              FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.arabicLabel) })
            }
          }
          Text("الحالة:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(RecordStatus.ACTIVE, RecordStatus.SUSPENDED).forEach { st ->
              FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st.arabicLabel) })
            }
          }
          Text("الآبار المسموحة:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.wells.forEach { w ->
              val checked = w.id in wellIds
              FilterChip(selected = checked, onClick = { wellIds = if (checked) wellIds - w.id else wellIds + w.id }, label = { Text(w.name) })
            }
          }
        }
      },
      confirmButton = {
        GoldPrimaryButton("حفظ التعديل", enabled = !isBusy && name.isNotBlank(), onClick = {
          viewModel.updateEmployee(targetEditEmp.uid, name, role, wellIds, status)
          editingEmp = null
        })
      },
      dismissButton = { TextButton(onClick = { editingEmp = null }) { Text("إلغاء") } },
    )
  }

  if (showAddTask) {
    var assignee by remember { mutableStateOf(data.employees.firstOrNull()) }
    var wellId by remember { mutableStateOf<String?>(null) }
    var priority by remember { mutableStateOf("HIGH") }
    var title by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showAddTask = false },
      title = { Text("إسناد مهمة") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("الموظف:", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.employees.forEach { e -> FilterChip(selected = assignee?.uid == e.uid, onClick = { assignee = e }, label = { Text(e.fullName) }) }
          }
          Text("البئر (اختياري):", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.wells.forEach { w -> FilterChip(selected = wellId == w.id, onClick = { wellId = if (wellId == w.id) null else w.id }, label = { Text(w.name) }) }
          }
          Text("الأولوية:", style = MaterialTheme.typography.labelMedium)
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("HIGH" to "عالية", "MEDIUM" to "متوسطة", "LOW" to "منخفضة").forEach { (pCode, pLbl) ->
              FilterChip(selected = priority == pCode, onClick = { priority = pCode }, label = { Text(pLbl) })
            }
          }
          GoldTextField(title, { title = it }, "عنوان المهمة")
          GoldTextField(desc, { desc = it }, "تفاصيل المهمة")
        }
      },
      confirmButton = {
        GoldPrimaryButton("إسناد", enabled = !isBusy && assignee != null, onClick = {
          assignee?.let { viewModel.assignTask(wellId, it.uid, title, desc, priority) }
          showAddTask = false
        })
      },
      dismissButton = { TextButton(onClick = { showAddTask = false }) { Text("إلغاء") } },
    )
  }
}
