package com.example.viewmodel

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.backup.BackupRestoreManager
import com.example.backup.RestoreSummary
import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.AttachmentEntity
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.BackupMetadataEntity
import com.example.data.local.entity.BeneficiaryEntity
import com.example.data.local.entity.CashboxEntity
import com.example.data.local.entity.CashboxTransactionEntity
import com.example.data.local.entity.DeliveryEntity
import com.example.data.local.entity.EmployeeTaskEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.FuelEntity
import com.example.data.local.entity.InventoryEntity
import com.example.data.local.entity.InvitationEntity
import com.example.data.local.entity.LookupOptionEntity
import com.example.data.local.entity.MaintenanceEntity
import com.example.data.local.entity.NotificationEntity
import com.example.data.local.entity.OperationEntity
import com.example.data.local.entity.PaymentEntity
import com.example.data.local.entity.SettlementEntity
import com.example.data.local.entity.SyncOutboxEntity
import com.example.data.local.entity.SyncStateEntity
import com.example.data.local.entity.TenantEntity
import com.example.data.local.entity.TrustedDeviceEntity
import com.example.data.local.entity.UserEntity
import com.example.data.local.entity.UserSessionEntity
import com.example.data.local.entity.VoucherEntity
import com.example.data.local.entity.VoucherItemEntity
import com.example.data.local.entity.WellEntity
import com.example.data.local.entity.WellPricingEntity
import com.example.data.remote.CloudTenantSyncRepository
import com.example.data.repository.AuditRepository
import com.example.data.repository.AuthAndInvitationRepository
import com.example.data.repository.ComprehensiveReport
import com.example.data.repository.CreateEmployeeRequest
import com.example.data.repository.CreateTenantRequest
import com.example.data.repository.CreateVoucherRequest
import com.example.data.repository.CreateWellRequest
import com.example.data.repository.DeveloperDiagnosticsSnapshot
import com.example.data.repository.FinanceRepository
import com.example.data.repository.LoginAttemptResult
import com.example.data.repository.OperationsSupportAndReportsRepository
import com.example.data.repository.OtpDispatchResult
import com.example.data.repository.RecordExpenseRequest
import com.example.data.repository.RecordFuelRequest
import com.example.data.repository.RecordPaymentRequest
import com.example.data.repository.ReportFilter
import com.example.data.repository.TenantRepository
import com.example.data.repository.UserRepository
import com.example.data.repository.VoucherRepository
import com.example.data.repository.WellConfigAndOperationsRepository
import com.example.data.repository.WellRepository
import com.example.domain.calculation.VoucherLineInput
import com.example.domain.model.CalculationMethodType
import com.example.domain.model.CurrencyCode
import com.example.domain.model.RecordStatus
import com.example.domain.model.UserRole
import com.example.domain.model.WellOperatingType
import com.example.domain.security.ActorContext
import com.example.printing.BondedPrinterDevice
import com.example.printing.VoucherPdfAndPrinterManager
import com.example.security.BiometricCapability
import com.example.security.BiometricHelper
import com.example.security.KeystoreVault
import com.example.sync.ConnectivityAndSyncManager
import com.example.sync.ConnectivityCheckResult
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DrawerSection(val titleArabic: String) {
  DASHBOARD("لوحة التحكم"),
  TENANTS("المؤسسات"),
  WELLS("الآبار والتسعير"),
  BENEFICIARIES("المستفيدون"),
  OPERATIONS("التشغيل والضخ والتسليم"),
  VOUCHERS("السندات والفواتير"),
  PAYMENTS("المدفوعات والتحصيل"),
  FINANCE("الحسابات والصناديق"),
  EXPENSES("المصروفات والوقود"),
  INVENTORY_MAINTENANCE("المخزون والصيانة"),
  STAFF_TASKS("الموظفون والمهام"),
  REPORTS("التقارير والتدقيق"),
  SETTINGS("الإعدادات والنسخ الاحتياطي"),
  DEVELOPER_CENTER("مركز إدارة التطبيق والاستضافة"),
  ;

  fun isVisibleFor(role: UserRole): Boolean =
    when (this) {
      DEVELOPER_CENTER -> role == UserRole.DEVELOPER
      TENANTS -> role == UserRole.DEVELOPER
      PAYMENTS, FINANCE, EXPENSES, REPORTS -> role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.ACCOUNTANT)
      OPERATIONS, INVENTORY_MAINTENANCE -> role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.WORKER)
      STAFF_TASKS -> role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.WORKER, UserRole.ACCOUNTANT)
      DASHBOARD, WELLS, BENEFICIARIES, VOUCHERS, SETTINGS -> true
    }
}

enum class AuthScreenStage {
  SPLASH,
  LOGIN,
  FIRST_ACTIVATION,
  FORGOT_PASSWORD,
  NEW_DEVICE_OTP,
}

data class FullWorkspaceData(
  val actor: ActorContext,
  val activeTenant: TenantEntity?,
  val allTenantsForDeveloper: List<TenantEntity>,
  val developerInvitations: List<InvitationEntity>,
  val wells: List<WellEntity>,
  val lookups: List<LookupOptionEntity>,
  val pricings: List<WellPricingEntity>,
  val beneficiaries: List<BeneficiaryEntity>,
  val operations: List<OperationEntity>,
  val deliveries: List<DeliveryEntity>,
  val vouchers: List<VoucherEntity>,
  val payments: List<PaymentEntity>,
  val cashboxes: List<CashboxEntity>,
  val cashboxTransactions: List<CashboxTransactionEntity>,
  val expenses: List<ExpenseEntity>,
  val fuelRecords: List<FuelEntity>,
  val inventory: List<InventoryEntity>,
  val maintenance: List<MaintenanceEntity>,
  val tasks: List<EmployeeTaskEntity>,
  val employees: List<UserEntity>,
  val invitations: List<InvitationEntity>,
  val notifications: List<NotificationEntity>,
  val attachments: List<AttachmentEntity>,
  val auditLogs: List<AuditLogEntity>,
  val outboxItems: List<SyncOutboxEntity>,
  val syncState: SyncStateEntity?,
  val backups: List<BackupMetadataEntity>,
  val trustedDevices: List<TrustedDeviceEntity>,
  val activeSessions: List<UserSessionEntity>,
  val settings: AppSettingsEntity?,
)

