package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Engineering
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.UserRole
import com.example.ui.components.BadgeTone
import com.example.ui.components.GoldHeroBanner
import com.example.ui.components.GoldOutlinedButton
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.KpiMetricTile
import com.example.ui.components.LuxuryCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.formatArabicTimestamp
import com.example.ui.components.formatMoney
import com.example.ui.components.formatMultiCurrencyMap
import com.example.ui.components.statusArabicLabel
import com.example.ui.components.statusTone
import com.example.ui.theme.BrightGold
import com.example.viewmodel.DrawerSection
import com.example.viewmodel.FullWorkspaceData
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
fun DrawerContentSheet(
  data: FullWorkspaceData,
  currentSection: DrawerSection,
  onSelectSection: (DrawerSection) -> Unit,
  onLogout: () -> Unit,
) {
  ModalDrawerSheet(
    drawerContainerColor = MaterialTheme.colorScheme.surface,
    modifier = Modifier.width(300.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = data.activeTenant?.name ?: "منظومة إدارة المياه",
        style = MaterialTheme.typography.titleLarge,
        color = BrightGold,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = "${data.actor.fullName} • ${data.actor.role.arabicLabel}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(6.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(Modifier.height(6.dp))

      DrawerSection.entries
        .filter { it.isVisibleFor(data.actor.role) }
        .forEach { section ->
          NavigationDrawerItem(
            selected = section == currentSection,
            onClick = { onSelectSection(section) },
            icon = { Icon(iconForSection(section), contentDescription = section.titleArabic) },
            label = { Text(section.titleArabic, style = MaterialTheme.typography.bodyMedium) },
            colors =
              NavigationDrawerItemDefaults.colors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedIconColor = BrightGold,
                selectedTextColor = BrightGold,
              ),
            modifier = Modifier.testTag("drawer_item_${section.name.lowercase()}"),
          )
        }

      Spacer(Modifier.height(12.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(Modifier.height(8.dp))
      NavigationDrawerItem(
        selected = false,
        onClick = onLogout,
        icon = { Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "تسجيل الخروج") },
        label = { Text("تسجيل الخروج") },
        modifier = Modifier.testTag("drawer_logout"),
      )
    }
  }
}

private fun iconForSection(section: DrawerSection): ImageVector =
  when (section) {
    DrawerSection.DASHBOARD -> Icons.Rounded.Dashboard
    DrawerSection.TENANTS -> Icons.Rounded.Business
    DrawerSection.WELLS -> Icons.Rounded.WaterDrop
    DrawerSection.BENEFICIARIES -> Icons.Rounded.People
    DrawerSection.OPERATIONS -> Icons.Rounded.Opacity
    DrawerSection.VOUCHERS -> Icons.Rounded.ReceiptLong
    DrawerSection.PAYMENTS -> Icons.Rounded.Payments
    DrawerSection.FINANCE -> Icons.Rounded.AccountBalanceWallet
    DrawerSection.EXPENSES -> Icons.Rounded.LocalGasStation
    DrawerSection.INVENTORY_MAINTENANCE -> Icons.Rounded.Inventory2
    DrawerSection.STAFF_TASKS -> Icons.Rounded.Groups
    DrawerSection.REPORTS -> Icons.Rounded.Analytics
    DrawerSection.SETTINGS -> Icons.Rounded.Settings
    DrawerSection.DEVELOPER_CENTER -> Icons.Rounded.DeveloperMode
  }

