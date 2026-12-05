package com.culinary.core.data.backup

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.RoomDatabase
import com.culinary.core.common.Outcome
import com.culinary.core.database.CulinaryDatabase
import com.culinary.core.database.CulinaryDatabaseCallback
import com.culinary.core.database.entity.ActiveIdentitySessionEntity
import com.culinary.core.database.entity.AppMetadataEntity
import com.culinary.core.database.entity.IdentityAccountEntity
import com.culinary.core.database.entity.IdentityInvitationEntity
import com.culinary.core.database.entity.IdentityMembershipEntity
import com.culinary.core.database.entity.IdentityMembershipRoleEntity
import com.culinary.core.database.entity.IdentityOrganizationEntity
import com.culinary.core.database.entity.IdentityRoleEntity
import com.culinary.core.database.entity.IdentityRolePermissionEntity
import com.culinary.core.database.entity.IdentityStoreEntity
import com.culinary.core.database.entity.ImageAssetEntity
import com.culinary.core.database.entity.IngredientEntity
import com.culinary.core.database.entity.IngredientUnitConversionEntity
import com.culinary.core.database.entity.InventoryArchiveEntity
import com.culinary.core.database.entity.InventoryArchiveProductEntity
import com.culinary.core.database.entity.InventoryBatchEntity
import com.culinary.core.database.entity.InventoryLedgerEntity
import com.culinary.core.database.entity.ProductEntity
import com.culinary.core.database.entity.RecipeEntity
import com.culinary.core.database.entity.RecipeVersionEntity
import com.culinary.core.database.entity.SauceEntity
import com.culinary.core.database.entity.SauceVersionEntity
import com.culinary.core.database.entity.StorageLocationEntity
import com.culinary.core.database.entity.UnitEntity
import com.culinary.core.database.model.ArchiveKindDb
import com.culinary.core.database.model.BatchStatusDb
import com.culinary.core.database.model.EntityStatusDb
import com.culinary.core.database.model.ImageOwnerTypeDb
import com.culinary.core.database.model.ImageRoleDb
import com.culinary.core.database.model.LedgerTypeDb
import com.culinary.core.database.model.RecipeCategoryDb
import com.culinary.core.database.model.StorageLocationKindDb
import com.culinary.core.database.model.UnitDimensionDb
import com.culinary.core.database.model.VersionStatusDb
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.TemporaryFolder
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipInputStream

