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
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.data.repository.ComprehensiveReport
import com.example.data.repository.DeveloperDiagnosticsSnapshot
import com.example.data.repository.OtpDispatchResult
import com.example.data.repository.ReportFilter
import com.example.domain.model.CurrencyCode
import com.example.security.BiometricHelper
import com.example.sync.ConnectivityCheckResult
import com.example.ui.auth.onGoogleSignInClicked
import com.example.ui.components.BadgeTone
import com.example.ui.components.GoldHeroBanner
import com.example.ui.components.GoldOutlinedButton
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.GoldTextField
import com.example.ui.components.LuxuryCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.formatArabicTimestamp
import com.example.ui.components.formatMultiCurrencyMap
import com.example.ui.components.runWithSensitiveOpGuard
import com.example.ui.components.statusArabicLabel
import com.example.ui.theme.BrightGold
import com.example.viewmodel.FullWorkspaceData
import com.example.viewmodel.WaterAppViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsAndAuditScreen(
  data: FullWorkspaceData,
  report: ComprehensiveReport?,
  viewModel: WaterAppViewModel,
) {
  val context = LocalContext.current
  var filterWellId by remember { mutableStateOf<String?>(null) }
  var filterCurrency by remember { mutableStateOf<String?>(null) }
  var timeDaysFilter by remember { mutableIntStateOf(0) } // 0=All, 1=Today, 7=Week, 30=Month
  var auditQuery by rememberSaveable { mutableStateOf("") }

  fun applyFilter() {
    val fromTs =
      if (timeDaysFilter > 0) System.currentTimeMillis() - timeDaysFilter * 86_400_000L
      else null
    viewModel.refreshReports(
      ReportFilter(
        wellId = filterWellId,
        currency = filterCurrency,
        fromTimestamp = fromTs,
      )
    )
  }

  val filterDescription = buildString {
    append(data.wells.firstOrNull { it.id == filterWellId }?.name ?: "كل الآبار")
    append(" • ")
    append(filterCurrency ?: "جميع العملات")
    append(" • ")
    append(
      when (timeDaysFilter) {
        1 -> "آخر 24 ساعة"
        7 -> "آخر 7 أيام"
        30 -> "آخر 30 يومًا"
        else -> "كامل الفترة"
      }
    )
  }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    GoldHeroBanner(
      title = "التقارير التفصيلية وسجل التدقيق",
      subtitle = "تمييز دقيق بين الإيراد والمحصّل والمصروف والربح الصافي لكل عملة.",
      badgeText = "سجلات التدقيق: ${data.auditLogs.size}",
      icon = Icons.Rounded.Analytics,
    )

    Text("تصفية حسب البئر:", style = MaterialTheme.typography.labelMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      FilterChip(selected = filterWellId == null, onClick = {
        filterWellId = null
        applyFilter()
      }, label = { Text("كل الآبار") })
      data.wells.forEach { w ->
        FilterChip(selected = filterWellId == w.id, onClick = {
          filterWellId = w.id
          applyFilter()
        }, label = { Text(w.name) })
      }
    }

    Text("تصفية حسب العملة والفترة:", style = MaterialTheme.typography.labelMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      FilterChip(selected = filterCurrency == null, onClick = {
        filterCurrency = null
        applyFilter()
      }, label = { Text("كل العملات") })
      CurrencyCode.entries.forEach { c ->
        FilterChip(selected = filterCurrency == c.name, onClick = {
          filterCurrency = c.name
          applyFilter()
        }, label = { Text(c.name) })
      }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      listOf(0 to "الكل", 1 to "اليوم", 7 to "7 أيام", 30 to "30 يومًا").forEach { (days, lbl) ->
        FilterChip(selected = timeDaysFilter == days, onClick = {
          timeDaysFilter = days
          applyFilter()
        }, label = { Text(lbl) })
      }
    }

    GoldOutlinedButton("تحديث التقرير المالي الفعلي", onClick = { applyFilter() }, modifier = Modifier.fillMaxWidth())

    if (report != null) {
      LuxuryCard(highlighted = true) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("ملخص النتائج المالية (فصل كامل بين الإيراد والربح الحقيقي)", color = BrightGold, fontWeight = FontWeight.Bold)
          Text("السندات: ${report.voucherCount} (مدفوعة: ${report.paidVoucherCount}، جزئية: ${report.partialVoucherCount}، غير مدفوعة: ${report.unpaidVoucherCount}، ملغاة: ${report.cancelledVoucherCount})")
          Text("التشغيل: ${report.operationCount} • التسليمات: ${report.deliveryCount} • المصروفات: ${report.expenseCount}", style = MaterialTheme.typography.bodySmall)
          Text("الإيرادات المفوترة: ${formatMultiCurrencyMap(report.revenueByCurrency)}")
          Text("التحصيلات النقدية الفعلية: ${formatMultiCurrencyMap(report.collectedByCurrency)}")
          Text("الديون المتبقية: ${formatMultiCurrencyMap(report.receivablesByCurrency)}")
          Text("إجمالي المصروفات: ${formatMultiCurrencyMap(report.expensesByCurrency)}")
          Text("صافي الربح الفعلي: ${formatMultiCurrencyMap(report.netProfitByCurrency)}", color = BrightGold, fontWeight = FontWeight.Bold)
          Text("أرصدة الصناديق: ${formatMultiCurrencyMap(report.cashboxTotalsByCurrency)}")
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        GoldPrimaryButton(
          text = "مشاركة التقرير PDF",
          icon = Icons.Rounded.Share,
          onClick = {
            viewModel.generateAndPrintOrShareReport(
              activity = context as? Activity,
              report = report,
              tenantName = data.activeTenant?.name ?: "",
              filterLabel = filterDescription,
              settings = data.settings,
              shareOnly = true,
            )
          },
          modifier = Modifier.weight(1f),
        )
        GoldOutlinedButton(
          text = "طباعة التقرير",
          icon = Icons.Rounded.PictureAsPdf,
          onClick = {
            viewModel.generateAndPrintOrShareReport(
              activity = context as? Activity,
              report = report,
              tenantName = data.activeTenant?.name ?: "",
              filterLabel = filterDescription,
              settings = data.settings,
              shareOnly = false,
            )
          },
          modifier = Modifier.weight(1f),
        )
      }

      if (report.wellSummaries.isNotEmpty()) {
        SectionHeader("أداء الآبار")
        report.wellSummaries.forEach { ws ->
          LuxuryCard {
            Text(ws.wellName, color = BrightGold, fontWeight = FontWeight.Bold)
            Text("تشغيل: ${ws.operationCount} • تسليم: ${ws.deliveryCount} • سندات: ${ws.voucherCount}", style = MaterialTheme.typography.bodySmall)
            Text("الإيراد: ${formatMultiCurrencyMap(ws.revenueByCurrency)} | المحصل: ${formatMultiCurrencyMap(ws.collectedByCurrency)} | المصروف: ${formatMultiCurrencyMap(ws.expensesByCurrency)}", style = MaterialTheme.typography.bodySmall)
          }
        }
      }

      if (report.beneficiarySummaries.isNotEmpty()) {
        SectionHeader("أرصدة المستفيدين في التقرير")
        report.beneficiarySummaries.forEach { bs ->
          LuxuryCard {
            Text("${bs.fullName} (${bs.phone})", color = BrightGold, fontWeight = FontWeight.Bold)
            Text("السندات: ${bs.voucherCount} • المفوتر: ${formatMultiCurrencyMap(bs.totalBilledByCurrency)}", style = MaterialTheme.typography.bodySmall)
            Text("المدفوع: ${formatMultiCurrencyMap(bs.totalPaidByCurrency)} | المتبقي: ${formatMultiCurrencyMap(bs.remainingDebtByCurrency)}", style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    }

    SectionHeader("سجل التدقيق والعمليات (${data.auditLogs.size})")
    GoldTextField(auditQuery, { auditQuery = it }, "تصفية سجل التدقيق بالنوع أو السبب")
    val filteredAudits =
      data.auditLogs.filter {
        auditQuery.isBlank() ||
          it.actionType.contains(auditQuery, true) ||
          it.entityType.contains(auditQuery, true) ||
          it.reason.contains(auditQuery, true)
      }
    filteredAudits.take(30).forEach { log ->
      LuxuryCard {
        Text("${log.actionType} (${log.entityType})", color = BrightGold, fontWeight = FontWeight.Bold)
        Text("السبب: ${log.reason}", style = MaterialTheme.typography.bodySmall)
        Text("${formatArabicTimestamp(log.createdAt)} • الدور: ${log.actorRole} • المصدر: ${log.source}", style = MaterialTheme.typography.labelSmall)
      }
    }
  }
}

@Composable
fun GeneralSettingsBackupAndSyncScreen(
  data: FullWorkspaceData,
  connectivity: ConnectivityCheckResult,
  otpResult: OtpDispatchResult?,
  viewModel: WaterAppViewModel,
  onPickAttachmentImage: () -> Unit,
  onPickBackupZipToRestore: () -> Unit,
  isBusy: Boolean,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember { CredentialManager.create(context) }

  var darkTheme by remember(data.settings?.darkThemeEnabled) { mutableStateOf(data.settings?.darkThemeEnabled ?: true) }
  var requireBioOps by remember(data.settings?.requireBiometricForSensitiveOps) { mutableStateOf(data.settings?.requireBiometricForSensitiveOps ?: false) }
  var headerTitle by rememberSaveable(data.settings?.receiptHeaderTitle) { mutableStateOf(data.settings?.receiptHeaderTitle ?: (data.activeTenant?.name ?: "")) }
  var contactPhone by rememberSaveable(data.settings?.receiptContactPhone) { mutableStateOf(data.settings?.receiptContactPhone ?: "") }
  var fontScale by remember(data.settings?.fontScaleMultiplier) { mutableFloatStateOf(data.settings?.fontScaleMultiplier ?: 1.0f) }

  var showPhoneDialog by remember { mutableStateOf(false) }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    GoldHeroBanner(
      title = "الإعدادات والنسخ الاحتياطي والمزامنة",
      subtitle = "إعدادات المظهر، البصمة، الأجهزة والجلسات، النسخ المحلي، وحالة الشبكة الحقيقية.",
      badgeText = connectivity.statusLabelArabic,
      icon = Icons.Rounded.Settings,
    )

    // Appearance & Receipt Preferences
    LuxuryCard {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("المظهر وإعدادات السندات", color = BrightGold, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("المظهر الليلي (الأسود والذهبي)")
          Switch(checked = darkTheme, onCheckedChange = { darkTheme = it })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("طلب البصمة قبل العمليات الحساسة")
          Switch(checked = requireBioOps, onCheckedChange = { requireBioOps = it })
        }
        Text("حجم الخط: ${"%.2f".format(fontScale)}x", style = MaterialTheme.typography.bodySmall)
        Slider(value = fontScale, onValueChange = { fontScale = it }, valueRange = 0.85f..1.25f)
        GoldTextField(headerTitle, { headerTitle = it }, "ترويسة السندات PDF")
        GoldTextField(contactPhone, { contactPhone = it }, "رقم التواصل في السند")
        GoldPrimaryButton("حفظ التخصيصات", enabled = !isBusy, onClick = {
          viewModel.updateAppSettings(darkTheme, requireBioOps, headerTitle, contactPhone, fontScale)
        }, modifier = Modifier.fillMaxWidth())
      }
    }

    // Account, Biometric, Trusted Devices & Active Sessions
    if (!data.actor.isDeveloper) {
      LuxuryCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("الأمان والأجهزة الموثوقة والجلسات", color = BrightGold, fontWeight = FontWeight.Bold)
          GoldOutlinedButton(
            text = "تفعيل الدخول بالبصمة (BiometricPrompt)",
            icon = Icons.Rounded.Fingerprint,
            onClick = {
              BiometricHelper.authenticate(
                context = context,
                title = "ربط البصمة",
                subtitle = "تحقق بالبصمة لتفعيل الدخول السريع على هذا الجهاز",
                onSuccess = { viewModel.setBiometricEnabled(true) },
                onError = { msg -> viewModel.reportUiMessage(msg) },
              )
            },
            modifier = Modifier.fillMaxWidth(),
          )
          GoldOutlinedButton("تغيير رقم الهاتف (OTP)", onClick = { showPhoneDialog = true }, modifier = Modifier.fillMaxWidth())
          data.trustedDevices.forEach { d ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
              Column {
                Text(d.deviceModel, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                Text(statusArabicLabel(d.status), style = MaterialTheme.typography.labelSmall)
              }
              if (d.status == "TRUSTED") {
                TextButton(onClick = { viewModel.revokeDevice(d.id) }) { Text("سحب الثقة") }
              }
            }
          }
          if (data.activeSessions.isNotEmpty()) {
            SectionHeader("الجلسات النشطة (${data.activeSessions.size})")
            data.activeSessions.forEach { s ->
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("بدأ: ${formatArabicTimestamp(s.createdAt)}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                  Text(if (s.isActive) "نشطة" else "منتهية", style = MaterialTheme.typography.labelSmall)
                }
                if (s.isActive) {
                  TextButton(onClick = { viewModel.revokeSession(s.id) }) { Text("إنهاء الجلسة") }
                }
              }
            }
          }
        }
      }
    }

    // Cloud Sync & Real Connectivity
    LuxuryCard {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("المزامنة السحابية وحالة الاتصال", color = BrightGold, fontWeight = FontWeight.Bold)
        Text("حالة الشبكة الفعلية: ${connectivity.statusLabelArabic}", style = MaterialTheme.typography.bodySmall)
        Text("عمليات بانتظار المزامنة: ${data.outboxItems.count { it.status == "PENDING" }}", style = MaterialTheme.typography.bodySmall)
        Text(
          "حساب Google السحابي: ${Firebase.auth.currentUser?.email ?: "غير متصل (العمل حاليًا محلي بالكامل)"}",
          style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          GoldOutlinedButton("ربط Google", onClick = {
            val activity = context as? Activity ?: return@GoldOutlinedButton
            onGoogleSignInClicked(activity, credentialManager, { viewModel.checkConnectivityAndSync() }, {}, scope)
          }, modifier = Modifier.weight(1f))
          GoldPrimaryButton("مزامنة الآن", icon = Icons.Rounded.CloudSync, enabled = !isBusy, onClick = { viewModel.checkConnectivityAndSync() }, modifier = Modifier.weight(1f))
        }
      }
    }

    // Local Backup & Attachments (Photo Picker + External ZIP Restore)
    LuxuryCard {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("النسخ الاحتياطي المحلي (ZIP + SHA-256) والمرفقات", color = BrightGold, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          GoldPrimaryButton("إنشاء نسخة ZIP", icon = Icons.Rounded.Backup, enabled = !isBusy, onClick = { viewModel.createLocalBackup() }, modifier = Modifier.weight(1f))
          GoldOutlinedButton("إرفاق صورة", onClick = onPickAttachmentImage, modifier = Modifier.weight(1f))
        }
        GoldOutlinedButton(
          text = "استعادة من ملف ZIP خارجي",
          icon = Icons.Rounded.FolderOpen,
          enabled = !isBusy,
          onClick = {
            runWithSensitiveOpGuard(
              context = context,
              requireBiometric = requireBioOps,
              actionTitle = "تأكيد استعادة النسخة الاحتياطية",
              onError = { viewModel.reportUiMessage(it) },
            ) {
              onPickBackupZipToRestore()
            }
          },
          modifier = Modifier.fillMaxWidth(),
        )
        data.backups.take(5).forEach { b ->
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text(b.fileName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
              Text("${b.sizeBytes / 1024} KB • SHA: ${b.checksumSha256.take(10)}...", style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = {
              runWithSensitiveOpGuard(
                context = context,
                requireBiometric = requireBioOps,
                actionTitle = "تأكيد استعادة النسخة الاحتياطية",
                onError = { viewModel.reportUiMessage(it) },
              ) {
                viewModel.restoreLocalBackup(b.filePath)
              }
            }) { Text("استعادة") }
          }
        }
        if (data.attachments.isNotEmpty()) {
          SectionHeader("المرفقات المحفوظة (${data.attachments.size})")
          data.attachments.take(10).forEach { att ->
            Text("• [${att.ownerEntityType}] ${att.fileName} (${att.sizeBytes / 1024} KB)", style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    }

    // Notifications Inbox
    SectionHeader("الإشعارات والتنبيهات (${data.notifications.size})")
    data.notifications.take(10).forEach { n ->
      LuxuryCard(onClick = { viewModel.markNotificationRead(n.id) }) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Column(modifier = Modifier.weight(1f)) {
            Text(n.title, color = BrightGold, fontWeight = FontWeight.Bold)
            Text(n.body, style = MaterialTheme.typography.bodySmall)
          }
          StatusBadge(if (n.isRead) "مقروء" else "جديد", if (n.isRead) BadgeTone.NEUTRAL else BadgeTone.AMBER)
        }
      }
    }
  }

  if (showPhoneDialog) {
    var newPhone by rememberSaveable { mutableStateOf("") }
    var otp by rememberSaveable { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showPhoneDialog = false },
      title = { Text("تغيير رقم الهاتف بشكل آمن") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          GoldTextField(newPhone, { newPhone = it }, "رقم الهاتف الجديد", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
          GoldOutlinedButton("طلب رمز التحقق", onClick = { viewModel.requestOtp(newPhone, "CHANGE_PHONE") }, modifier = Modifier.fillMaxWidth())
          if (otpResult != null) {
            StatusBadge("رمز الاختبار: ${otpResult.localSimulationOtpForOfflineTesting}", BadgeTone.GOLD)
          }
          GoldTextField(otp, { otp = it }, "أدخل رمز التحقق")
        }
      },
      confirmButton = {
        GoldPrimaryButton("تحديث الرقم", enabled = !isBusy, onClick = {
          viewModel.changePhoneNumber(newPhone, otp)
          showPhoneDialog = false
        })
      },
      dismissButton = { TextButton(onClick = { showPhoneDialog = false }) { Text("إلغاء") } },
    )
  }
}