@Composable
fun RoleDashboardScreen(
  data: FullWorkspaceData,
  onNavigate: (DrawerSection) -> Unit,
  onSelectVoucher: (String) -> Unit,
) {
  val role = data.actor.role
  val activeWells = data.wells.filter { it.status == "ACTIVE" }
  val runningOps = data.operations.filter { it.status == "RUNNING" }
  val activeVouchers = data.vouchers.filter { it.status !in setOf("DRAFT", "CANCELLED") }
  val unreadNotifs = data.notifications.count { !it.isRead }

  val revMap = sumCurrencyPairs(activeVouchers.map { it.currency to it.total })
  val debtMap = sumCurrencyPairs(activeVouchers.map { it.currency to it.remainingAmount })
  val cashboxMap = sumCurrencyPairs(data.cashboxes.map { it.currency to it.balance })
  val expensesMap = sumCurrencyPairs(data.expenses.map { it.currency to it.amount })

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    GoldHeroBanner(
      title = data.activeTenant?.name ?: "مركز المطور الشامل",
      subtitle = "الدور النشط: ${role.arabicLabel}  •  إشعارات غير مقروءة: $unreadNotifs",
      badgeText = data.activeTenant?.let { "العملة الافتراضية: ${it.defaultCurrency}" } ?: "إدارة متعددة المؤسسات",
      icon = Icons.Rounded.Dashboard,
    )

    // Role-tailored KPIs computed strictly from persisted Room records
    when (role) {
      UserRole.DEVELOPER -> {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          KpiMetricTile("المؤسسات", "${data.allTenantsForDeveloper.size}", Icons.Rounded.Business, BadgeTone.GOLD, Modifier.weight(1f))
          KpiMetricTile("الآبار النشطة", "${activeWells.size}", Icons.Rounded.WaterDrop, BadgeTone.EMERALD, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          KpiMetricTile("السندات", "${data.vouchers.size}", Icons.Rounded.ReceiptLong, BadgeTone.GOLD, Modifier.weight(1f))
          KpiMetricTile("صف المزامنة", "${data.outboxItems.count { it.status == "PENDING" }}", Icons.Rounded.Engineering, BadgeTone.AMBER, Modifier.weight(1f))
        }
      }
      UserRole.MANAGER -> {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          KpiMetricTile("الآبار النشطة", "${activeWells.size}", Icons.Rounded.WaterDrop, BadgeTone.EMERALD, Modifier.weight(1f))
          KpiMetricTile("ضخ نشط الآن", "${runningOps.size}", Icons.Rounded.Opacity, BadgeTone.AMBER, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          KpiMetricTile("إجمالي المبيعات", formatMultiCurrencyMap(revMap), Icons.Rounded.ReceiptLong, BadgeTone.GOLD, Modifier.weight(1f))
          KpiMetricTile("المتبقي للتحصيل", formatMultiCurrencyMap(debtMap), Icons.Rounded.Payments, BadgeTone.CRIMSON, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          KpiMetricTile("أرصدة الصناديق", formatMultiCurrencyMap(cashboxMap), Icons.Rounded.AccountBalanceWallet, BadgeTone.EMERALD, Modifier.weight(1f))
          KpiMetricTile("المصروفات", formatMultiCurrencyMap(expensesMap), Icons.Rounded.LocalGasStation, BadgeTone.AMBER, Modifier.weight(1f))
        }
      }
      UserRole.ACCOUNTANT -> {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          KpiMetricTile("أرصدة الصناديق", formatMultiCurrencyMap(cashboxMap), Icons.Rounded.AccountBalanceWallet, BadgeTone.EMERALD, Modifier.weight(1f))
          KpiMetricTile("المتبقي للتحصيل", formatMultiCurrencyMap(debtMap), Icons.Rounded.Payments, BadgeTone.CRIMSON, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          KpiMetricTile("مدفوعات مسجلة", "${data.payments.size}", Icons.Rounded.ReceiptLong, BadgeTone.GOLD, Modifier.weight(1f))
          KpiMetricTile("المصروفات", formatMultiCurrencyMap(expensesMap), Icons.Rounded.LocalGasStation, BadgeTone.AMBER, Modifier.weight(1f))
        }
      }
      UserRole.WORKER -> {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          KpiMetricTile("الآبار الموكلة", "${activeWells.size}", Icons.Rounded.WaterDrop, BadgeTone.GOLD, Modifier.weight(1f))
          KpiMetricTile("ضخ قيد التشغيل", "${runningOps.size}", Icons.Rounded.Opacity, BadgeTone.AMBER, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          KpiMetricTile("السندات الصادرة", "${data.vouchers.size}", Icons.Rounded.ReceiptLong, BadgeTone.EMERALD, Modifier.weight(1f))
          KpiMetricTile("المهام المسندة", "${data.tasks.count { it.status != "DONE" }}", Icons.Rounded.Groups, BadgeTone.GOLD, Modifier.weight(1f))
        }
      }
    }

    // Quick Action Shortcuts
    SectionHeader("إجراءات سريعة", "الوصول المباشر للعمليات اليومية المرتبطة")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
      GoldPrimaryButton(
        text = "سند تسليم جديد",
        icon = Icons.Rounded.ReceiptLong,
        onClick = { onNavigate(DrawerSection.VOUCHERS) },
        modifier = Modifier.weight(1f).testTag("dash_new_voucher"),
      )
      if (role != UserRole.ACCOUNTANT) {
        GoldOutlinedButton(
          text = "التشغيل والضخ",
          icon = Icons.Rounded.Opacity,
          onClick = { onNavigate(DrawerSection.OPERATIONS) },
          modifier = Modifier.weight(1f).testTag("dash_operations"),
        )
      } else {
        GoldOutlinedButton(
          text = "تحصيل مدفوعات",
          icon = Icons.Rounded.Payments,
          onClick = { onNavigate(DrawerSection.PAYMENTS) },
          modifier = Modifier.weight(1f).testTag("dash_payments"),
        )
      }
    }

    // Recent Vouchers
    SectionHeader("أحدث السندات", "اضغط على أي سند لاستعراض تفاصيله وطباعته")
    if (data.vouchers.isEmpty()) {
      LuxuryCard {
        Text("لا توجد سندات مسجلة بعد في هذه المؤسسة.", style = MaterialTheme.typography.bodyMedium)
      }
    } else {
      data.vouchers.take(5).forEach { v ->
        LuxuryCard(
          onClick = {
            onSelectVoucher(v.id)
            onNavigate(DrawerSection.VOUCHERS)
          }
        ) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
              Text(v.voucherNumber, style = MaterialTheme.typography.titleSmall, color = BrightGold, fontWeight = FontWeight.Bold)
              Text("${v.beneficiaryNameSnapshot} • ${v.wellNameSnapshot}", style = MaterialTheme.typography.bodySmall)
              Text(formatArabicTimestamp(v.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
              StatusBadge(statusArabicLabel(v.status), statusTone(v.status))
              Spacer(Modifier.height(4.dp))
              Text(formatMoney(v.total, v.currency), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }
  }
}

private fun sumCurrencyPairs(pairs: List<Pair<String, Double>>): Map<String, Double> {
  val m = linkedMapOf<String, BigDecimal>()
  pairs.forEach { (c, v) -> m[c] = (m[c] ?: BigDecimal.ZERO).add(BigDecimal.valueOf(v)) }
  return m.mapValues { (_, bd) -> bd.setScale(2, RoundingMode.HALF_UP).toDouble() }
}