/**
 * Generates a real Room v26 database containing synthetic business data and an E05 v2
 * archive. The resulting ZIP is uploaded by the dedicated GitHub Actions workflow.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyntheticMigrationArchiveTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun createsSyntheticMigrationArchive() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val databaseName = "synthetic-migration-fixture.db"
        context.deleteDatabase(databaseName)
        val database =
            Room.databaseBuilder(context, CulinaryDatabase::class.java, databaseName)
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .addCallback(CulinaryDatabaseCallback())
                .allowMainThreadQueries()
                .build()
        val now = 1_796_000_000_000L
        try {
            database.openHelper.writableDatabase
            database.unitDao().insert(
                UnitEntity(
                    id = "unit-synthetic-g",
                    code = "synthetic_g",
                    name = "Synthetic gram",
                    symbol = "g",
                    dimension = UnitDimensionDb.MASS,
                    baseFactor = 1.0,
                    isBase = true,
                    isApproximate = false,
                    displayPrecision = 0,
                    isActive = true,
                    sortOrder = 1,
                    createdAt = now,
                ),
            )
            database.unitDao().insert(
                UnitEntity(
                    id = "unit-synthetic-kg",
                    code = "synthetic_kg",
                    name = "Synthetic kilogram",
                    symbol = "kg",
                    dimension = UnitDimensionDb.MASS,
                    baseFactor = 1000.0,
                    isBase = false,
                    isApproximate = false,
                    displayPrecision = 2,
                    isActive = true,
                    sortOrder = 2,
                    createdAt = now,
                ),
            )
            database.storageLocationDao().insert(
                StorageLocationEntity(
                    id = "location-root",
                    name = "Synthetic dry store",
                    normalizedName = "synthetic dry store",
                    kind = StorageLocationKindDb.PANTRY,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            database.storageLocationDao().insert(
                StorageLocationEntity(
                    id = "location-child",
                    name = "Synthetic shelf A",
                    normalizedName = "synthetic shelf a",
                    parentId = "location-root",
                    kind = StorageLocationKindDb.PANTRY,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            database.ingredientDao().insert(
                IngredientEntity(
                    id = "ingredient-synthetic",
                    name = "Synthetic flour",
                    normalizedName = "synthetic flour",
                    category = "grain",
                    defaultUnitId = "unit-synthetic-g",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            database.ingredientUnitConversionDao().insert(
                IngredientUnitConversionEntity(
                    id = "conversion-synthetic",
                    ingredientId = "ingredient-synthetic",
                    fromUnitId = "unit-synthetic-kg",
                    toUnitId = "unit-synthetic-g",
                    factor = 1000.0,
                    note = "1 kg = 1000 g",
                    source = "synthetic fixture",
                    createdAt = now,
                ),
            )
            database.productDao().insert(
                ProductEntity(
                    id = "product-synthetic",
                    ingredientId = "ingredient-synthetic",
                    name = "Synthetic flour 1 kg",
                    normalizedName = "synthetic flour 1 kg",
                    packageLabel = "1 kg bag",
                    contentQty = 1.0,
                    contentUnitId = "unit-synthetic-kg",
                    stockUnitId = "unit-synthetic-kg",
                    stockToContentFactor = 1.0,
                    defaultLocationId = "location-root",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            database.recipeDao().insert(
                RecipeEntity(
                    id = "recipe-synthetic",
                    name = "Synthetic test loaf",
                    normalizedName = "synthetic test loaf",
                    category = RecipeCategoryDb.DISH,
                    cuisine = "synthetic",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            database.recipeVersionDao().insert(
                RecipeVersionEntity(
                    id = "recipe-version-synthetic",
                    recipeId = "recipe-synthetic",
                    versionNo = 1,
                    status = VersionStatusDb.PUBLISHED,
                    yieldQty = 500.0,
                    yieldUnitId = "unit-synthetic-g",
                    instructionsMd = "Synthetic test instructions",
                    isCurrent = true,
                    servings = 1,
                    createdAt = now,
                    publishedAt = now,
                ),
            )
            database.sauceDao().insert(
                SauceEntity(
                    id = "sauce-synthetic",
                    name = "Synthetic base sauce",
                    normalizedName = "synthetic base sauce",
                    family = "synthetic",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            database.sauceVersionDao().insert(
                SauceVersionEntity(
                    id = "sauce-version-synthetic",
                    sauceId = "sauce-synthetic",
                    versionNo = 1,
                    status = VersionStatusDb.PUBLISHED,
                    yieldQty = 250.0,
                    yieldUnitId = "unit-synthetic-g",
                    instructionsMd = "Synthetic sauce instructions",
                    isCurrent = true,
                    createdAt = now,
                    publishedAt = now,
                ),
            )
            database.inventoryArchiveDao().insert(
                InventoryArchiveEntity(
                    id = "archive-synthetic",
                    name = "Synthetic flour stock",
                    normalizedName = "synthetic flour stock",
                    archiveKind = ArchiveKindDb.INGREDIENT,
                    stockUnitId = "unit-synthetic-kg",
                    issueUnitId = "unit-synthetic-g",
                    issueUnitsPerStockUnit = 1000.0,
                    defaultLocationId = "location-child",
                    productSpecification = "1 kg bag",
                    purchaseUnitId = "unit-synthetic-kg",
                    purchaseSpecification = "1 kg",
                    unitConversion = "1",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            database.inventoryArchiveProductDao().insert(
                InventoryArchiveProductEntity(
                    id = "archive-product-synthetic",
                    archiveId = "archive-synthetic",
                    productId = "product-synthetic",
                    conversionRatio = 1.0,
                    isDefault = true,
                    createdAt = now,
                ),
            )
            database.inventoryBatchDao().insert(
                InventoryBatchEntity(
                    id = "batch-synthetic",
                    productId = "product-synthetic",
                    archiveId = "archive-synthetic",
                    locationId = "location-child",
                    batchCode = "LOT-SYNTHETIC",
                    batchLabelCode = "SYN00001",
                    receivedAt = now,
                    productionDate = "2026-12-01",
                    expiryDate = "2027-12-01",
                    quantityOnHand = 2.0,
                    quantityReserved = 0.0,
                    stockUnitId = "unit-synthetic-kg",
                    status = BatchStatusDb.ACTIVE,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            database.inventoryLedgerDao().insert(
                InventoryLedgerEntity(
                    id = "ledger-synthetic",
                    batchId = "batch-synthetic",
                    productId = "product-synthetic",
                    locationId = "location-child",
                    type = LedgerTypeDb.PURCHASE_RECEIPT,
                    archiveId = "archive-synthetic",
                    onHandDelta = 2.0,
                    reservedDelta = 0.0,
                    stockUnitId = "unit-synthetic-kg",
                    onHandAfter = 2.0,
                    reservedAfter = 0.0,
                    idempotencyKey = "synthetic-ledger-idempotency",
                    note = "Synthetic inbound",
                    occurredAt = now,
                    createdAt = now,
                    operationQuantity = 2.0,
                    operationUnitSymbol = "kg",
                ),
            )

            database.appMetadataDao().put(
                AppMetadataEntity(key = "install_id", value = "SYNTHETIC-DEVICE-INSTALL-ID", updatedAt = now),
            )
            database.appMetadataDao().put(
                AppMetadataEntity(key = "last_backup_at", value = now.toString(), updatedAt = now),
            )

            val identity = database.identityDao()
            identity.putAccount(
                IdentityAccountEntity(
                    accountId = "account-synthetic",
                    displayName = "Synthetic Administrator",
                    email = "admin@example.invalid",
                    phone = null,
                    avatarUrl = null,
                    status = "ACTIVE",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            identity.putOrganizations(
                listOf(
                    IdentityOrganizationEntity(
                        organizationId = "organization-synthetic",
                        name = "Synthetic Kitchen Group",
                        slug = "synthetic-kitchen-group",
                        status = "ACTIVE",
                        createdAt = now,
                        updatedAt = now,
                    ),
                ),
            )
            identity.putStores(
                listOf(
                    IdentityStoreEntity(
                        storeId = "store-synthetic",
                        organizationId = "organization-synthetic",
                        name = "Synthetic Test Store",
                        storeCode = "SYNTH",
                        status = "ACTIVE",
                        createdAt = now,
                        updatedAt = now,
                    ),
                ),
            )
            identity.putMemberships(
                listOf(
                    IdentityMembershipEntity(
                        membershipId = "membership-synthetic",
                        accountId = "account-synthetic",
                        organizationId = "organization-synthetic",
                        storeId = "store-synthetic",
                        status = "ACTIVE",
                        joinedAt = now,
                        updatedAt = now,
                    ),
                ),
            )
            identity.putRoles(
                listOf(
                    IdentityRoleEntity(
                        roleId = "role-synthetic",
                        organizationId = "organization-synthetic",
                        storeId = "store-synthetic",
                        roleCode = "MANAGER",
                        name = "Synthetic Manager",
                        isActive = true,
                    ),
                ),
            )
            identity.putMembershipRoles(listOf(IdentityMembershipRoleEntity("membership-synthetic", "role-synthetic")))
            identity.putRolePermissions(listOf(IdentityRolePermissionEntity("role-synthetic", "inventory.read")))
            identity.putInvitations(
                listOf(
                    IdentityInvitationEntity(
                        invitationId = "invitation-synthetic",
                        organizationId = "organization-synthetic",
                        storeId = "store-synthetic",
                        inviteeAddress = "employee@example.invalid",
                        invitedByAccountId = "account-synthetic",
                        status = "PENDING",
                        createdAt = now,
                        expiresAt = now + 86_400_000L,
                        acceptedAt = null,
                    ),
                ),
            )
            identity.putSession(
                ActiveIdentitySessionEntity(
                    accountId = "account-synthetic",
                    organizationId = "organization-synthetic",
                    storeId = "store-synthetic",
                    serverSessionId = "SYNTHETIC-SESSION-SECRET",
                    issuedAt = now,
                    lastVerifiedAt = now,
                    leaseExpiresAt = now + 86_400_000L,
                ),
            )

            val pngBytes =
                Base64.getDecoder().decode(
                    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/bWQAAAAASUVORK5CYII=",
                )
            val imageFile = File(context.filesDir, "synthetic-migration/ingredient.png")
            imageFile.parentFile?.mkdirs()
            imageFile.writeBytes(pngBytes)
            database.imageAssetDao().insert(
                ImageAssetEntity(
                    id = "image-synthetic",
                    ownerType = ImageOwnerTypeDb.INGREDIENT,
                    ownerId = "ingredient-synthetic",
                    role = ImageRoleDb.PRIMARY,
                    relativePath = "images/synthetic/ingredient.png",
                    mimeType = "image/png",
                    width = 1,
                    height = 1,
                    byteSize = pngBytes.size.toLong(),
                    sha256 = sha256(pngBytes),
                    createdAt = now,
                ),
            )

            database.close()

            val databaseFile = context.getDatabasePath(databaseName)
            val snapshotFile = temporaryFolder.newFile("synthetic-snapshot.db")
            databaseFile.copyTo(snapshotFile, overwrite = true)
            MigrationIdentitySanitizer.sanitize(snapshotFile)
            val counts = countTables(snapshotFile)
            val archiveFile =
                File("build/outputs/migration-fixtures/MISEBASE-E05-v2-synthetic.zip").apply {
                    parentFile?.mkdirs()
                }
            val writer = BackupArchiveWriter()
            FileOutputStream(archiveFile).use { output ->
                writer.write(
                    output = output,
                    databaseFile = snapshotFile,
                    appVersionName = "1.3.2",
                    appVersionCode = 24,
                    schemaVersion = 26,
                    installId = "synthetic-install-id",
                    device = BackupDevice("Synthetic", "MigrationFixture", 34),
                    attachments = listOf(
                        BackupAttachmentSource(
                            path = "images/synthetic/ingredient.png",
                            mimeType = "image/png",
                            file = imageFile,
                        ),
                    ),
                    counts = counts,
                    backupId = "synthetic-migration-fixture-v2",
                )
            }

            val verified =
                archiveFile.inputStream().use { BackupArchiveVerifier().verify(it) }
            assertThat(verified).isInstanceOf(Outcome.Success::class.java)
            val manifest = (verified as Outcome.Success).value
            assertThat(manifest.formatVersion).isEqualTo(2)
            assertThat(manifest.app.schemaVersion).isEqualTo(26)
            assertThat(manifest.app.installId).isNull()
            assertThat(manifest.identityPolicy).isEqualTo("EXCLUDE_LOCAL_AUTH_STATE")
            assertThat(manifest.attachments.map { it.path }).containsExactly("images/synthetic/ingredient.png")
            assertThat(manifest.counts["ingredient"]).isEqualTo(1L)
            assertThat(manifest.counts["product"]).isEqualTo(1L)
            assertThat(manifest.counts["recipe"]).isEqualTo(1L)
            assertThat(manifest.counts["sauce"]).isEqualTo(1L)
            assertThat(manifest.counts["inventory_batch"]).isEqualTo(1L)
            assertThat(manifest.counts["inventory_ledger"]).isEqualTo(1L)
            assertThat(manifest.counts["storage_location"]).isEqualTo(2L)
            assertThat(manifest.totals.fileCount).isEqualTo(2)

            val restoredDatabase = temporaryFolder.newFile("verified-synthetic.db")
            ZipInputStream(archiveFile.inputStream()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == BackupLayout.DATABASE_FILE) {
                        restoredDatabase.outputStream().use { zip.copyTo(it) }
                        break
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
            SQLiteDatabase.openDatabase(restoredDatabase.path, null, SQLiteDatabase.OPEN_READONLY).use { restored ->
                assertThat(pragmaInt(restored, "user_version")).isEqualTo(26)
                assertThat(countRows(restored, "ingredient")).isEqualTo(1L)
                assertThat(countRows(restored, "product")).isEqualTo(1L)
                assertThat(countRows(restored, "recipe")).isEqualTo(1L)
                assertThat(countRows(restored, "sauce")).isEqualTo(1L)
                assertThat(countRows(restored, "ingredient_unit_conversion")).isEqualTo(1L)
                assertThat(countRows(restored, "inventory_archive")).isEqualTo(1L)
                assertThat(countRows(restored, "inventory_archive_product")).isEqualTo(1L)
                assertThat(countRows(restored, "inventory_batch")).isEqualTo(1L)
                assertThat(countRows(restored, "inventory_ledger")).isEqualTo(1L)
                assertThat(countRows(restored, "storage_location")).isEqualTo(2L)
                assertThat(countRows(restored, "image_asset")).isEqualTo(1L)
                assertThat(countRows(restored, "app_metadata")).isEqualTo(1L)
                assertThat(countMetadataKey(restored, "install_id")).isEqualTo(0L)
                assertThat(countMetadataKey(restored, "last_backup_at")).isEqualTo(1L)
                assertThat(countRows(restored, "identity_account")).isEqualTo(1L)
                assertThat(countRows(restored, "identity_organization")).isEqualTo(1L)
                assertThat(countRows(restored, "identity_store")).isEqualTo(1L)
                assertThat(countRows(restored, "identity_membership")).isEqualTo(1L)
                assertThat(countRows(restored, "identity_role")).isEqualTo(1L)
                assertThat(countRows(restored, "identity_membership_role")).isEqualTo(1L)
                assertThat(countRows(restored, "identity_role_permission")).isEqualTo(1L)
                assertThat(countRows(restored, "identity_invitation")).isEqualTo(1L)
                assertThat(countRows(restored, "active_identity_session")).isEqualTo(0L)
                restored.rawQuery("PRAGMA foreign_key_check", null).use { cursor ->
                    assertThat(cursor.count).isEqualTo(0)
                }
            }
            assertThat(archiveFile.isFile).isTrue()
            assertThat(archiveFile.length()).isGreaterThan(0L)
        } finally {
            if (database.isOpen) database.close()
            context.deleteDatabase(databaseName)
        }
    }

    private fun countTables(file: File): Map<String, Long> =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { database ->
            database.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
                null,
            ).use { cursor ->
                buildMap {
                    while (cursor.moveToNext()) {
                        val table = cursor.getString(0)
                        put(table, countRows(database, table))
                    }
                }
            }
        }

    private fun countMetadataKey(
        database: SQLiteDatabase,
        key: String,
    ): Long =
        database.rawQuery("SELECT COUNT(*) FROM app_metadata WHERE key = ?", arrayOf(key)).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getLong(0)
        }

    private fun countRows(
        database: SQLiteDatabase,
        table: String,
    ): Long {
        val escaped = table.replace("\"", "\"\"")
        return database.rawQuery("SELECT COUNT(*) FROM \"$escaped\"", null).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getLong(0)
        }
    }

    private fun pragmaInt(
        database: SQLiteDatabase,
        pragma: String,
    ): Int =
        database.rawQuery("PRAGMA $pragma", null).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getInt(0)
        }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
