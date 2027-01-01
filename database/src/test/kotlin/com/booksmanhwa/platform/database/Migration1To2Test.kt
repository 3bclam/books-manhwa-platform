package com.booksmanhwa.platform.database

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration1To2Test {

    @Test
    fun migration1To2AddsNullableDownloadMetadataColumnsAndPreservesRows() {
        val context = RuntimeEnvironment.getApplication()
        val dbName = "migration_test_v1.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `downloads` (
                                `downloadId` TEXT NOT NULL,
                                `contentType` TEXT NOT NULL,
                                `itemId` TEXT NOT NULL,
                                `itemTitle` TEXT NOT NULL,
                                `chapterId` TEXT,
                                `chapterKey` TEXT NOT NULL,
                                `chapterTitle` TEXT,
                                `status` TEXT NOT NULL,
                                `bytesDownloaded` INTEGER NOT NULL,
                                `totalBytes` INTEGER NOT NULL,
                                `progressPercent` INTEGER NOT NULL,
                                `localRelativePath` TEXT,
                                `errorMessage` TEXT,
                                `retryCount` INTEGER NOT NULL,
                                `workManagerId` TEXT,
                                `createdAtEpochMs` INTEGER NOT NULL,
                                `updatedAtEpochMs` INTEGER NOT NULL,
                                PRIMARY KEY(`downloadId`)
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            val db = helper.writableDatabase
            db.execSQL(
                """
                INSERT INTO `downloads` (
                    `downloadId`, `contentType`, `itemId`, `itemTitle`, `chapterId`, `chapterKey`,
                    `chapterTitle`, `status`, `bytesDownloaded`, `totalBytes`, `progressPercent`,
                    `localRelativePath`, `errorMessage`, `retryCount`, `workManagerId`,
                    `createdAtEpochMs`, `updatedAtEpochMs`
                ) VALUES (
                    'dl_legacy_1', 'BOOK', 'b1', 'Legacy Book', NULL, '__root__',
                    NULL, 'FAILED', 120, 500, 24,
                    NULL, 'timeout', 1, 'wm-old',
                    1000, 2000
                )
                """.trimIndent()
            )

            BooksManhwaDatabase.MIGRATION_1_2.migrate(db)

            db.query(
                "SELECT downloadId, itemTitle, status, retryCount, sourceUrl, expectedSha256, mimeType, allowedDomainsCsv, suggestedFileName FROM downloads WHERE downloadId = 'dl_legacy_1'"
            ).use { c ->
                assertEquals(true, c.moveToFirst())
                assertEquals("dl_legacy_1", c.getString(0))
                assertEquals("Legacy Book", c.getString(1))
                assertEquals("FAILED", c.getString(2))
                assertEquals(1, c.getInt(3))
                assertNull(c.getString(4))
                assertNull(c.getString(5))
                assertNull(c.getString(6))
                assertNull(c.getString(7))
                assertNull(c.getString(8))
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }
}
