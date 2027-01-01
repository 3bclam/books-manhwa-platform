package com.booksmanhwa.platform.reader.comics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CbzArchiveLoaderTest {

    @Test
    fun loadsAndNaturallySortsValidImagesAndIgnoresNonImages() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            listOf("page_10.jpg", "page_2.png", "ComicInfo.xml", "page_1.webp").forEach { name ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(byteArrayOf(1, 2, 3))
                zos.closeEntry()
            }
        }
        val res = CbzArchiveLoader.loadFromBytes(baos.toByteArray())
        assertTrue(res.isSuccess)
        val names = res.getOrThrow().map { it.name }
        assertEquals(listOf("page_1.webp", "page_2.png", "page_10.jpg"), names)
    }

    @Test
    fun rejectsZipSlipInsideComicArchive() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("../page_1.jpg"))
            zos.write(byteArrayOf(1, 2, 3))
            zos.closeEntry()
        }
        assertTrue(CbzArchiveLoader.loadFromBytes(baos.toByteArray()).isFailure)
    }
}
