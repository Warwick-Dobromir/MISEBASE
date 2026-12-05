package com.culinary.core.data.backup

import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.RoomDatabase
import com.culinary.core.common.Outcome
import com.culinary.core.common.SystemClock
import com.culinary.core.database.CulinaryDatabase
import com.culinary.core.database.CulinaryDatabaseCallback
import com.culinary.core.database.entity.ImageAssetEntity
import com.culinary.core.database.entity.IngredientEntity
import com.culinary.core.database.model.ImageOwnerTypeDb
import com.culinary.core.database.model.ImageRoleDb
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Provider

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RestoreBundleExecutorTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val baseContext = RuntimeEnvironment.getApplication()
    private lateinit var appRoot: File
    private lateinit var filesDirectory: File
    private lateinit var databaseDirectory: File
    private lateinit var appContext: Context
    private var live: CulinaryDatabase? = null
    private lateinit var barrier: WriteBarrier

    @After
    fun tearDown() {
        live?.close()
        live = null
        if (::barrier.isInitialized && barrier.snapshot().barrierHeld) {
            barrier.releaseForBackup()
        }
        if (::appRoot.isInitialized) deleteTree(appRoot)
    }

    @Test
    fun `accepts partial archive by soft deleting missing image references`() =
        runBlocking {
            val scenario = prepareScenario("partial-image", includeStagedImage = false)

            val result =
                executor().restore(
                    scenario.database,
                    scenario.stagedImages,
                    scenario.restoreId,
                    scenario.schemaVersion,
                    emptyMap(),
                    allowMissingImages = true,
                )

            assertThat(result).isInstanceOf(Outcome.Success::class.java)
            assertThat(readIngredientNames()).containsExactly("after")
            val deletedAt =
                requireNotNull(live).openHelper.readableDatabase.query(
                    "SELECT deleted_at FROM image_asset WHERE id = 'image-after'",
                ).use { cursor ->
                    check(cursor.moveToFirst())
                    cursor.getLong(0)
                }
            assertThat(deletedAt).isGreaterThan(0L)
        }

    @Test
    fun `rolls database and image directory back when image installation fails`() =
        runBlocking {
            val scenario = prepareScenario("image-fail")
            val executor =
                executor(
                    beforeImagesInstallHook = {
                        throw IOException("injected image installation failure")
                    },
                )

            val result = executor.restore(
                scenario.database,
                scenario.stagedImages,
                scenario.restoreId,
                scenario.schemaVersion,
                emptyMap(),
            )

            assertThat(result).isInstanceOf(Outcome.Failure::class.java)
            assertThat(readIngredientNames()).containsExactly("before")
            assertThat(File(filesDirectory, "images/old.webp").readBytes()).isEqualTo(OLD_IMAGE)
            assertThat(File(filesDirectory, "images/new.webp").exists()).isFalse()
            assertThat(barrier.snapshot().barrierHeld).isFalse()
        }

    @Test
    fun `recovers database and image state after interruption before image installation`() =
        runBlocking {
            val scenario = prepareScenario("interrupted")
            val executor =
                executor(
                    beforeImagesInstallHook = {
                        throw AssertionError("simulated process termination")
                    },
                )

            var interrupted = false
            try {
                executor.restore(
                    scenario.database,
                    scenario.stagedImages,
                    scenario.restoreId,
                    scenario.schemaVersion,
                    emptyMap(),
                )
            } catch (_: AssertionError) {
                interrupted = true
            }

            assertThat(interrupted).isTrue()
            assertThat(readIngredientNames()).containsExactly("after")
            assertThat(File(filesDirectory, "images/new.webp").exists()).isFalse()

            val recovery = executor().recoverIfInterrupted()

            assertThat(recovery).isNull()
            assertThat(readIngredientNames()).containsExactly("before")
            assertThat(File(filesDirectory, "images/old.webp").readBytes()).isEqualTo(OLD_IMAGE)
            assertThat(File(filesDirectory, "images/new.webp").exists()).isFalse()
            assertThat(executor().recoverIfInterrupted()).isNull()
            assertThat(barrier.snapshot().barrierHeld).isFalse()
        }

    @Test
    fun `rejects a second restore while an interrupted bundle awaits recovery`() =
        runBlocking {
            val scenario = prepareScenario("pending")
            val executor =
                executor(
                    beforeImagesInstallHook = {
                        throw AssertionError("simulated process termination")
                    },
                )

            try {
                executor.restore(
                    scenario.database,
                    scenario.stagedImages,
                    scenario.restoreId,
                    scenario.schemaVersion,
                    emptyMap(),
                )
            } catch (_: AssertionError) {
                // The unfinished journal must remain for startup recovery.
            }

            val second = executor().restore(
                scenario.database,
                scenario.stagedImages,
                "second-restore",
                scenario.schemaVersion,
                emptyMap(),
            )

            assertThat(second).isInstanceOf(Outcome.Failure::class.java)
            assertThat(executor().recoverIfInterrupted()).isNull()
        }

    @Test
    fun `keeps recovery barrier held when database rollback copy is missing`() =
        runBlocking {
            val scenario = prepareScenario("rollback-missing")
            val executor =
                executor(
                    beforeImagesInstallHook = {
                        File(
                            File(filesDirectory, "restore/rollback"),
                            "${scenario.restoreId}.db",
                        ).delete()
                        throw IOException("injected failure after deleting rollback copy")
                    },
                )

            val result = executor.restore(
                scenario.database,
                scenario.stagedImages,
                scenario.restoreId,
                scenario.schemaVersion,
                emptyMap(),
            )

            assertThat(result).isInstanceOf(Outcome.Failure::class.java)
            assertThat((result as Outcome.Failure).error.code.value).isEqualTo("CUL-BACKUP-004")
            assertThat(barrier.snapshot().barrierHeld).isTrue()
            assertThat(File(filesDirectory, "images/old.webp").readBytes()).isEqualTo(OLD_IMAGE)
        }

    private fun executor(beforeImagesInstallHook: (() -> Unit)? = null): RestoreBundleExecutor =
        RestoreBundleExecutor(
            context = appContext,
            databaseProvider = Provider { requireNotNull(live) },
            clock = SystemClock,
            ioDispatcher = Dispatchers.Unconfined,
            writeBarrier = barrier,
            beforeImagesInstallHook = beforeImagesInstallHook,
        )

    private fun prepareScenario(
        restoreId: String,
        includeStagedImage: Boolean = true,
    ): Scenario {
        appRoot = temporaryFolder.newFolder("app-$restoreId")
        filesDirectory = File(appRoot, "files").apply { mkdirs() }
        databaseDirectory = File(appRoot, "databases").apply { mkdirs() }
        appContext =
            object : ContextWrapper(baseContext) {
                override fun getFilesDir(): File = filesDirectory

                override fun getDatabasePath(name: String): File = File(databaseDirectory, name)
            }
        barrier = WriteBarrier()

        val targetImage = File(filesDirectory, "images/old.webp")
        targetImage.parentFile?.mkdirs()
        targetImage.writeBytes(OLD_IMAGE)
        live = openDatabase(CulinaryDatabase.DATABASE_NAME)
        insertRows(requireNotNull(live), "before", "images/old.webp", OLD_IMAGE)

        val stagingRoot = File(filesDirectory, "restore/staging-$restoreId")
        val stagedImages = File(stagingRoot, "images")
        val stagedImage = File(stagedImages, "new.webp")
        stagedImage.parentFile?.mkdirs()
        if (includeStagedImage) stagedImage.writeBytes(NEW_IMAGE)
        val sourceDatabase =
            createDatabase(
                "source-$restoreId.db",
                "after",
                "images/new.webp",
                NEW_IMAGE,
            )
        val schemaVersion =
            SQLiteDatabase.openDatabase(sourceDatabase.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("PRAGMA user_version", null).use { cursor ->
                    check(cursor.moveToFirst())
                    cursor.getInt(0)
                }
            }
        return Scenario(sourceDatabase, stagedImages, restoreId, schemaVersion)
    }

    private fun createDatabase(
        name: String,
        ingredientName: String,
        imagePath: String,
        imageBytes: ByteArray,
    ): File {
        val database = openDatabase(name)
        insertRows(database, ingredientName, imagePath, imageBytes)
        database.close()
        return appContext.getDatabasePath(name)
    }

    private fun openDatabase(name: String): CulinaryDatabase =
        Room.databaseBuilder(appContext, CulinaryDatabase::class.java, name)
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .addCallback(CulinaryDatabaseCallback())
            .allowMainThreadQueries()
            .build()
            .also { it.openHelper.writableDatabase }

    private fun insertRows(
        database: CulinaryDatabase,
        ingredientName: String,
        imagePath: String,
        imageBytes: ByteArray,
    ) {
        runBlocking {
            database.ingredientDao().insert(
                IngredientEntity(
                    id = "ingredient-$ingredientName",
                    name = ingredientName,
                    normalizedName = ingredientName,
                    createdAt = 1_760_000_000_000L,
                    updatedAt = 1_760_000_000_000L,
                ),
            )
            database.imageAssetDao().insert(
                ImageAssetEntity(
                    id = "image-$ingredientName",
                    ownerType = ImageOwnerTypeDb.RECIPE,
                    ownerId = "recipe-$ingredientName",
                    role = ImageRoleDb.PRIMARY,
                    relativePath = imagePath,
                    mimeType = "image/webp",
                    byteSize = imageBytes.size.toLong(),
                    sha256 = sha256(imageBytes),
                    createdAt = 1_760_000_000_000L,
                ),
            )
        }
    }

    private fun readIngredientNames(): List<String> {
        live?.close()
        live = openDatabase(CulinaryDatabase.DATABASE_NAME)
        return runBlocking {
            requireNotNull(live).ingredientDao().allActive().map { it.name }
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun deleteTree(file: File) {
        if (!file.exists()) return
        if (file.isDirectory) file.listFiles()?.forEach(::deleteTree)
        file.delete()
    }

    private data class Scenario(
        val database: File,
        val stagedImages: File,
        val restoreId: String,
        val schemaVersion: Int,
    )

    private companion object {
        val OLD_IMAGE = byteArrayOf(1, 2, 3, 4)
        val NEW_IMAGE = byteArrayOf(5, 6, 7, 8)
    }
}