@OptIn(ExperimentalCoroutinesApi::class)
class WaterAppViewModel(
  private val appContext: Context,
  private val db: WaterSystemDatabase,
  private val vault: KeystoreVault,
  private val authRepo: AuthAndInvitationRepository,
  private val tenantRepo: TenantRepository,
  private val wellRepo: WellRepository,
  private val wellConfigRepo: WellConfigAndOperationsRepository,
  private val userRepo: UserRepository,
  private val voucherRepo: VoucherRepository,
  private val financeRepo: FinanceRepository,
  private val opsSupportRepo: OperationsSupportAndReportsRepository,
  private val auditRepo: AuditRepository,
  private val backupManager: BackupRestoreManager,
  private val syncManager: ConnectivityAndSyncManager,
  private val cloudSyncRepo: CloudTenantSyncRepository,
) : ViewModel() {

  private val _authStage = MutableStateFlow(AuthScreenStage.SPLASH)
  val authStage: StateFlow<AuthScreenStage> = _authStage.asStateFlow()

  private val _activeActor = MutableStateFlow<ActorContext?>(null)
  val activeActor: StateFlow<ActorContext?> = _activeActor.asStateFlow()

  private val _developerSelectedTenantId = MutableStateFlow<String?>(null)
  val developerSelectedTenantId: StateFlow<String?> = _developerSelectedTenantId.asStateFlow()

  private val _currentSection = MutableStateFlow(DrawerSection.DASHBOARD)
  val currentSection: StateFlow<DrawerSection> = _currentSection.asStateFlow()

  private val _selectedVoucherId = MutableStateFlow<String?>(null)
  val selectedVoucherId: StateFlow<String?> = _selectedVoucherId.asStateFlow()

  private val _selectedWellForPricingId = MutableStateFlow<String?>(null)
  val selectedWellForPricingId: StateFlow<String?> = _selectedWellForPricingId.asStateFlow()

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  private val _feedback = MutableStateFlow<String?>(null)
  val feedback: StateFlow<String?> = _feedback.asStateFlow()

  private val _pendingDeviceOtpPhone = MutableStateFlow("")
  val pendingDeviceOtpPhone: StateFlow<String> = _pendingDeviceOtpPhone.asStateFlow()

  private val _lastOtpResult = MutableStateFlow<OtpDispatchResult?>(null)
  val lastOtpResult: StateFlow<OtpDispatchResult?> = _lastOtpResult.asStateFlow()

  private val _biometricReadyUserPhone = MutableStateFlow<String?>(null)
  val biometricReadyUserPhone: StateFlow<String?> = _biometricReadyUserPhone.asStateFlow()

  private val _reportState = MutableStateFlow<ComprehensiveReport?>(null)
  val reportState: StateFlow<ComprehensiveReport?> = _reportState.asStateFlow()

  private val _devDiagnostics = MutableStateFlow<DeveloperDiagnosticsSnapshot?>(null)
  val devDiagnostics: StateFlow<DeveloperDiagnosticsSnapshot?> = _devDiagnostics.asStateFlow()

  private val _connectivityStatus = MutableStateFlow(syncManager.checkRealConnectivity())
  val connectivityStatus: StateFlow<ConnectivityCheckResult> = _connectivityStatus.asStateFlow()

  private val _bondedPrinters = MutableStateFlow<List<BondedPrinterDevice>>(emptyList())
  val bondedPrinters: StateFlow<List<BondedPrinterDevice>> = _bondedPrinters.asStateFlow()

  init {
    bootstrapSession()
  }

  private fun bootstrapSession() {
    viewModelScope.launch {
      try {
        val restored = authRepo.restoreActiveSession()
        if (restored != null) {
          _activeActor.value = restored
          _currentSection.value = DrawerSection.DASHBOARD
          val allTenants = db.tenantDao().observeAllTenants().first()
          if (restored.isDeveloper) {
            _developerSelectedTenantId.value = allTenants.firstOrNull()?.id
          }
          val u = db.userDao().getUserByUidForAuth(restored.userUid)
          if (u?.isBiometricEnabled == true) {
            _biometricReadyUserPhone.value = u.phone
          }
        } else {
          // Check if the most recent user on device has biometric enabled
          val latestSession = db.authAndSecurityDao().getLatestActiveSession()
          val candidate = latestSession?.let { db.userDao().getUserByUidForAuth(it.userUid) }
          if (candidate?.isBiometricEnabled == true && BiometricHelper.checkCapability(appContext) == BiometricCapability.AVAILABLE) {
            _biometricReadyUserPhone.value = candidate.phone
          }
        }
      } catch (_: Exception) {
        // Stay on login cleanly
      } finally {
        _authStage.value = AuthScreenStage.LOGIN
      }
    }
  }

  val workspaceState: StateFlow<FullWorkspaceData?> =
    combine(_activeActor, _developerSelectedTenantId, _selectedWellForPricingId) { actor, devTenantId, pricingWellId ->
      Triple(actor, devTenantId, pricingWellId)
    }
      .flatMapLatest { (actor, devTenantId, pricingWellId) ->
        if (actor == null) {
          flowOf(null)
        } else {
          buildWorkspaceFlow(actor, devTenantId, pricingWellId)
        }
      }
      .catch { e ->
        if (e is CancellationException) throw e
        _feedback.value = e.message ?: "تعذر تحميل بيانات مساحة العمل."
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

  private fun buildWorkspaceFlow(
    actor: ActorContext,
    devTenantId: String?,
    pricingWellId: String?,
  ): Flow<FullWorkspaceData> {
    val allTenantsFlow =
      if (actor.isDeveloper) tenantRepo.observeVisibleTenants(actor)
      else tenantRepo.observeVisibleTenants(actor)
    val devInvitesFlow =
      if (actor.isDeveloper) authRepo.observeAllInvitationsForDeveloper(actor)
      else flowOf(emptyList())

    return combine(allTenantsFlow, devInvitesFlow) { tenants, devInvites ->
      tenants to devInvites
    }.flatMapLatest { (tenants, devInvites) ->
      val effectiveTenantId =
        if (actor.isDeveloper) {
          devTenantId?.takeIf { id -> tenants.any { it.id == id } } ?: tenants.firstOrNull()?.id ?: ""
        } else {
          actor.tenantId
        }

      if (effectiveTenantId.isBlank()) {
        flowOf(
          FullWorkspaceData(
            actor = actor,
            activeTenant = null,
            allTenantsForDeveloper = tenants,
            developerInvitations = devInvites,
            wells = emptyList(),
            lookups = emptyList(),
            pricings = emptyList(),
            beneficiaries = emptyList(),
            operations = emptyList(),
            deliveries = emptyList(),
            vouchers = emptyList(),
            payments = emptyList(),
            cashboxes = emptyList(),
            cashboxTransactions = emptyList(),
            expenses = emptyList(),
            fuelRecords = emptyList(),
            inventory = emptyList(),
            maintenance = emptyList(),
            tasks = emptyList(),
            employees = emptyList(),
            invitations = emptyList(),
            notifications = emptyList(),
            attachments = emptyList(),
            auditLogs = emptyList(),
            outboxItems = emptyList(),
            syncState = null,
            backups = emptyList(),
            trustedDevices = emptyList(),
            activeSessions = emptyList(),
            settings = null,
          )
        )
      } else {
        val tenantObj = tenants.firstOrNull { it.id == effectiveTenantId }
        val wellsAndPricingsFlow = combine(
          wellRepo.observeWells(actor, effectiveTenantId),
          db.lookupAndPricingDao().observeAllActivePricingsByTenant(effectiveTenantId),
        ) { wells, allPricings -> wells to allPricings }

        val f1 = combine(
          wellsAndPricingsFlow,
          wellConfigRepo.observeLookups(actor, effectiveTenantId),
          wellConfigRepo.observeBeneficiaries(actor, effectiveTenantId),
          if (actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.WORKER)) wellConfigRepo.observeOperations(actor, effectiveTenantId) else flowOf(emptyList()),
          voucherRepo.observeDeliveries(actor, effectiveTenantId),
        ) { wellsPair, lookups, beneficiaries, ops, deliveries ->
          listOf(wellsPair.first, lookups, beneficiaries, ops, deliveries, wellsPair.second)
        }

        val f2 = combine(
          voucherRepo.observeVouchers(actor, effectiveTenantId),
          if (actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.ACCOUNTANT)) financeRepo.observePayments(actor, effectiveTenantId) else flowOf(emptyList()),
          if (actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.ACCOUNTANT)) financeRepo.observeCashboxes(actor, effectiveTenantId) else flowOf(emptyList()),
          if (actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.ACCOUNTANT)) financeRepo.observeCashboxTransactions(actor, effectiveTenantId) else flowOf(emptyList()),
          if (actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.ACCOUNTANT)) financeRepo.observeExpenses(actor, effectiveTenantId) else flowOf(emptyList()),
        ) { vouchers, payments, cashboxes, cbxTxs, expenses ->
          listOf(vouchers, payments, cashboxes, cbxTxs, expenses)
        }

        val f3 = combine(
          if (actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.ACCOUNTANT)) financeRepo.observeFuelRecords(actor, effectiveTenantId) else flowOf(emptyList()),
          opsSupportRepo.observeInventory(actor, effectiveTenantId),
          opsSupportRepo.observeMaintenance(actor, effectiveTenantId),
          opsSupportRepo.observeTasks(actor, effectiveTenantId),
          if (actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER)) userRepo.observeTenantUsers(actor, effectiveTenantId) else flowOf(emptyList()),
        ) { fuel, inv, maint, tasks, users ->
          listOf(fuel, inv, maint, tasks, users)
        }

        val f4 = combine(
          if (actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER)) authRepo.observeInvitationsForTenant(actor, effectiveTenantId) else flowOf(emptyList()),
          opsSupportRepo.observeNotifications(actor, effectiveTenantId),
          opsSupportRepo.observeAttachments(actor, effectiveTenantId),
          if (actor.role in setOf(UserRole.DEVELOPER, UserRole.MANAGER, UserRole.ACCOUNTANT)) auditRepo.observeAuditLogs(actor, effectiveTenantId) else flowOf(emptyList()),
          auditRepo.observeOutbox(actor, effectiveTenantId),
        ) { invites, notifs, atts, audits, outbox ->
          listOf(invites, notifs, atts, audits, outbox)
        }

        val f5 = combine(
          syncManager.observeSyncState(actor, effectiveTenantId),
          backupManager.observeBackups(actor, effectiveTenantId),
          if (!actor.isDeveloper) authRepo.observeTrustedDevices(actor) else flowOf(emptyList()),
          if (!actor.isDeveloper) authRepo.observeUserSessions(actor) else flowOf(emptyList()),
          opsSupportRepo.observeSettings(actor, effectiveTenantId),
        ) { syncState, backups, devices, sessions, settings ->
          listOf(syncState, backups, devices, sessions, settings)
        }

        combine(f1, f2, f3, f4, f5) { a1, a2, a3, a4, a5 ->
          @Suppress("UNCHECKED_CAST")
          val wells = a1[0] as List<WellEntity>
          @Suppress("UNCHECKED_CAST")
          val pricings = a1[5] as List<WellPricingEntity>

          @Suppress("UNCHECKED_CAST")
          FullWorkspaceData(
            actor = actor,
            activeTenant = tenantObj,
            allTenantsForDeveloper = tenants,
            developerInvitations = devInvites,
            wells = wells,
            lookups = a1[1] as List<LookupOptionEntity>,
            pricings = pricings,
            beneficiaries = a1[2] as List<BeneficiaryEntity>,
            operations = a1[3] as List<OperationEntity>,
            deliveries = a1[4] as List<DeliveryEntity>,
            vouchers = a2[0] as List<VoucherEntity>,
            payments = a2[1] as List<PaymentEntity>,
            cashboxes = a2[2] as List<CashboxEntity>,
            cashboxTransactions = a2[3] as List<CashboxTransactionEntity>,
            expenses = a2[4] as List<ExpenseEntity>,
            fuelRecords = a3[0] as List<FuelEntity>,
            inventory = a3[1] as List<InventoryEntity>,
            maintenance = a3[2] as List<MaintenanceEntity>,
            tasks = a3[3] as List<EmployeeTaskEntity>,
            employees = a3[4] as List<UserEntity>,
            invitations = a4[0] as List<InvitationEntity>,
            notifications = a4[1] as List<NotificationEntity>,
            attachments = a4[2] as List<AttachmentEntity>,
            auditLogs = a4[3] as List<AuditLogEntity>,
            outboxItems = a4[4] as List<SyncOutboxEntity>,
            syncState = a5[0] as SyncStateEntity?,
            backups = a5[1] as List<BackupMetadataEntity>,
            trustedDevices = a5[2] as List<TrustedDeviceEntity>,
            activeSessions = a5[3] as List<UserSessionEntity>,
            settings = a5[4] as AppSettingsEntity?,
          )
        }
      }
    }
  }

  fun clearFeedback() {
    _feedback.value = null
  }

  fun reportUiMessage(message: String) {
    _feedback.value = message
  }

  fun setAuthStage(stage: AuthScreenStage) {
    _lastOtpResult.value = null
    _authStage.value = stage
  }

  fun selectDrawerSection(section: DrawerSection) {
    val actor = _activeActor.value ?: return
    if (!section.isVisibleFor(actor.role)) {
      _feedback.value = "صلاحياتك الحالية لا تسمح بالوصول إلى ${section.titleArabic}."
      return
    }
    _currentSection.value = section
    if (section == DrawerSection.REPORTS) {
      refreshReports()
    } else if (section == DrawerSection.DEVELOPER_CENTER) {
      refreshDeveloperDiagnostics()
    }
  }

  fun selectDeveloperTenant(tenantId: String) {
    val actor = _activeActor.value ?: return
    if (!actor.isDeveloper) return
    _developerSelectedTenantId.value = tenantId
    _feedback.value = "تم تحديد المؤسسة للعرض والإدارة."
  }

  fun selectVoucherDetail(voucherId: String?) {
    _selectedVoucherId.value = voucherId
  }

  fun selectWellForPricing(wellId: String) {
    _selectedWellForPricingId.value = wellId
  }

  private fun launchAction(block: suspend () -> Unit) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        block()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _feedback.value = e.message ?: "حدث خطأ غير متوقع."
      } finally {
        _isBusy.value = false
      }
    }
  }

  // ===== AUTHENTICATION ACTIONS =====

  fun login(phone: String, password: String) = launchAction {
    when (val res = authRepo.loginWithPhoneAndPassword(phone, password)) {
      is LoginAttemptResult.Authenticated -> {
        _activeActor.value = res.actor
        _currentSection.value = DrawerSection.DASHBOARD
        val u = db.userDao().getUserByUidForAuth(res.actor.userUid)
        if (u?.isBiometricEnabled == true) _biometricReadyUserPhone.value = u.phone
        _feedback.value = "مرحبًا ${res.actor.fullName}."
      }
      is LoginAttemptResult.RequiresNewDeviceOtp -> {
        _pendingDeviceOtpPhone.value = res.user.phone
        _lastOtpResult.value = OtpDispatchResult(
          expiresAtMillis = System.currentTimeMillis() + 300_000L,
          deliveryNotice = "هذا جهاز جديد أو غير موثوق. أدخل رمز التحقق لربطه.",
          localSimulationOtpForOfflineTesting = res.maskedChallengeHint,
        )
        _authStage.value = AuthScreenStage.NEW_DEVICE_OTP
      }
      is LoginAttemptResult.Rejected -> {
        _feedback.value = res.message
      }
    }
  }

  fun verifyNewDeviceOtp(otpCode: String) = launchAction {
    val actor = authRepo.verifyNewDeviceOtpAndLogin(_pendingDeviceOtpPhone.value, otpCode)
    _activeActor.value = actor
    _currentSection.value = DrawerSection.DASHBOARD
    _lastOtpResult.value = null
    _feedback.value = "تم توثيق الجهاز وتسجيل الدخول بنجاح."
  }

  fun activateWithInvitation(phone: String, inviteCode: String, pass: String, confirm: String) = launchAction {
    val actor = authRepo.activateAccountWithInvitation(phone, inviteCode, pass, confirm)
    _activeActor.value = actor
    _currentSection.value = DrawerSection.DASHBOARD
    _feedback.value = "تم تفعيل حسابك وإنشاء كلمة المرور بنجاح."
  }

  fun requestOtp(phone: String, purpose: String) = launchAction {
    val result = authRepo.requestOtpChallenge(phone, purpose)
    _lastOtpResult.value = result
    _feedback.value = result.deliveryNotice
  }

  fun recoverPassword(phone: String, otp: String, newPass: String, confirm: String) = launchAction {
    val actor = authRepo.completeAccountRecovery(phone, otp, newPass, confirm)
    _lastOtpResult.value = null
    _authStage.value = AuthScreenStage.LOGIN
    _feedback.value = "تمت استعادة الحساب (${actor.fullName}) وتحديث كلمة المرور. يمكنك الدخول الآن."
  }

  fun unlockWithBiometricHardware() = launchAction {
    val phone = _biometricReadyUserPhone.value ?: throw IllegalStateException("البصمة غير مفعلة على هذا الجهاز.")
    val user = db.userDao().getUserByPhone(phone) ?: throw IllegalArgumentException("المستخدم غير موجود.")
    if (!user.isBiometricEnabled) throw IllegalStateException("المصادقة الحيوية غير مفعلة لهذا الحساب.")
    val actor = ActorContext(
      userUid = user.uid,
      tenantId = user.tenantId,
      role = UserRole.fromString(user.role),
      fullName = user.fullName,
      assignedWellIds = user.assignedWellIdsCsv.split(",").filter { it.isNotBlank() }.toSet(),
    )
    _activeActor.value = actor
    _currentSection.value = DrawerSection.DASHBOARD
    _feedback.value = "تم التحقق بالبصمة والدخول."
  }

  fun unlockDeveloperFromVerifiedGoogle() = launchAction {
    val googleUser = Firebase.auth.currentUser
      ?: throw IllegalStateException("يجب المصادقة عبر حساب Google المخول أولاً.")
    val email = googleUser.email ?: throw IllegalStateException("لم يتم توفير البريد الإلكتروني للحساب.")
    val actor = authRepo.unlockDeveloperWorkspace(email, googleUser.uid)
    _activeActor.value = actor
    val tenants = db.tenantDao().observeAllTenants().first()
    _developerSelectedTenantId.value = tenants.firstOrNull()?.id
    _currentSection.value = DrawerSection.DASHBOARD
    _feedback.value = "مرحبًا بك في مساحة المطور المعتمدة."
  }

  fun logout() = launchAction {
    val actor = _activeActor.value
    if (actor != null && !actor.isDeveloper) {
      authRepo.logout(actor)
    }
    _activeActor.value = null
    _selectedVoucherId.value = null
    _authStage.value = AuthScreenStage.LOGIN
  }

  // ===== DEVELOPER & TENANTS =====

  fun createTenantAndManagerInvite(
    code: String,
    name: String,
    ownerName: String,
    managerPhone: String,
    address: String,
    currency: CurrencyCode,
  ) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val created = tenantRepo.createTenantWithManager(
      actor = actor,
      request = CreateTenantRequest(
        code = code,
        name = name,
        ownerName = ownerName,
        managerPhone = managerPhone,
        address = address,
        defaultCurrency = currency,
      ),
    )
    val invite = authRepo.createInvitation(
      actor = actor,
      targetTenantId = created.tenant.id,
      targetPhone = managerPhone,
      targetName = ownerName,
      role = UserRole.MANAGER,
    )
    authRepo.ensureTenantDefaultsSeeded(created.tenant.id, actor.userUid, currency.name, System.currentTimeMillis())
    _developerSelectedTenantId.value = created.tenant.id
    _feedback.value = "تم إنشاء المؤسسة «${created.tenant.name}». كود تفعيل المدير: ${invite.inviteCode}"
  }

  fun changeTenantStatus(tenantId: String, status: RecordStatus, reason: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    tenantRepo.changeTenantStatus(actor, tenantId, status, reason)
    _feedback.value = "تم تحديث حالة المؤسسة إلى ${status.arabicLabel}."
  }

  // ===== WELLS, LOOKUPS & PRICING =====

  private fun currentEffectiveTenantId(): String {
    val actor = _activeActor.value ?: throw IllegalStateException("لا توجد جلسة نشطة.")
    return if (actor.isDeveloper) {
      _developerSelectedTenantId.value ?: throw IllegalStateException("اختر مؤسسة أولاً.")
    } else {
      actor.tenantId
    }
  }

  fun createWell(
    code: String,
    name: String,
    location: String,
    supervisorName: String,
    supervisorPhone: String,
    operatingType: WellOperatingType,
    calcMethod: CalculationMethodType,
  ) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    val well = wellRepo.createWell(
      actor = actor,
      request = CreateWellRequest(
        targetTenantId = tenantId,
        code = code,
        name = name,
        location = location,
        supervisorName = supervisorName,
        supervisorPhone = supervisorPhone,
        operatingSystemType = operatingType,
        calculationMethod = calcMethod,
      ),
    )
    _selectedWellForPricingId.value = well.id
    _feedback.value = "تم إنشاء البئر «${well.name}» بنجاح."
  }

  fun updateWellDetails(
    wellId: String,
    name: String,
    location: String,
    supervisorName: String,
    supervisorPhone: String,
    operatingType: WellOperatingType,
    calcMethod: CalculationMethodType,
  ) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    wellRepo.updateWellDetails(actor, tenantId, wellId, name, location, supervisorName, supervisorPhone, operatingType, calcMethod)
    _feedback.value = "تم تحديث بيانات البئر «$name»."
  }

  fun changeWellStatus(wellId: String, status: RecordStatus, reason: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    wellRepo.changeWellStatus(actor, tenantId, wellId, status, reason)
    _feedback.value = "تم تحديث حالة البئر."
  }

  fun addLookupOption(category: String, name: String, code: String, conversionFactor: Double) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    wellConfigRepo.addLookupOption(actor, tenantId, category, name, code, conversionFactor)
    _feedback.value = "تمت إضافة خيار «$name» بنجاح."
  }

  fun toggleLookupOption(optionId: String, active: Boolean) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    wellConfigRepo.toggleLookupOptionActive(actor, tenantId, optionId, active)
    _feedback.value = if (active) "تم تفعيل الخيار." else "تم تعطيل الخيار مع حفظ السندات التاريخية."
  }

  fun setWellPricing(wellId: String, unitOptionId: String, methodType: CalculationMethodType, unitPrice: Double, currency: CurrencyCode) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    wellConfigRepo.setWellPricing(actor, tenantId, wellId, unitOptionId, methodType, unitPrice, currency)
    _selectedWellForPricingId.value = wellId
    _feedback.value = "تم تحديث تسعيرة البئر."
  }

  // ===== BENEFICIARIES & OPERATIONS =====

  fun createBeneficiary(code: String, name: String, phone: String, address: String, wellId: String?) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    val ben = wellConfigRepo.createBeneficiary(actor, tenantId, code, name, phone, address, wellId = wellId)
    _feedback.value = "تم تسجيل المستفيد «${ben.fullName}»."
  }

  fun updateBeneficiary(beneficiaryId: String, fullName: String, phone: String, address: String, notes: String, wellId: String?, status: RecordStatus) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    wellConfigRepo.updateBeneficiary(actor, tenantId, beneficiaryId, fullName, phone, address, notes, wellId, status)
    _feedback.value = "تم تحديث بيانات المستفيد «$fullName»."
  }

  fun startOperation(wellId: String, energySource: String, fuelStart: Double?, notes: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    wellConfigRepo.startOperation(actor, tenantId, wellId, energySource, fuelStart, notes)
    _feedback.value = "تم بدء دورة التشغيل والضخ."
  }

  fun finishOperation(operationId: String, fuelEnd: Double?, notes: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    wellConfigRepo.finishOperation(actor, tenantId, operationId, fuelEnd, notes)
    _feedback.value = "تم إنهاء دورة التشغيل بنجاح."
  }

  // ===== VOUCHERS & FINANCE =====

  fun createDeliveryVoucher(
    wellId: String,
    beneficiaryId: String,
    operationId: String?,
    calcMethodId: String,
    items: List<VoucherLineInput>,
    initialPaid: Double,
    cashboxId: String?,
    notes: String,
    approveNow: Boolean,
  ) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    val res = voucherRepo.createDeliveryAndVoucher(
      actor = actor,
      request = CreateVoucherRequest(
        tenantId = tenantId,
        wellId = wellId,
        beneficiaryId = beneficiaryId,
        operationId = operationId,
        calculationMethodId = calcMethodId,
        items = items,
        initialPaidAmount = initialPaid,
        initialCashboxId = cashboxId,
        notes = notes,
        approveImmediately = approveNow,
      ),
    )
    _selectedVoucherId.value = res.voucher.id
    _feedback.value = "تم إصدار السند رقم ${res.voucher.voucherNumber} بنجاح."
  }

  fun addVoucherSettlement(voucherId: String, type: String, amount: Double, reason: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    voucherRepo.addVoucherSettlementOrAmendment(actor, tenantId, voucherId, type, amount, reason)
    _feedback.value = "تم تسجيل التسوية وتوثيق السبب في سجل التدقيق."
  }

  fun approveDraftVoucher(voucherId: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    voucherRepo.approveDraftVoucher(actor, tenantId, voucherId)
    _feedback.value = "تم اعتماد السند."
  }

  fun cancelVoucher(voucherId: String, reason: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    voucherRepo.cancelVoucher(actor, tenantId, voucherId, reason)
    _feedback.value = "تم إلغاء السند مع حفظ الأثر في السجل."
  }

  fun recordPayment(
    voucherId: String,
    cashboxId: String,
    amount: Double,
    currency: String,
    method: String,
    notes: String,
    referenceNumber: String = "",
  ) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    financeRepo.recordPayment(
      actor = actor,
      request = RecordPaymentRequest(
        tenantId = tenantId,
        voucherId = voucherId,
        cashboxId = cashboxId,
        amount = amount,
        currency = currency,
        paymentMethod = method,
        referenceNumber = referenceNumber,
        notes = notes,
      ),
    )
    _feedback.value = "تم تحصيل الدفعة وتحديث السند والصندوق والقيود المالية."
  }

  fun reversePayment(paymentId: String, reason: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    financeRepo.reversePayment(actor, tenantId, paymentId, reason)
    _feedback.value = "تم عكس الدفعة وإعادة تحديث السند والصندوق وسجل التدقيق."
  }

  fun createCashbox(code: String, name: String, currency: CurrencyCode, openingBalance: Double) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    financeRepo.createCashbox(actor, tenantId, code, name, currency, openingBalance)
    _feedback.value = "تم إنشاء الصندوق «$name»."
  }

  fun changeCashboxStatus(cashboxId: String, status: RecordStatus, reason: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    financeRepo.changeCashboxStatus(actor, tenantId, cashboxId, status, reason)
    _feedback.value = "تم تحديث حالة الصندوق إلى ${status.arabicLabel}."
  }

  fun recordCashboxMovement(cashboxId: String, type: String, amount: Double, description: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    financeRepo.recordCashboxMovement(actor, tenantId, cashboxId, type, amount, description)
    _feedback.value = "تم ترحيل الحركة المالية على الصندوق."
  }

  fun transferBetweenCashboxes(fromId: String, toId: String, amount: Double, exchangeRate: Double?, reason: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    financeRepo.transferBetweenCashboxes(actor, tenantId, fromId, toId, amount, exchangeRate, reason)
    _feedback.value = "تم التحويل بين الصندوقين بنجاح."
  }

  fun recordExpense(wellId: String?, cashboxId: String, type: String, amount: Double, currency: String, vendor: String, desc: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    financeRepo.recordExpense(
      actor = actor,
      request = RecordExpenseRequest(
        tenantId = tenantId,
        wellId = wellId,
        cashboxId = cashboxId,
        expenseType = type,
        amount = amount,
        currency = currency,
        vendorName = vendor,
        description = desc,
      ),
    )
    _feedback.value = "تم تسجيل المصروف وخصمه من الصندوق."
  }

  fun recordFuel(wellId: String, fuelType: String, liters: Double, unitPrice: Double, currency: String, supplier: String, cashboxId: String?) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    financeRepo.recordFuelPurchase(
      actor = actor,
      request = RecordFuelRequest(
        tenantId = tenantId,
        wellId = wellId,
        fuelType = fuelType,
        quantityLiters = liters,
        unitPrice = unitPrice,
        currency = currency,
        supplierName = supplier,
        deductFromCashboxId = cashboxId,
      ),
    )
    _feedback.value = "تم تسجيل الوقود للبنود المخصصة."
  }

  // ===== STAFF, INVITATIONS, TASKS, INVENTORY, MAINTENANCE =====

  fun createEmployeeAndInvite(fullName: String, phone: String, role: UserRole, wellIds: Set<String>) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    val user = userRepo.createEmployee(actor, CreateEmployeeRequest(tenantId, fullName, phone, role, wellIds))
    val invite = authRepo.createInvitation(actor, tenantId, phone, fullName, role, wellIds)
    _feedback.value = "تمت إضافة الموظف «${user.fullName}». كود التفعيل: ${invite.inviteCode}"
  }

  fun updateEmployee(userUid: String, fullName: String, role: UserRole, wellIds: Set<String>, status: RecordStatus) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    userRepo.updateEmployee(actor, tenantId, userUid, fullName, role, wellIds, status)
    _feedback.value = "تم تحديث بيانات الموظف «$fullName»."
  }

  fun createInventoryItem(wellId: String?, name: String, sku: String, unit: String, qty: Double, threshold: Double, cost: Double, currency: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    opsSupportRepo.createInventoryItem(actor, tenantId, wellId, name, sku, unit, qty, threshold, cost, currency)
    _feedback.value = "تمت إضافة صنف المخزون «$name»."
  }

  fun adjustInventory(itemId: String, delta: Double) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    opsSupportRepo.adjustInventoryStock(actor, tenantId, itemId, delta)
    _feedback.value = "تم تحديث رصيد المخزون."
  }

  fun reportMaintenance(wellId: String, title: String, desc: String, estCost: Double, currency: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    opsSupportRepo.reportMaintenance(actor, tenantId, wellId, title, desc, estCost, currency)
    _feedback.value = "تم تسجيل بلاغ الصيانة وإرسال التنبيه."
  }

  fun completeMaintenance(id: String, actualCost: Double, cashboxId: String?) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    opsSupportRepo.completeMaintenanceWithCost(actor, tenantId, id, actualCost, cashboxId)
    _feedback.value = "تم إغلاق طلب الصيانة."
  }

  fun assignTask(wellId: String?, assigneeUid: String, title: String, desc: String, priority: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    opsSupportRepo.assignEmployeeTask(actor, tenantId, wellId, assigneeUid, title, desc, priority, System.currentTimeMillis() + 86_400_000L)
    _feedback.value = "تم إسناد المهمة وإشعار الموظف."
  }

  fun updateTaskStatus(taskId: String, status: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    opsSupportRepo.updateTaskStatus(actor, tenantId, taskId, status)
    _feedback.value = "تم تحديث حالة المهمة."
  }

  fun markNotificationRead(id: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    opsSupportRepo.markNotificationRead(actor, tenantId, id)
  }

  fun attachImageUri(ownerType: String, ownerId: String, uri: Uri) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    val dir = File(appContext.filesDir, "attachments").apply { mkdirs() }
    val fileName = "att_${System.currentTimeMillis()}.jpg"
    val outFile = File(dir, fileName)
    appContext.contentResolver.openInputStream(uri)?.use { input ->
      outFile.outputStream().use { output -> input.copyTo(output) }
    }
    opsSupportRepo.registerAttachment(
      actor = actor,
      tenantId = tenantId,
      wellId = null,
      ownerEntityType = ownerType,
      ownerEntityId = ownerId,
      fileName = fileName,
      localUri = outFile.absolutePath,
      mimeType = appContext.contentResolver.getType(uri) ?: "image/*",
      sizeBytes = outFile.length(),
    )
    _feedback.value = "تم حفظ المرفق محليًا بنجاح."
  }

  // ===== REPORTS, PRINTING, BACKUP, SETTINGS, SYNC & DEVELOPER =====

  fun refreshReports(filter: ReportFilter = ReportFilter()) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    _reportState.value = opsSupportRepo.buildComprehensiveReport(actor, tenantId, filter)
  }

  fun refreshDeveloperDiagnostics() = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    _devDiagnostics.value = opsSupportRepo.collectDeveloperDiagnostics(actor)
  }

  fun updateAppSettings(dark: Boolean, requireBioOps: Boolean, header: String, phone: String, fontScale: Float) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    opsSupportRepo.updateSettings(actor, tenantId, dark, requireBioOps, header, phone, fontScale)
    _feedback.value = "تم حفظ الإعدادات."
  }

  fun setBiometricEnabled(enabled: Boolean) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    authRepo.setBiometricEnabled(actor, enabled)
    val u = db.userDao().getUserByUidForAuth(actor.userUid)
    _biometricReadyUserPhone.value = if (enabled) u?.phone else null
    _feedback.value = if (enabled) "تم تفعيل الدخول بالبصمة." else "تم تعطيل الدخول بالبصمة."
  }

  fun changePhoneNumber(newPhone: String, otpCode: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    authRepo.changePhoneNumber(actor, newPhone, otpCode)
    _lastOtpResult.value = null
    _feedback.value = "تم تغيير رقم الهاتف بنجاح."
  }

  fun revokeDevice(deviceId: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    authRepo.revokeTrustedDevice(actor, deviceId)
    _feedback.value = "تم سحب الثقة من الجهاز."
  }

  fun revokeSession(sessionId: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    authRepo.revokeSession(actor, sessionId)
    _feedback.value = "تم إنهاء الجلسة."
  }

  fun createLocalBackup() = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    val meta = backupManager.createTenantBackupZip(actor, tenantId)
    _feedback.value = "تم إنشاء نسخة احتياطية موثقة: ${meta.fileName}"
  }

  fun restoreLocalBackup(filePath: String) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    val summary = backupManager.restoreTenantBackupZip(actor, tenantId, File(filePath))
    _feedback.value = "تمت الاستعادة بنجاح (الآبار: ${summary.wellsRestored}، المستفيدون: ${summary.beneficiariesRestored}، الصناديق: ${summary.cashboxesRestored})."
  }

  fun restoreExternalBackupUri(uri: Uri) = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    val tempFile = File(appContext.cacheDir, "restore_import_${System.currentTimeMillis()}.zip")
    try {
      appContext.contentResolver.openInputStream(uri)?.use { input ->
        tempFile.outputStream().use { output -> input.copyTo(output) }
      } ?: throw IllegalArgumentException("تعذر فتح ملف النسخة الاحتياطية المحدد.")
      val summary = backupManager.restoreTenantBackupZip(actor, tenantId, tempFile)
      _feedback.value = "تمت استعادة النسخة الخارجية بنجاح (الآبار: ${summary.wellsRestored}، المستفيدون: ${summary.beneficiariesRestored}، الصناديق: ${summary.cashboxesRestored})."
    } finally {
      runCatching { tempFile.delete() }
    }
  }

  fun checkConnectivityAndSync() = launchAction {
    val actor = _activeActor.value ?: return@launchAction
    val tenantId = currentEffectiveTenantId()
    _connectivityStatus.value = syncManager.checkRealConnectivity()
    val res = syncManager.runTenantSync(actor, tenantId)
    res.onSuccess { count ->
      _feedback.value = if (count == 0) "متصل — لا توجد عمليات معلقة للمزامنة." else "تمت مزامنة $count عملية بنجاح."
    }.onFailure { err ->
      _feedback.value = err.message ?: "تعذر إتمام المزامنة."
    }
  }

  fun generateAndPrintOrShareVoucher(
    activity: Activity?,
    voucher: VoucherEntity,
    items: List<VoucherItemEntity>,
    tenantName: String,
    settings: AppSettingsEntity?,
    shareOnly: Boolean,
  ) {
    try {
      val pdf = VoucherPdfAndPrinterManager.generateVoucherPdf(
        context = appContext,
        voucher = voucher,
        items = items,
        tenantName = tenantName,
        headerTitle = settings?.receiptHeaderTitle ?: tenantName,
        contactPhone = settings?.receiptContactPhone ?: "",
      )
      if (shareOnly) {
        VoucherPdfAndPrinterManager.shareVoucherPdf(appContext, pdf, voucher.voucherNumber)
      } else if (activity != null) {
        VoucherPdfAndPrinterManager.printVoucherPdf(activity, pdf, voucher.voucherNumber)
      } else {
        _feedback.value = "تم حفظ ملف PDF في: ${pdf.name}"
      }
    } catch (e: Exception) {
      _feedback.value = e.message ?: "تعذر إنشاء PDF."
    }
  }

  fun generateAndPrintOrShareReport(
    activity: Activity?,
    report: ComprehensiveReport,
    tenantName: String,
    filterLabel: String,
    settings: AppSettingsEntity?,
    shareOnly: Boolean,
  ) {
    try {
      val pdf = VoucherPdfAndPrinterManager.generateReportPdf(
        context = appContext,
        report = report,
        tenantName = tenantName,
        filterLabel = filterLabel,
        headerTitle = settings?.receiptHeaderTitle ?: tenantName,
      )
      if (shareOnly) {
        VoucherPdfAndPrinterManager.sharePdf(appContext, pdf, "تقرير منظومة المياه — $tenantName", "مشاركة التقرير PDF")
      } else if (activity != null) {
        VoucherPdfAndPrinterManager.printPdf(activity, pdf, "تقرير_$tenantName", pdf.name)
      } else {
        _feedback.value = "تم حفظ تقرير PDF في: ${pdf.name}"
      }
    } catch (e: Exception) {
      _feedback.value = e.message ?: "تعذر تصدير التقرير PDF."
    }
  }

  fun loadBondedPrinters() {
    VoucherPdfAndPrinterManager.getBondedPrinters(appContext)
      .onSuccess { _bondedPrinters.value = it }
      .onFailure { _feedback.value = it.message ?: "تعذر قراءة الطابعات المقترنة." }
  }

  fun printToBluetooth(address: String, voucher: VoucherEntity, items: List<VoucherItemEntity>, tenantName: String) = launchAction {
    val res = VoucherPdfAndPrinterManager.printReceiptToBluetoothDevice(appContext, address, voucher, items, tenantName)
    res.onSuccess { _feedback.value = "تمت الطباعة عبر طابعة البلوتوث بنجاح." }
      .onFailure { _feedback.value = it.message ?: "فشلت الطباعة عبر البلوتوث." }
  }

  suspend fun getItemsForVoucher(voucherId: String): List<VoucherItemEntity> {
    val actor = _activeActor.value ?: return emptyList()
    val tenantId = currentEffectiveTenantId()
    return voucherRepo.getVoucherWithItems(actor, tenantId, voucherId).second
  }

  suspend fun getPaymentsForVoucher(voucherId: String): List<PaymentEntity> {
    val actor = _activeActor.value ?: return emptyList()
    val tenantId = currentEffectiveTenantId()
    return db.financeDao().getPaymentsForVoucher(voucherId, tenantId)
  }

  suspend fun getSettlementsForVoucher(voucherId: String): List<SettlementEntity> {
    val actor = _activeActor.value ?: return emptyList()
    val tenantId = currentEffectiveTenantId()
    return db.financeDao().getSettlementsForVoucher(voucherId, tenantId)
  }
}
