package com.example.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object DatabaseMigrations {
  val MIGRATION_1_2: Migration =
    object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_tenants_managerUid` ON `tenants` (`managerUid`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_tenants_status` ON `tenants` (`status`)")

        db.execSQL("ALTER TABLE `users` ADD COLUMN `passwordHash` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `users` ADD COLUMN `passwordSalt` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `users` ADD COLUMN `permissionsCsv` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `users` ADD COLUMN `isBiometricEnabled` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_users_tenantId_role` ON `users` (`tenantId`, `role`)")

        db.execSQL("ALTER TABLE `wells` ADD COLUMN `defaultCurrency` TEXT NOT NULL DEFAULT 'YER'")
        db.execSQL("ALTER TABLE `wells` ADD COLUMN `operatingSystemOptionId` TEXT")
        db.execSQL("ALTER TABLE `wells` ADD COLUMN `calculationMethodOptionId` TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_wells_managerUid` ON `wells` (`managerUid`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `audit_logs_v2` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT,
            `userUid` TEXT NOT NULL,
            `actorRole` TEXT NOT NULL,
            `actionType` TEXT NOT NULL,
            `entityType` TEXT NOT NULL,
            `entityId` TEXT NOT NULL,
            `previousValuesJson` TEXT,
            `newValuesJson` TEXT,
            `reason` TEXT NOT NULL,
            `source` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          INSERT INTO `audit_logs_v2` (
            `id`, `tenantId`, `wellId`, `userUid`, `actorRole`, `actionType`,
            `entityType`, `entityId`, `previousValuesJson`, `newValuesJson`,
            `reason`, `source`, `createdAt`
          )
          SELECT
            `id`, `tenantId`, `wellId`, `userUid`, `actorRole`, `actionType`,
            `entityType`, `entityId`, `previousValuesJson`, `newValuesJson`,
            `reason`, `source`, `createdAt`
          FROM `audit_logs`
          """.trimIndent()
        )
        db.execSQL("DROP TABLE `audit_logs`")
        db.execSQL("ALTER TABLE `audit_logs_v2` RENAME TO `audit_logs`")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_audit_logs_tenantId_createdAt` ON `audit_logs` (`tenantId`, `createdAt`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_audit_logs_wellId` ON `audit_logs` (`wellId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_audit_logs_userUid` ON `audit_logs` (`userUid`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `user_sessions` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `userUid` TEXT NOT NULL,
            `deviceId` TEXT NOT NULL,
            `tokenHash` TEXT NOT NULL,
            `isActive` INTEGER NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `expiresAt` INTEGER NOT NULL,
            `revokedAt` INTEGER,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_user_sessions_tenantId` ON `user_sessions` (`tenantId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_user_sessions_userUid` ON `user_sessions` (`userUid`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `trusted_devices` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `userUid` TEXT NOT NULL,
            `deviceFingerprint` TEXT NOT NULL,
            `deviceModel` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `lastSeenAt` INTEGER NOT NULL,
            `createdAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_trusted_devices_tenantId` ON `trusted_devices` (`tenantId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_trusted_devices_userUid_deviceFingerprint` ON `trusted_devices` (`userUid`, `deviceFingerprint`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `invitations` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `inviteCode` TEXT NOT NULL,
            `targetPhone` TEXT NOT NULL,
            `targetName` TEXT NOT NULL,
            `role` TEXT NOT NULL,
            `assignedWellIdsCsv` TEXT NOT NULL,
            `permissionsCsv` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `createdBy` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `expiresAt` INTEGER NOT NULL,
            `usedAt` INTEGER,
            `usedByUid` TEXT,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_invitations_tenantId` ON `invitations` (`tenantId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_invitations_inviteCode` ON `invitations` (`inviteCode`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_invitations_targetPhone` ON `invitations` (`targetPhone`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `lookup_options` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT,
            `category` TEXT NOT NULL,
            `name` TEXT NOT NULL,
            `code` TEXT NOT NULL,
            `conversionFactor` REAL NOT NULL,
            `defaultPrice` REAL NOT NULL,
            `isActive` INTEGER NOT NULL,
            `isSystemDefault` INTEGER NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            `createdBy` TEXT NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_lookup_options_tenantId_category` ON `lookup_options` (`tenantId`, `category`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_lookup_options_tenantId_category_name` ON `lookup_options` (`tenantId`, `category`, `name`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `well_pricings` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT NOT NULL,
            `unitOptionId` TEXT NOT NULL,
            `unitNameSnapshot` TEXT NOT NULL,
            `methodType` TEXT NOT NULL,
            `unitPrice` REAL NOT NULL,
            `currency` TEXT NOT NULL,
            `effectiveFrom` INTEGER NOT NULL,
            `isActive` INTEGER NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `createdBy` TEXT NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`wellId`) REFERENCES `wells`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_well_pricings_tenantId_wellId` ON `well_pricings` (`tenantId`, `wellId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_well_pricings_wellId_unitOptionId` ON `well_pricings` (`wellId`, `unitOptionId`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `beneficiaries` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT,
            `code` TEXT NOT NULL,
            `fullName` TEXT NOT NULL,
            `phone` TEXT NOT NULL,
            `address` TEXT NOT NULL,
            `notes` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            `createdBy` TEXT NOT NULL,
            `updatedBy` TEXT NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_beneficiaries_tenantId` ON `beneficiaries` (`tenantId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_beneficiaries_tenantId_code` ON `beneficiaries` (`tenantId`, `code`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_beneficiaries_tenantId_phone` ON `beneficiaries` (`tenantId`, `phone`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `operations` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT NOT NULL,
            `operatorUid` TEXT NOT NULL,
            `energySource` TEXT NOT NULL,
            `fuelReadingStart` REAL,
            `fuelReadingEnd` REAL,
            `notes` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `startedAt` INTEGER NOT NULL,
            `endedAt` INTEGER,
            `createdAt` INTEGER NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            `createdBy` TEXT NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`wellId`) REFERENCES `wells`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_operations_tenantId_wellId` ON `operations` (`tenantId`, `wellId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_operations_status` ON `operations` (`status`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `deliveries` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT NOT NULL,
            `operationId` TEXT,
            `beneficiaryId` TEXT NOT NULL,
            `voucherId` TEXT NOT NULL,
            `executorUid` TEXT NOT NULL,
            `deliveredAt` INTEGER NOT NULL,
            `status` TEXT NOT NULL,
            `notes` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `createdBy` TEXT NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`wellId`) REFERENCES `wells`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`beneficiaryId`) REFERENCES `beneficiaries`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_deliveries_tenantId_wellId` ON `deliveries` (`tenantId`, `wellId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_deliveries_beneficiaryId` ON `deliveries` (`beneficiaryId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_deliveries_voucherId` ON `deliveries` (`voucherId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_deliveries_operationId` ON `deliveries` (`operationId`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `vouchers` (
            `id` TEXT NOT NULL,
            `voucherNumber` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT NOT NULL,
            `beneficiaryId` TEXT NOT NULL,
            `operationId` TEXT,
            `createdBy` TEXT NOT NULL,
            `createdByName` TEXT NOT NULL,
            `createdByRole` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            `wellNameSnapshot` TEXT NOT NULL,
            `wellCodeSnapshot` TEXT NOT NULL,
            `beneficiaryNameSnapshot` TEXT NOT NULL,
            `beneficiaryPhoneSnapshot` TEXT NOT NULL,
            `calculationMethodId` TEXT NOT NULL,
            `calculationMethodNameSnapshot` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `currency` TEXT NOT NULL,
            `subtotal` REAL NOT NULL,
            `adjustmentTotal` REAL NOT NULL,
            `total` REAL NOT NULL,
            `paidAmount` REAL NOT NULL,
            `remainingAmount` REAL NOT NULL,
            `notes` TEXT NOT NULL,
            `idempotencyKey` TEXT NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`wellId`) REFERENCES `wells`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`beneficiaryId`) REFERENCES `beneficiaries`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_vouchers_voucherNumber` ON `vouchers` (`voucherNumber`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_vouchers_idempotencyKey` ON `vouchers` (`idempotencyKey`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vouchers_tenantId_wellId` ON `vouchers` (`tenantId`, `wellId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vouchers_tenantId_beneficiaryId` ON `vouchers` (`tenantId`, `beneficiaryId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vouchers_tenantId_createdAt` ON `vouchers` (`tenantId`, `createdAt`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `voucher_items` (
            `id` TEXT NOT NULL,
            `voucherId` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT NOT NULL,
            `itemType` TEXT NOT NULL,
            `unitOptionId` TEXT NOT NULL,
            `unitNameSnapshot` TEXT NOT NULL,
            `quantityOrDuration` REAL NOT NULL,
            `conversionFactor` REAL NOT NULL,
            `unitPriceSnapshot` REAL NOT NULL,
            `currency` TEXT NOT NULL,
            `lineTotal` REAL NOT NULL,
            `createdAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`voucherId`) REFERENCES `vouchers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_voucher_items_voucherId` ON `voucher_items` (`voucherId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_voucher_items_tenantId` ON `voucher_items` (`tenantId`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `cashboxes` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `code` TEXT NOT NULL,
            `name` TEXT NOT NULL,
            `currency` TEXT NOT NULL,
            `balance` REAL NOT NULL,
            `custodianUid` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            `createdBy` TEXT NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_cashboxes_tenantId` ON `cashboxes` (`tenantId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_cashboxes_tenantId_code` ON `cashboxes` (`tenantId`, `code`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `payments` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT NOT NULL,
            `voucherId` TEXT NOT NULL,
            `beneficiaryId` TEXT NOT NULL,
            `cashboxId` TEXT NOT NULL,
            `receivedBy` TEXT NOT NULL,
            `amount` REAL NOT NULL,
            `currency` TEXT NOT NULL,
            `paymentMethod` TEXT NOT NULL,
            `referenceNumber` TEXT NOT NULL,
            `notes` TEXT NOT NULL,
            `paidAt` INTEGER NOT NULL,
            `isReversed` INTEGER NOT NULL,
            `reversalOfPaymentId` TEXT,
            `idempotencyKey` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`voucherId`) REFERENCES `vouchers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`cashboxId`) REFERENCES `cashboxes`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_payments_tenantId_voucherId` ON `payments` (`tenantId`, `voucherId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_payments_tenantId_beneficiaryId` ON `payments` (`tenantId`, `beneficiaryId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_payments_idempotencyKey` ON `payments` (`idempotencyKey`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `settlements` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT NOT NULL,
            `voucherId` TEXT NOT NULL,
            `beneficiaryId` TEXT NOT NULL,
            `settlementType` TEXT NOT NULL,
            `amount` REAL NOT NULL,
            `currency` TEXT NOT NULL,
            `reason` TEXT NOT NULL,
            `previousTotal` REAL NOT NULL,
            `newTotal` REAL NOT NULL,
            `createdBy` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `idempotencyKey` TEXT NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`voucherId`) REFERENCES `vouchers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_settlements_tenantId_voucherId` ON `settlements` (`tenantId`, `voucherId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_settlements_idempotencyKey` ON `settlements` (`idempotencyKey`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `cashbox_transactions` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `cashboxId` TEXT NOT NULL,
            `relatedCashboxId` TEXT,
            `transactionType` TEXT NOT NULL,
            `amount` REAL NOT NULL,
            `currency` TEXT NOT NULL,
            `referenceType` TEXT NOT NULL,
            `referenceId` TEXT NOT NULL,
            `description` TEXT NOT NULL,
            `createdBy` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `idempotencyKey` TEXT NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`cashboxId`) REFERENCES `cashboxes`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_cashbox_transactions_tenantId_cashboxId` ON `cashbox_transactions` (`tenantId`, `cashboxId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_cashbox_transactions_idempotencyKey` ON `cashbox_transactions` (`idempotencyKey`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `expenses` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT,
            `cashboxId` TEXT NOT NULL,
            `expenseType` TEXT NOT NULL,
            `amount` REAL NOT NULL,
            `currency` TEXT NOT NULL,
            `vendorName` TEXT NOT NULL,
            `description` TEXT NOT NULL,
            `attachmentId` TEXT,
            `status` TEXT NOT NULL,
            `expenseDate` INTEGER NOT NULL,
            `createdBy` TEXT NOT NULL,
            `approvedBy` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `idempotencyKey` TEXT NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`cashboxId`) REFERENCES `cashboxes`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_tenantId_wellId` ON `expenses` (`tenantId`, `wellId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_expenses_idempotencyKey` ON `expenses` (`idempotencyKey`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `fuel_records` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT NOT NULL,
            `cashboxId` TEXT,
            `expenseId` TEXT,
            `fuelType` TEXT NOT NULL,
            `quantityLiters` REAL NOT NULL,
            `unitPrice` REAL NOT NULL,
            `totalCost` REAL NOT NULL,
            `currency` TEXT NOT NULL,
            `supplierName` TEXT NOT NULL,
            `consumedLiters` REAL NOT NULL,
            `readingNotes` TEXT NOT NULL,
            `purchasedAt` INTEGER NOT NULL,
            `createdBy` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `idempotencyKey` TEXT NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`wellId`) REFERENCES `wells`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_fuel_records_tenantId_wellId` ON `fuel_records` (`tenantId`, `wellId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_fuel_records_idempotencyKey` ON `fuel_records` (`idempotencyKey`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `inventory_items` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT,
            `itemName` TEXT NOT NULL,
            `sku` TEXT NOT NULL,
            `unitName` TEXT NOT NULL,
            `quantityOnHand` REAL NOT NULL,
            `reorderThreshold` REAL NOT NULL,
            `unitCost` REAL NOT NULL,
            `currency` TEXT NOT NULL,
            `supplierName` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            `createdBy` TEXT NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_inventory_items_tenantId` ON `inventory_items` (`tenantId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_inventory_items_tenantId_sku` ON `inventory_items` (`tenantId`, `sku`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `maintenance_requests` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT NOT NULL,
            `title` TEXT NOT NULL,
            `issueDescription` TEXT NOT NULL,
            `reportedAt` INTEGER NOT NULL,
            `assignedToUid` TEXT,
            `estimatedCost` REAL NOT NULL,
            `actualCost` REAL NOT NULL,
            `currency` TEXT NOT NULL,
            `expenseId` TEXT,
            `status` TEXT NOT NULL,
            `attachmentId` TEXT,
            `createdBy` TEXT NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`wellId`) REFERENCES `wells`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_maintenance_requests_tenantId_wellId` ON `maintenance_requests` (`tenantId`, `wellId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_maintenance_requests_status` ON `maintenance_requests` (`status`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `employee_tasks` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT,
            `assignedToUid` TEXT NOT NULL,
            `title` TEXT NOT NULL,
            `description` TEXT NOT NULL,
            `priority` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `dueDate` INTEGER NOT NULL,
            `notes` TEXT NOT NULL,
            `createdBy` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_tasks_tenantId_assignedToUid` ON `employee_tasks` (`tenantId`, `assignedToUid`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_tasks_status` ON `employee_tasks` (`status`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `notifications` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT,
            `targetRole` TEXT,
            `targetUserUid` TEXT,
            `category` TEXT NOT NULL,
            `severity` TEXT NOT NULL,
            `title` TEXT NOT NULL,
            `body` TEXT NOT NULL,
            `isRead` INTEGER NOT NULL,
            `createdAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_notifications_tenantId_createdAt` ON `notifications` (`tenantId`, `createdAt`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `attachments` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `wellId` TEXT,
            `ownerEntityType` TEXT NOT NULL,
            `ownerEntityId` TEXT NOT NULL,
            `fileName` TEXT NOT NULL,
            `localUri` TEXT NOT NULL,
            `mimeType` TEXT NOT NULL,
            `sizeBytes` INTEGER NOT NULL,
            `cloudStoragePath` TEXT,
            `syncStatus` TEXT NOT NULL,
            `createdBy` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_attachments_tenantId_ownerEntityId` ON `attachments` (`tenantId`, `ownerEntityId`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `sync_states` (
            `tenantId` TEXT NOT NULL,
            `lastSyncAt` INTEGER,
            `lastSuccessfulSyncAt` INTEGER,
            `pendingCount` INTEGER NOT NULL,
            `failedCount` INTEGER NOT NULL,
            `lastErrorMessage` TEXT,
            `isOnlineVerified` INTEGER NOT NULL,
            PRIMARY KEY(`tenantId`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `backup_metadata` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `createdBy` TEXT NOT NULL,
            `fileName` TEXT NOT NULL,
            `filePath` TEXT NOT NULL,
            `sizeBytes` INTEGER NOT NULL,
            `attachmentCount` INTEGER NOT NULL,
            `checksumSha256` TEXT NOT NULL,
            `storageLocation` TEXT NOT NULL,
            `isVerified` INTEGER NOT NULL,
            `createdAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_backup_metadata_tenantId_createdAt` ON `backup_metadata` (`tenantId`, `createdAt`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `app_settings` (
            `id` TEXT NOT NULL,
            `tenantId` TEXT NOT NULL,
            `darkThemeEnabled` INTEGER NOT NULL,
            `biometricLockEnabled` INTEGER NOT NULL,
            `requireBiometricForSensitiveOps` INTEGER NOT NULL,
            `receiptHeaderTitle` TEXT NOT NULL,
            `receiptContactPhone` TEXT NOT NULL,
            `fontScaleMultiplier` REAL NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            `updatedBy` TEXT NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_app_settings_tenantId` ON `app_settings` (`tenantId`)")
      }
    }

  val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)
}
