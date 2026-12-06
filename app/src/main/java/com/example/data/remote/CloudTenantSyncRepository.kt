package com.example.data.remote

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.BeneficiaryEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.PaymentEntity
import com.example.data.local.entity.TenantEntity
import com.example.data.local.entity.VoucherEntity
import com.example.data.local.entity.WellEntity
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

@Keep
@IgnoreExtraProperties
data class CloudTenantDoc(
  @DocumentId val id: String = "",
  val code: String = "",
  val name: String = "",
  val ownerName: String = "",
  val managerUid: String = "",
  val memberUids: List<String> = emptyList(),
  val defaultCurrency: String = "YER",
  val status: String = "ACTIVE",
  val createdBy: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

class CloudTenantSyncRepository(
  private val dbProvider: () -> FirebaseFirestore,
  private val localDb: WaterSystemDatabase,
  private val authProvider: () -> FirebaseAuth = { Firebase.auth },
) {
  constructor(context: Context, localDb: WaterSystemDatabase) : this(
    dbProvider = {
      FirebaseFirestore.getInstance(
        context.applicationContext.getString(R.string.firestore_database_id)
      )
    },
    localDb = localDb,
  )

  private val db: FirebaseFirestore
    get() = dbProvider()

  private val auth: FirebaseAuth
    get() = authProvider()

  private fun requireUserId(): String {
    return runCatching { auth.currentUser?.uid }.getOrNull()
      ?: throw IllegalStateException("يجب تسجيل الدخول عبر Google قبل المزامنة السحابية.")
  }

  fun observeCloudTenants(): Flow<List<CloudTenantDoc>> = flow {
    val uid = requireUserId()
    val path = "tenants"
    emitAll(
      db.collection(path)
        .whereArrayContains("memberUids", uid)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            CloudTenantDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  suspend fun syncPendingOutboxForTenant(tenantId: String): Result<Int> {
    val path = "tenants/$tenantId"
    return try {
      val uid = requireUserId()
      val tenant =
        localDb.tenantDao().getTenantById(tenantId)
          ?: return Result.failure(IllegalArgumentException("المؤسسة غير موجودة محليًا."))
      val pending = localDb.syncOutboxDao().getPendingOutboxByTenant(tenantId)
      if (pending.isEmpty()) return Result.success(0)

      upsertTenantDoc(tenant, uid)
      localDb.wellDao().getWellsByTenant(tenantId).forEach { upsertWellDoc(it, uid) }
      localDb.beneficiaryDao().observeBeneficiariesByTenant(tenantId).first().forEach { upsertBeneficiaryDoc(it, uid) }
      localDb.voucherDao().observeVouchersByTenant(tenantId).first().forEach { upsertVoucherDoc(it, uid) }
      localDb.financeDao().observePaymentsByTenant(tenantId).first().forEach { insertPaymentDocIfMissing(it, uid) }
      localDb.financeDao().observeExpensesByTenant(tenantId).first().forEach { insertExpenseDocIfMissing(it, uid) }

      val now = System.currentTimeMillis()
      for (item in pending) {
        localDb.syncOutboxDao().updateOutboxStatus(
          id = item.id,
          tenantId = tenantId,
          status = "SYNCED",
          retryCount = item.retryCount,
          lastError = null,
          updatedAt = now,
        )
      }
      Result.success(pending.size)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  private suspend fun upsertTenantDoc(tenant: TenantEntity, authUid: String) {
    val docRef = db.collection("tenants").document(tenant.id)
    val existing = docRef.get().await()
    if (!existing.exists()) {
      docRef.set(
        mapOf(
          "code" to tenant.code,
          "name" to tenant.name,
          "ownerName" to tenant.ownerName,
          "managerUid" to authUid,
          "memberUids" to listOf(authUid),
          "defaultCurrency" to tenant.defaultCurrency,
          "status" to tenant.status,
          "createdBy" to authUid,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    } else {
      docRef.update(
        mapOf(
          "name" to tenant.name,
          "ownerName" to tenant.ownerName,
          "defaultCurrency" to tenant.defaultCurrency,
          "status" to tenant.status,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    }
  }

  private suspend fun upsertWellDoc(well: WellEntity, authUid: String) {
    val docRef = db.collection("tenants").document(well.tenantId).collection("wells").document(well.id)
    val existing = docRef.get().await()
    if (!existing.exists()) {
      docRef.set(
        mapOf(
          "tenantId" to well.tenantId,
          "managerUid" to authUid,
          "memberUids" to listOf(authUid),
          "code" to well.code,
          "name" to well.name,
          "operatingSystemType" to well.operatingSystemType,
          "calculationMethod" to well.calculationMethod,
          "status" to well.status,
          "createdBy" to authUid,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    } else {
      docRef.update(
        mapOf(
          "name" to well.name,
          "operatingSystemType" to well.operatingSystemType,
          "calculationMethod" to well.calculationMethod,
          "status" to well.status,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    }
  }

  private suspend fun upsertBeneficiaryDoc(ben: BeneficiaryEntity, authUid: String) {
    val docRef = db.collection("tenants").document(ben.tenantId).collection("beneficiaries").document(ben.id)
    val existing = docRef.get().await()
    if (!existing.exists()) {
      docRef.set(
        mapOf(
          "tenantId" to ben.tenantId,
          "managerUid" to authUid,
          "memberUids" to listOf(authUid),
          "code" to ben.code,
          "fullName" to ben.fullName,
          "phone" to ben.phone,
          "status" to ben.status,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    } else {
      docRef.update(
        mapOf(
          "fullName" to ben.fullName,
          "phone" to ben.phone,
          "status" to ben.status,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    }
  }

  private suspend fun upsertVoucherDoc(v: VoucherEntity, authUid: String) {
    val docRef = db.collection("tenants").document(v.tenantId).collection("vouchers").document(v.id)
    val existing = docRef.get().await()
    if (!existing.exists()) {
      docRef.set(
        mapOf(
          "tenantId" to v.tenantId,
          "managerUid" to authUid,
          "memberUids" to listOf(authUid),
          "voucherNumber" to v.voucherNumber,
          "wellId" to v.wellId,
          "beneficiaryId" to v.beneficiaryId,
          "status" to v.status,
          "currency" to v.currency,
          "total" to v.total,
          "paidAmount" to v.paidAmount,
          "remainingAmount" to v.remainingAmount,
          "createdBy" to authUid,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    } else {
      docRef.update(
        mapOf(
          "status" to v.status,
          "total" to v.total,
          "paidAmount" to v.paidAmount,
          "remainingAmount" to v.remainingAmount,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    }
  }

  private suspend fun insertPaymentDocIfMissing(p: PaymentEntity, authUid: String) {
    if (p.amount <= 0.0) return
    val docRef = db.collection("tenants").document(p.tenantId).collection("payments").document(p.id)
    if (!docRef.get().await().exists()) {
      docRef.set(
        mapOf(
          "tenantId" to p.tenantId,
          "managerUid" to authUid,
          "memberUids" to listOf(authUid),
          "voucherId" to p.voucherId,
          "amount" to p.amount,
          "currency" to p.currency,
          "createdBy" to authUid,
          "createdAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    }
  }

  private suspend fun insertExpenseDocIfMissing(e: ExpenseEntity, authUid: String) {
    if (e.amount <= 0.0) return
    val docRef = db.collection("tenants").document(e.tenantId).collection("expenses").document(e.id)
    if (!docRef.get().await().exists()) {
      docRef.set(
        mapOf(
          "tenantId" to e.tenantId,
          "managerUid" to authUid,
          "memberUids" to listOf(authUid),
          "expenseType" to e.expenseType,
          "amount" to e.amount,
          "currency" to e.currency,
          "description" to e.description,
          "createdBy" to authUid,
          "createdAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    }
  }
}