@Composable
fun DeveloperCenterScreen(
  diagnostics: DeveloperDiagnosticsSnapshot?,
  data: FullWorkspaceData,
  viewModel: WaterAppViewModel,
) {
  if (!data.actor.isDeveloper) {
    LuxuryCard { StatusBadge("غير مصرح — هذا القسم محصور للمطور فقط", BadgeTone.CRIMSON) }
    return
  }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    GoldHeroBanner(
      title = "مركز إدارة التطبيق والاستضافة",
      subtitle = "فحص مباشر لبنية التطبيق، قاعدة البيانات، والمزامنة — بدون كشف أي أسرار.",
      badgeText = "صلاحية المطور النشطة",
      icon = Icons.Rounded.DeveloperMode,
    )
    GoldPrimaryButton("تحديث الفحص التشخيصي", onClick = { viewModel.refreshDeveloperDiagnostics() }, modifier = Modifier.fillMaxWidth().testTag("refresh_dev_diagnostics"))

    if (diagnostics != null) {
      LuxuryCard(highlighted = true) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("معلومات الحزمة والبناء", color = BrightGold, fontWeight = FontWeight.Bold)
          Text("Application ID: ${diagnostics.applicationId}")
          Text("الإصدار: ${diagnostics.versionName} (${diagnostics.versionCode})")
          Text("قاعدة البيانات: ${diagnostics.dbName} (v${diagnostics.dbVersion})")
          Text("إجمالي المؤسسات: ${diagnostics.tenantCount} • إجمالي المستخدمين: ${diagnostics.totalUsersCount}")
          Text("آخر خطأ مزامنة: ${diagnostics.lastSyncErrorSummary ?: "لا يوجد"}")
          Text("سجلات التدقيق في المؤسسة المحددة: ${diagnostics.recentAuditCount}")
        }
      }
    }

    SectionHeader("حالة المزامنة وصف Outbox للمؤسسة المحددة")
    Text("المعلقة: ${data.outboxItems.count { it.status == "PENDING" }} • المتزامنة: ${data.outboxItems.count { it.status == "SYNCED" }}")
  }
}
