package com.example.backup

import android.content.Context
import androidx.room.withTransaction
import com.example.data.local.WaterSystemDatabase
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.BackupMetadataEntity
import com.example.data.local.entity.BeneficiaryEntity
import com.example.data.local.entity.CashboxEntity
import com.example.data.local.entity.WellEntity
import com.example.domain.model.DomainModule
import com.example.domain.model.PermissionAction
import com.example.domain.security.ActorContext
import com.example.domain.security.TenantIsolationException
import com.example.domain.security.TenantIsolationGuard
import com.example.security.PasswordHasher
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

data class RestoreSummary(
  val tenantId: String,
  val wellsRestored: Int,
  val beneficiariesRestored: Int,
  val cashboxesRestored: Int,
  val verifiedChecksumSha256: String,
)

class BackupRestoreManager(
  private val context: Context,
  private val db: WaterSystemDatabase,
) {
  private val supportDao = db.supportAndSystemDao()
  private val tenantDao = db.tenantDao()
  private val wellDao = db.wellDao()
  private val beneficiaryDao = db.beneficiaryDao()
  private val voucherDao = db.voucherDao()
  private val financeDao = db.financeDao()
  private val opDao = db.operationAndDeliveryDao()
  private val userDao = db.userDao()
  private val auditDao = db.auditLogDao()

  fun observeBackups(actor: ActorContext, tenantId: String): Flow<List<BackupMetadataEntity>> {
    TenantIsolationGuard.requireTenantAccess(actor, tenantId)
    return supportDao.observeBackupsByTenant(tenantId)
  }

  suspend fun createTenantBackupZip(
    actor: ActorContext,
    tenantId: String,
  ): BackupMetadataEntity {
    TenantIsolationGuard.requirePermission(actor, DomainModule.REPORTS, PermissionAction.VIEW, tenantId)
    val tenant =
      tenantDao.getTenantById(tenantId)
        ?: throw IllegalArgumentException("المؤسسة غير موجودة.")

    val users = userDao.observeUsersByTenant(tenantId).first()
    val wells = wellDao.observeWellsByTenant(tenantId).first()
    val beneficiaries = beneficiaryDao.observeBeneficiariesByTenant(tenantId).first()
    val vouchers = voucherDao.observeVouchersByTenant(tenantId).first()
    val cashboxes = financeDao.observeCashboxesByTenant(tenantId).first()
    val payments = financeDao.observePaymentsByTenant(tenantId).first()
    val expenses = financeDao.observeExpensesByTenant(tenantId).first()
    val operations = opDao.observeOperationsByTenant(tenantId).first()
    val deliveries = opDao.observeDeliveriesByTenant(tenantId).first()
    val attachments = supportDao.observeAttachmentsByTenant(tenantId).first()
    val audits = auditDao.getAuditLogsByTenant(tenantId)

    val backupJson =
      JSONObject().apply {
        put("schemaVersion", WaterSystemDatabase.DB_VERSION)
        put("tenantId", tenant.id)
        put("tenantCode", tenant.code)
        put("tenantName", tenant.name)
        put("exportedAt", System.currentTimeMillis())
        put(
          "wells",
          JSONArray().apply {
            wells.forEach { w ->
              put(
                JSONObject()
                  .put("id", w.id)
                  .put("tenantId", w.tenantId)
                  .put("managerUid", w.managerUid)
                  .put("code", w.code)
                  .put("name", w.name)
                  .put("location", w.location)
                  .put("supervisorName", w.supervisorName)
                  .put("supervisorPhone", w.supervisorPhone)
                  .put("operatingSystemType", w.operatingSystemType)
                  .put("calculationMethod", w.calculationMethod)
                  .put("defaultCurrency", w.defaultCurrency)
                  .put("status", w.status)
                  .put("createdAt", w.createdAt)
                  .put("updatedAt", w.updatedAt)
                  .put("createdBy", w.createdBy)
                  .put("updatedBy", w.updatedBy)
              )
            }
          }
        )
        put(
          "beneficiaries",
          JSONArray().apply {
            beneficiaries.forEach { b ->
              put(
                JSONObject()
                  .put("id", b.id)
                  .put("tenantId", b.tenantId)
                  .put("wellId", b.wellId ?: JSONObject.NULL)
                  .put("code", b.code)
                  .put("fullName", b.fullName)
                  .put("phone", b.phone)
                  .put("address", b.address)
                  .put("notes", b.notes)
                  .put("status", b.status)
                  .put("createdAt", b.createdAt)
                  .put("updatedAt", b.updatedAt)
                  .put("createdBy", b.createdBy)
                  .put("updatedBy", b.updatedBy)
              )
            }
          }
        )
        put(
          "cashboxes",
          JSONArray().apply {
            cashboxes.forEach { c ->
              put(
                JSONObject()
                  .put("id", c.id)
                  .put("tenantId", c.tenantId)
                  .put("code", c.code)
                  .put("name", c.name)
                  .put("currency", c.currency)
                  .put("balance", c.balance)
                  .put("custodianUid", c.custodianUid)
                  .put("status", c.status)
                  .put("createdAt", c.createdAt)
                  .put("updatedAt", c.updatedAt)
                  .put("createdBy", c.createdBy)
              )
            }
          }
        )
        put("counts", JSONObject()
          .put("users", users.size)
          .put("wells", wells.size)
          .put("beneficiaries", beneficiaries.size)
          .put("vouchers", vouchers.size)
          .put("payments", payments.size)
          .put("expenses", expenses.size)
          .put("operations", operations.size)
          .put("deliveries", deliveries.size)
          .put("audits", audits.size))
      }

    val backupBytes = backupJson.toString(2).toByteArray(Charsets.UTF_8)
    val sha256 = PasswordHasher.sha256Hex(backupJson.toString(2))

    val manifestJson =
      JSONObject()
        .put("schemaVersion", WaterSystemDatabase.DB_VERSION)
        .put("tenantId", tenant.id)
        .put("checksumSha256", sha256)
        .put("createdAt", System.currentTimeMillis())
        .put("createdBy", actor.userUid)
        .toString(2)
        .toByteArray(Charsets.UTF_8)

    val backupsDir = File(context.filesDir, "backups").apply { mkdirs() }
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val fileName = "water_backup_${tenant.code}_$stamp.zip"
    val outFile = File(backupsDir, fileName)

    var includedAttachments = 0
    ZipOutputStream(FileOutputStream(outFile)).use { zos ->
      zos.putNextEntry(ZipEntry("manifest.json"))
      zos.write(manifestJson)
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("backup.json"))
      zos.write(backupBytes)
      zos.closeEntry()

      attachments.forEach { att ->
        val f = File(att.localUri)
        if (f.exists() && f.isFile) {
          zos.putNextEntry(ZipEntry("attachments/${att.id}_${att.fileName}"))
          f.inputStream().use { it.copyTo(zos) }
          zos.closeEntry()
          includedAttachments++
        }
      }
    }

    val now = System.currentTimeMillis()
    val meta =
      BackupMetadataEntity(
        id = UUID.randomUUID().toString(),
        tenantId = tenantId,
        createdBy = actor.userUid,
        fileName = fileName,
        filePath = outFile.absolutePath,
        sizeBytes = outFile.length(),
        attachmentCount = includedAttachments,
        checksumSha256 = sha256,
        storageLocation = "LOCAL",
        isVerified = true,
        createdAt = now,
      )
    db.withTransaction {
      supportDao.insertBackupMetadata(meta)
      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = null,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "CREATE_LOCAL_BACKUP",
          entityType = "BackupMetadata",
          entityId = meta.id,
          previousValuesJson = null,
          newValuesJson = JSONObject().put("fileName", fileName).put("sha256", sha256).toString(),
          reason = "إنشاء نسخة احتياطية محلية مضغوطة وموثقة بالتحقق",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }
    return meta
  }

  suspend fun restoreTenantBackupZip(
    actor: ActorContext,
    tenantId: String,
    zipFile: File,
  ): RestoreSummary {
    TenantIsolationGuard.requirePermission(actor, DomainModule.TENANTS, PermissionAction.EDIT, tenantId)
    if (!zipFile.exists()) {
      throw IllegalArgumentException("ملف النسخة الاحتياطية غير موجود.")
    }

    var manifestStr: String? = null
    var backupStr: String? = null
    ZipFile(zipFile).use { zip ->
      zip.getEntry("manifest.json")?.let { e ->
        manifestStr = zip.getInputStream(e).bufferedReader(Charsets.UTF_8).readText()
      }
      zip.getEntry("backup.json")?.let { e ->
        backupStr = zip.getInputStream(e).bufferedReader(Charsets.UTF_8).readText()
      }
    }

    val manifest = JSONObject(manifestStr ?: throw IllegalArgumentException("أرشيف النسخة لا يحتوي manifest.json."))
    val backupText = backupStr ?: throw IllegalArgumentException("أرشيف النسخة لا يحتوي backup.json.")
    val expectedSha = manifest.optString("checksumSha256", "")
    val actualSha = PasswordHasher.sha256Hex(backupText)
    if (expectedSha.isBlank() || expectedSha != actualSha) {
      throw IllegalStateException("فشل التحقق من سلامة ملف النسخة الاحتياطية (تطابق SHA-256 غير صحيح).")
    }

    val backupTenantId = manifest.optString("tenantId", "")
    if (backupTenantId != tenantId && !actor.isDeveloper) {
      throw TenantIsolationException("لا يمكن استعادة نسخة احتياطية تخص مؤسسة أخرى ($backupTenantId).")
    }

    val backupObj = JSONObject(backupText)
    var wellsRestored = 0
    var beneficiariesRestored = 0
    var cashboxesRestored = 0
    val now = System.currentTimeMillis()

    db.withTransaction {
      val wellsArr = backupObj.optJSONArray("wells") ?: JSONArray()
      for (i in 0 until wellsArr.length()) {
        val w = wellsArr.getJSONObject(i)
        val wId = w.getString("id")
        if (wellDao.getWellByIdAndTenant(wId, tenantId) == null) {
          wellDao.insertWell(
            WellEntity(
              id = wId,
              tenantId = tenantId,
              managerUid = w.getString("managerUid"),
              code = w.getString("code"),
              name = w.getString("name"),
              location = w.optString("location", ""),
              supervisorName = w.optString("supervisorName", ""),
              supervisorPhone = w.optString("supervisorPhone", ""),
              operatingSystemType = w.getString("operatingSystemType"),
              calculationMethod = w.getString("calculationMethod"),
              defaultCurrency = w.optString("defaultCurrency", "YER"),
              status = w.getString("status"),
              createdAt = w.getLong("createdAt"),
              updatedAt = w.getLong("updatedAt"),
              createdBy = w.getString("createdBy"),
              updatedBy = w.getString("updatedBy"),
            )
          )
          wellsRestored++
        }
      }

      val benArr = backupObj.optJSONArray("beneficiaries") ?: JSONArray()
      for (i in 0 until benArr.length()) {
        val b = benArr.getJSONObject(i)
        val bId = b.getString("id")
        if (beneficiaryDao.getByIdAndTenant(bId, tenantId) == null) {
          beneficiaryDao.insertBeneficiary(
            BeneficiaryEntity(
              id = bId,
              tenantId = tenantId,
              wellId = if (b.isNull("wellId")) null else b.optString("wellId"),
              code = b.getString("code"),
              fullName = b.getString("fullName"),
              phone = b.getString("phone"),
              address = b.optString("address", ""),
              notes = b.optString("notes", ""),
              status = b.getString("status"),
              createdAt = b.getLong("createdAt"),
              updatedAt = b.getLong("updatedAt"),
              createdBy = b.getString("createdBy"),
              updatedBy = b.getString("updatedBy"),
            )
          )
          beneficiariesRestored++
        }
      }

      val cbxArr = backupObj.optJSONArray("cashboxes") ?: JSONArray()
      for (i in 0 until cbxArr.length()) {
        val c = cbxArr.getJSONObject(i)
        val cId = c.getString("id")
        if (financeDao.getCashboxByIdAndTenant(cId, tenantId) == null) {
          financeDao.insertCashbox(
            CashboxEntity(
              id = cId,
              tenantId = tenantId,
              code = c.getString("code"),
              name = c.getString("name"),
              currency = c.getString("currency"),
              balance = c.getDouble("balance"),
              custodianUid = c.getString("custodianUid"),
              status = c.getString("status"),
              createdAt = c.getLong("createdAt"),
              updatedAt = c.getLong("updatedAt"),
              createdBy = c.getString("createdBy"),
            )
          )
          cashboxesRestored++
        }
      }

      auditDao.insertAuditLog(
        AuditLogEntity(
          id = UUID.randomUUID().toString(),
          tenantId = tenantId,
          wellId = null,
          userUid = actor.userUid,
          actorRole = actor.role.name,
          actionType = "RESTORE_LOCAL_BACKUP",
          entityType = "BackupMetadata",
          entityId = zipFile.name,
          previousValuesJson = null,
          newValuesJson = JSONObject()
            .put("wellsRestored", wellsRestored)
            .put("beneficiariesRestored", beneficiariesRestored)
            .put("cashboxesRestored", cashboxesRestored)
            .toString(),
          reason = "استعادة بيانات مؤسسة من نسخة احتياطية موثقة",
          source = "LOCAL",
          createdAt = now,
        )
      )
    }

    return RestoreSummary(
      tenantId = tenantId,
      wellsRestored = wellsRestored,
      beneficiariesRestored = beneficiariesRestored,
      cashboxesRestored = cashboxesRestored,
      verifiedChecksumSha256 = actualSha,
    )
  }
}
