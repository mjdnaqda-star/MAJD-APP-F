package com.example.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.SyncStateEntity
import com.example.data.remote.CloudTenantSyncRepository
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationGuard
import kotlinx.coroutines.flow.Flow

data class ConnectivityCheckResult(
  val hasNetworkInterface: Boolean,
  val hasValidatedInternet: Boolean,
  val statusLabelArabic: String,
)

class ConnectivityAndSyncManager(
  private val context: Context,
  private val db: WaterSystemDatabase,
  private val cloudSyncRepository: CloudTenantSyncRepository,
) {
  private val supportDao = db.supportAndSystemDao()
  private val outboxDao = db.syncOutboxDao()

  fun observeSyncState(actor: ActorContext, tenantId: String): Flow<SyncStateEntity?> {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    return supportDao.observeSyncState(tenantId)
  }

  fun observePendingOutboxCount(actor: ActorContext, tenantId: String): Flow<Int> {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    return outboxDao.observePendingCountByTenant(tenantId)
  }

  fun checkRealConnectivity(): ConnectivityCheckResult {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
      ?: return ConnectivityCheckResult(false, false, "غير متصل — تعذر الوصول لخدمة الشبكة")
    val network = cm.activeNetwork
      ?: return ConnectivityCheckResult(false, false, "غير متصل — يعمل التطبيق حاليًا محليًا")
    val caps = cm.getNetworkCapabilities(network)
      ?: return ConnectivityCheckResult(false, false, "غير متصل بالإنترنت")
    val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    val label =
      when {
        hasInternet && validated -> "متصل بالإنترنت (جاهز للمزامنة)"
        hasInternet -> "متصل بالشبكة (جاري التحقق من الوصول للإنترنت)"
        else -> "غير متصل"
      }
    return ConnectivityCheckResult(hasInternet, validated, label)
  }

  suspend fun runTenantSync(actor: ActorContext, tenantId: String): Result<Int> {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    val conn = checkRealConnectivity()
    val now = System.currentTimeMillis()
    val pendingBefore = outboxDao.getPendingOutboxByTenant(tenantId).size

    if (!conn.hasNetworkInterface) {
      supportDao.upsertSyncState(
        SyncStateEntity(
          tenantId = tenantId,
          lastSyncAt = now,
          lastSuccessfulSyncAt = supportDao.observeSyncState(tenantId).let { null },
          pendingCount = pendingBefore,
          failedCount = 0,
          lastErrorMessage = "لا يوجد اتصال بالشبكة؛ تبقى التعديلات محفوظة في صف المزامنة المحلي.",
          isOnlineVerified = false,
        )
      )
      return Result.failure(IllegalStateException("لا يوجد اتصال بالشبكة حاليًا."))
    }

    val syncResult = cloudSyncRepository.syncPendingOutboxForTenant(tenantId)
    val pendingAfter = outboxDao.getPendingOutboxByTenant(tenantId).size
    if (syncResult.isSuccess) {
      supportDao.upsertSyncState(
        SyncStateEntity(
          tenantId = tenantId,
          lastSyncAt = now,
          lastSuccessfulSyncAt = now,
          pendingCount = pendingAfter,
          failedCount = 0,
          lastErrorMessage = null,
          isOnlineVerified = true,
        )
      )
    } else {
      val msg = syncResult.exceptionOrNull()?.localizedMessage ?: "تعذر إتمام المزامنة السحابية."
      supportDao.upsertSyncState(
        SyncStateEntity(
          tenantId = tenantId,
          lastSyncAt = now,
          lastSuccessfulSyncAt = null,
          pendingCount = pendingAfter,
          failedCount = pendingAfter,
          lastErrorMessage = msg,
          isOnlineVerified = conn.hasValidatedInternet,
        )
      )
    }
    return syncResult
  }
}
