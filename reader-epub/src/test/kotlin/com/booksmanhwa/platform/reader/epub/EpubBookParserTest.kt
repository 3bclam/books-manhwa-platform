package com.booksmanhwa.platform.reader.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubBookParserTest {

    @Test
    fun parsesArabicRtlEpubAndStripsScriptTags() {
        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()
        val opfXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package version="3.0" xmlns="http://www.idpf.org/2007/opf">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>كتاب تجريبي</dc:title>
                <dc:creator>مؤلف</dc:creator>
                <dc:language>ar</dc:language>
              </metadata>
              <manifest>
                <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine page-progression-direction="rtl">
                <itemref idref="ch1"/>
              </spine>
            </package>
        """.trimIndent()
        val chapterHtml = """
            <html dir="rtl" lang="ar">
              <head><title>الفصل الأول</title></head>
              <body>
                <h1>الفصل الأول</h1>
                <p>هذا نص عربي حقيقي للاختبار.</p>
                <script>alert('xss')</script>
              </body>
            </html>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            listOf(
                "mimetype" to "application/epub+zip",
                "META-INF/container.xml" to containerXml,
                "OEBPS/content.opf" to opfXml,
                "OEBPS/ch1.xhtml" to chapterHtml
            ).forEach { (name, body) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(body.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
        }

        val parsed = EpubBookParser.parseFromBytes(baos.toByteArray()).getOrThrow()
        assertEquals("كتاب تجريبي", parsed.title)
        assertEquals("مؤلف", parsed.author)
        assertTrue(parsed.isRtl)
        assertEquals(1, parsed.chapters.size)
        val ch = parsed.chapters.first()
        assertEquals("الفصل الأول", ch.title)
        assertTrue(ch.isRtl)
        assertTrue(ch.plainText.contains("هذا نص عربي حقيقي للاختبار."))
        assertFalse(ch.plainText.contains("alert("))
    }
}
