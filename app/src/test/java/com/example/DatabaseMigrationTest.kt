package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DatabaseMigrations
import com.example.data.local.WaterSystemDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseMigrationTest {

  @Test
  fun `migration 1 to 2 preserves existing v1 tenant user and well records without destructive fallback`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_test_${System.nanoTime()}.db"

    // 1. Create authentic v1 SQLite database and insert v1 records
    val config =
      SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(dbName)
        .callback(
          object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
              db.execSQL(
                """
                CREATE TABLE `tenants` (
                  `id` TEXT NOT NULL, `code` TEXT NOT NULL, `name` TEXT NOT NULL,
                  `ownerName` TEXT NOT NULL, `managerUid` TEXT NOT NULL, `phone` TEXT NOT NULL,
                  `email` TEXT, `address` TEXT NOT NULL, `activityDescription` TEXT NOT NULL,
                  `defaultCurrency` TEXT NOT NULL, `status` TEXT NOT NULL, `subscriptionPlan` TEXT NOT NULL,
                  `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `createdBy` TEXT NOT NULL,
                  `updatedBy` TEXT NOT NULL, PRIMARY KEY(`id`)
                )
                """.trimIndent()
              )
              db.execSQL("CREATE UNIQUE INDEX `index_tenants_code` ON `tenants` (`code`)")
              db.execSQL(
                """
                CREATE TABLE `users` (
                  `uid` TEXT NOT NULL, `tenantId` TEXT NOT NULL, `fullName` TEXT NOT NULL,
                  `phone` TEXT NOT NULL, `role` TEXT NOT NULL, `assignedWellIdsCsv` TEXT NOT NULL,
                  `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL,
                  `createdBy` TEXT NOT NULL, `updatedBy` TEXT NOT NULL, PRIMARY KEY(`uid`),
                  FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
                """.trimIndent()
              )
              db.execSQL("CREATE INDEX `index_users_tenantId` ON `users` (`tenantId`)")
              db.execSQL("CREATE UNIQUE INDEX `index_users_phone` ON `users` (`phone`)")
              db.execSQL(
                """
                CREATE TABLE `wells` (
                  `id` TEXT NOT NULL, `tenantId` TEXT NOT NULL, `managerUid` TEXT NOT NULL,
                  `code` TEXT NOT NULL, `name` TEXT NOT NULL, `location` TEXT NOT NULL,
                  `supervisorName` TEXT NOT NULL, `supervisorPhone` TEXT NOT NULL,
                  `operatingSystemType` TEXT NOT NULL, `calculationMethod` TEXT NOT NULL,
                  `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL,
                  `createdBy` TEXT NOT NULL, `updatedBy` TEXT NOT NULL, PRIMARY KEY(`id`),
                  FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
                """.trimIndent()
              )
              db.execSQL("CREATE INDEX `index_wells_tenantId` ON `wells` (`tenantId`)")
              db.execSQL("CREATE UNIQUE INDEX `index_wells_tenantId_code` ON `wells` (`tenantId`, `code`)")
              db.execSQL(
                """
                CREATE TABLE `audit_logs` (
                  `id` TEXT NOT NULL, `tenantId` TEXT NOT NULL, `wellId` TEXT,
                  `userUid` TEXT NOT NULL, `actorRole` TEXT NOT NULL, `actionType` TEXT NOT NULL,
                  `entityType` TEXT NOT NULL, `entityId` TEXT NOT NULL, `previousValuesJson` TEXT,
                  `newValuesJson` TEXT NOT NULL, `reason` TEXT NOT NULL, `source` TEXT NOT NULL,
                  `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`),
                  FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
                """.trimIndent()
              )
              db.execSQL("CREATE INDEX `index_audit_logs_tenantId_createdAt` ON `audit_logs` (`tenantId`, `createdAt`)")
              db.execSQL(
                """
                CREATE TABLE `sync_outbox` (
                  `id` TEXT NOT NULL, `tenantId` TEXT NOT NULL, `wellId` TEXT,
                  `userUid` TEXT NOT NULL, `entityType` TEXT NOT NULL, `entityId` TEXT NOT NULL,
                  `operation` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, `idempotencyKey` TEXT NOT NULL,
                  `status` TEXT NOT NULL, `retryCount` INTEGER NOT NULL, `lastError` TEXT,
                  `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`),
                  FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
                """.trimIndent()
              )
              db.execSQL("CREATE INDEX `index_sync_outbox_tenantId_status` ON `sync_outbox` (`tenantId`, `status`)")
              db.execSQL("CREATE UNIQUE INDEX `index_sync_outbox_idempotencyKey` ON `sync_outbox` (`idempotencyKey`)")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
          }
        )
        .build()

    val helper = FrameworkSQLiteOpenHelperFactory().create(config)
    val v1Db = helper.writableDatabase
    v1Db.execSQL(
      "INSERT INTO tenants VALUES ('t1','T-1','مؤسسة الترحيل','علي','u1','770001111',NULL,'صنعاء','','YER','ACTIVE','STANDARD',1000,1000,'dev','dev')"
    )
    v1Db.execSQL(
      "INSERT INTO users VALUES ('u1','t1','علي المدير','770001111','MANAGER','','ACTIVE',1000,1000,'dev','dev')"
    )
    v1Db.execSQL(
      "INSERT INTO wells VALUES ('w1','t1','u1','W-1','بئر الترحيل','الوادي','سالم','771','SOLAR','TIME','ACTIVE',1000,1000,'u1','u1')"
    )
    v1Db.close()

    // 2. Open Room v2 using explicit MIGRATION_1_2 (Room validates full v2 schema)
    val migratedDb =
      Room.databaseBuilder(context, WaterSystemDatabase::class.java, dbName)
        .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
        .allowMainThreadQueries()
        .build()

    val tenant = migratedDb.tenantDao().getTenantById("t1")
    val user = migratedDb.userDao().getUserByUidAndTenant("u1", "t1")
    val wells = migratedDb.wellDao().getWellsByTenant("t1")
    val emptyCashboxes = migratedDb.financeDao().observeCashboxesByTenant("t1").first()

    assertNotNull(tenant)
    assertEquals("مؤسسة الترحيل", tenant?.name)
    assertNotNull(user)
    assertEquals("", user?.passwordHash)
    assertEquals(1, wells.size)
    assertEquals("YER", wells.first().defaultCurrency)
    assertEquals(0, emptyCashboxes.size)

    migratedDb.close()
    context.deleteDatabase(dbName)
  }
}
