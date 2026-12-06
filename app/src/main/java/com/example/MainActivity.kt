package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.backup.BackupRestoreManager
import com.example.data.local.WaterSystemDatabase
import com.example.data.remote.CloudTenantSyncRepository
import com.example.data.repository.AuditRepository
import com.example.data.repository.AuthAndInvitationRepository
import com.example.data.repository.FinanceRepository
import com.example.data.repository.OperationsSupportAndReportsRepository
import com.example.data.repository.TenantRepository
import com.example.data.repository.UserRepository
import com.example.data.repository.VoucherRepository
import com.example.data.repository.WellConfigAndOperationsRepository
import com.example.data.repository.WellRepository
import com.example.printing.VoucherPdfAndPrinterManager
import com.example.security.KeystoreVault
import com.example.sync.ConnectivityAndSyncManager
import com.example.ui.screens.AuthFlowHost
import com.example.ui.screens.BeneficiariesScreen
import com.example.ui.screens.CashboxesAndAccountsScreen
import com.example.ui.screens.DeveloperCenterScreen
import com.example.ui.screens.DrawerContentSheet
import com.example.ui.screens.ExpensesAndFuelScreen
import com.example.ui.screens.GeneralSettingsBackupAndSyncScreen
import com.example.ui.screens.InventoryAndMaintenanceScreen
import com.example.ui.screens.OperationsAndPumpingScreen
import com.example.ui.screens.PaymentsCollectionScreen
import com.example.ui.screens.ReportsAndAuditScreen
import com.example.ui.screens.RoleDashboardScreen
import com.example.ui.screens.StaffAndTasksScreen
import com.example.ui.screens.TenantsManagementScreen
import com.example.ui.screens.VouchersWorkspaceScreen
import com.example.ui.screens.WellsConfigAndPricingScreen
import com.example.ui.theme.BrightGold
import com.example.ui.theme.WaterSystemTheme
import com.example.viewmodel.DrawerSection
import com.example.viewmodel.WaterAppViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  @OptIn(ExperimentalMaterial3Api::class)
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    setContent {
      val appViewModel: WaterAppViewModel =
        viewModel(
          factory =
            viewModelFactory {
              initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val db = WaterSystemDatabase.getInstance(app)
                val vault = KeystoreVault(app)
                val financeRepo = FinanceRepository(db)
                val cloudSync = CloudTenantSyncRepository(app, db)
                WaterAppViewModel(
                  appContext = app,
                  db = db,
                  vault = vault,
                  authRepo = AuthAndInvitationRepository(db, vault),
                  tenantRepo = TenantRepository(db),
                  wellRepo = WellRepository(db),
                  wellConfigRepo = WellConfigAndOperationsRepository(db),
                  userRepo = UserRepository(db),
                  voucherRepo = VoucherRepository(db),
                  financeRepo = financeRepo,
                  opsSupportRepo = OperationsSupportAndReportsRepository(db, financeRepo),
                  auditRepo = AuditRepository(db),
                  backupManager = BackupRestoreManager(app, db),
                  syncManager = ConnectivityAndSyncManager(app, db, cloudSync),
                  cloudSyncRepo = cloudSync,
                )
              }
            }
        )

      val workspace by appViewModel.workspaceState.collectAsStateWithLifecycle()
      val authStage by appViewModel.authStage.collectAsStateWithLifecycle()
      val currentSection by appViewModel.currentSection.collectAsStateWithLifecycle()
      val selectedVoucherId by appViewModel.selectedVoucherId.collectAsStateWithLifecycle()
      val selectedWellPricingId by appViewModel.selectedWellForPricingId.collectAsStateWithLifecycle()
      val isBusy by appViewModel.isBusy.collectAsStateWithLifecycle()
      val feedback by appViewModel.feedback.collectAsStateWithLifecycle()
      val biometricPhone by appViewModel.biometricReadyUserPhone.collectAsStateWithLifecycle()
      val pendingDevicePhone by appViewModel.pendingDeviceOtpPhone.collectAsStateWithLifecycle()
      val otpResult by appViewModel.lastOtpResult.collectAsStateWithLifecycle()
      val reportState by appViewModel.reportState.collectAsStateWithLifecycle()
      val devDiagnostics by appViewModel.devDiagnostics.collectAsStateWithLifecycle()
      val connectivity by appViewModel.connectivityStatus.collectAsStateWithLifecycle()
      val bondedPrinters by appViewModel.bondedPrinters.collectAsStateWithLifecycle()

      val darkTheme = workspace?.settings?.darkThemeEnabled ?: true
      val fontScaleMultiplier = workspace?.settings?.fontScaleMultiplier ?: 1.0f
      val snackbarHostState = remember { SnackbarHostState() }
      val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
      val scope = rememberCoroutineScope()

      var pendingAttachmentTarget by remember { mutableStateOf("General" to "tenant") }

      val photoPickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
          if (uri != null) {
            appViewModel.attachImageUri(pendingAttachmentTarget.first, pendingAttachmentTarget.second, uri)
          }
        }

      val launchPhotoPickerFor: (String, String) -> Unit = { ownerType, ownerId ->
        pendingAttachmentTarget = ownerType to ownerId
        photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
      }

      val backupZipPickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
          if (uri != null) {
            appViewModel.restoreExternalBackupUri(uri)
          }
        }

      val btPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
          if (granted) {
            appViewModel.loadBondedPrinters()
          }
        }

      LaunchedEffect(feedback) {
        feedback?.let { msg ->
          snackbarHostState.showSnackbar(msg)
          appViewModel.clearFeedback()
        }
      }

      WaterSystemTheme(darkTheme = darkTheme, fontScaleMultiplier = fontScaleMultiplier) {
        val activeWorkspace = workspace
        if (activeWorkspace == null) {
          Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
            AuthFlowHost(
              viewModel = appViewModel,
              stage = authStage,
              isBusy = isBusy,
              biometricPhone = biometricPhone,
              pendingDevicePhone = pendingDevicePhone,
              otpResult = otpResult,
              modifier = Modifier.padding(padding),
            )
          }
        } else {
          // Back navigation: close drawer, exit voucher detail, or return to Dashboard before system exit
          BackHandler(
            enabled = drawerState.isOpen || selectedVoucherId != null || currentSection != DrawerSection.DASHBOARD
          ) {
            when {
              drawerState.isOpen -> scope.launch { drawerState.close() }
              selectedVoucherId != null -> appViewModel.selectVoucherDetail(null)
              currentSection != DrawerSection.DASHBOARD -> appViewModel.selectDrawerSection(DrawerSection.DASHBOARD)
            }
          }

          ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = false,
            drawerContent = {
              DrawerContentSheet(
                data = activeWorkspace,
                currentSection = currentSection,
                onSelectSection = { section ->
                  scope.launch { drawerState.close() }
                  appViewModel.selectDrawerSection(section)
                },
                onLogout = {
                  scope.launch { drawerState.close() }
                  appViewModel.logout()
                },
              )
            },
          ) {
            Scaffold(
              snackbarHost = { SnackbarHost(snackbarHostState) },
              topBar = {
                TopAppBar(
                  title = {
                    Text(
                      text = currentSection.titleArabic,
                      color = BrightGold,
                      style = MaterialTheme.typography.titleMedium,
                    )
                  },
                  navigationIcon = {
                    IconButton(
                      onClick = { scope.launch { drawerState.open() } },
                      modifier = Modifier.testTag("open_drawer_button"),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "فتح القائمة الجانبية",
                        tint = BrightGold,
                      )
                    }
                  },
                  colors =
                    TopAppBarDefaults.topAppBarColors(
                      containerColor = MaterialTheme.colorScheme.surface,
                    ),
                )
              },
            ) { innerPadding ->
              Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                when (currentSection) {
                  DrawerSection.DASHBOARD ->
                    RoleDashboardScreen(
                      data = activeWorkspace,
                      onNavigate = appViewModel::selectDrawerSection,
                      onSelectVoucher = appViewModel::selectVoucherDetail,
                    )
                  DrawerSection.TENANTS ->
                    TenantsManagementScreen(
                      data = activeWorkspace,
                      viewModel = appViewModel,
                      isBusy = isBusy,
                    )
                  DrawerSection.WELLS ->
                    WellsConfigAndPricingScreen(
                      data = activeWorkspace,
                      viewModel = appViewModel,
                      selectedPricingWellId = selectedWellPricingId,
                      isBusy = isBusy,
                    )
                  DrawerSection.BENEFICIARIES ->
                    BeneficiariesScreen(
                      data = activeWorkspace,
                      viewModel = appViewModel,
                      isBusy = isBusy,
                    )
                  DrawerSection.OPERATIONS ->
                    OperationsAndPumpingScreen(
                      data = activeWorkspace,
                      viewModel = appViewModel,
                      isBusy = isBusy,
                      onOpenVouchers = { appViewModel.selectDrawerSection(DrawerSection.VOUCHERS) },
                    )
                  DrawerSection.VOUCHERS ->
                    VouchersWorkspaceScreen(
                      data = activeWorkspace,
                      viewModel = appViewModel,
                      selectedVoucherId = selectedVoucherId,
                      bondedPrinters = bondedPrinters,
                      onRequestBluetoothPermissionAndLoad = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                          !VoucherPdfAndPrinterManager.hasBluetoothConnectPermission(this@MainActivity)
                        ) {
                          btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        } else {
                          appViewModel.loadBondedPrinters()
                        }
                      },
                      onPickAttachmentFor = launchPhotoPickerFor,
                      isBusy = isBusy,
                    )
                  DrawerSection.PAYMENTS ->
                    PaymentsCollectionScreen(
                      data = activeWorkspace,
                      viewModel = appViewModel,
                      isBusy = isBusy,
                    )
                  DrawerSection.FINANCE ->
                    CashboxesAndAccountsScreen(
                      data = activeWorkspace,
                      viewModel = appViewModel,
                      isBusy = isBusy,
                    )
                  DrawerSection.EXPENSES ->
                    ExpensesAndFuelScreen(
                      data = activeWorkspace,
                      viewModel = appViewModel,
                      onPickAttachmentFor = launchPhotoPickerFor,
                      isBusy = isBusy,
                    )
                  DrawerSection.INVENTORY_MAINTENANCE ->
                    InventoryAndMaintenanceScreen(
                      data = activeWorkspace,
                      viewModel = appViewModel,
                      onPickAttachmentFor = launchPhotoPickerFor,
                      isBusy = isBusy,
                    )
                  DrawerSection.STAFF_TASKS ->
                    StaffAndTasksScreen(
                      data = activeWorkspace,
                      viewModel = appViewModel,
                      isBusy = isBusy,
                    )
                  DrawerSection.REPORTS ->
                    ReportsAndAuditScreen(
                      data = activeWorkspace,
                      report = reportState,
                      viewModel = appViewModel,
                    )
                  DrawerSection.SETTINGS ->
                    GeneralSettingsBackupAndSyncScreen(
                      data = activeWorkspace,
                      connectivity = connectivity,
                      otpResult = otpResult,
                      viewModel = appViewModel,
                      onPickAttachmentImage = {
                        launchPhotoPickerFor("General", activeWorkspace.activeTenant?.id ?: "tenant")
                      },
                      onPickBackupZipToRestore = {
                        backupZipPickerLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                      },
                      isBusy = isBusy,
                    )
                  DrawerSection.DEVELOPER_CENTER ->
                    DeveloperCenterScreen(
                      diagnostics = devDiagnostics,
                      data = activeWorkspace,
                      viewModel = appViewModel,
                    )
                }
              }
            }
          }
        }
      }
    }
  }
}
