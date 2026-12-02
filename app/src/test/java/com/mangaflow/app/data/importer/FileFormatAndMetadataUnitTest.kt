package com.mangaflow.app.data.importer

import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.core.util.NaturalOrderComparator
import com.mangaflow.app.core.util.SupportedLocalFileType
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileFormatAndMetadataUnitTest {

    @Test
    fun `NaturalOrderComparator sorts numeric filenames in human numerical order`() {
        val raw = listOf("page_10.jpg", "page_2.jpg", "page_1.jpg", "page_20.jpg", "page_03.jpg")
        val sorted = raw.sortedWith(NaturalOrderComparator)
        assertEquals(
            listOf("page_1.jpg", "page_2.jpg", "page_03.jpg", "page_10.jpg", "page_20.jpg"),
            sorted
        )
    }

    @Test
    fun `FileFormatValidator detects binary magic headers and rejects disguised or junk files`() {
        val zipHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        val jpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val pngHeader = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00
        )
        val webpHeader = byteArrayOf(
            0x52, 0x49, 0x46, 0x46, 0x24, 0x00, 0x00, 0x00, 0x57, 0x45, 0x42, 0x50
        )
        val pdfBytes = "%PDF-1.7 valid header".toByteArray()
        val unknownBytes = "PLAIN TEXT UNSUPPORTED".toByteArray()

        assertEquals(SupportedLocalFileType.CBZ, FileFormatValidator.sniffBinaryHeader(zipHeader))
        assertEquals(SupportedLocalFileType.JPEG, FileFormatValidator.sniffBinaryHeader(jpegHeader))
        assertEquals(SupportedLocalFileType.PNG, FileFormatValidator.sniffBinaryHeader(pngHeader))
        assertEquals(SupportedLocalFileType.WEBP, FileFormatValidator.sniffBinaryHeader(webpHeader))
        assertEquals(SupportedLocalFileType.PDF, FileFormatValidator.sniffBinaryHeader(pdfBytes))
        assertNull(FileFormatValidator.sniffBinaryHeader(unknownBytes))
        assertNull(FileFormatValidator.sniffBinaryHeader(ByteArray(0)))

        assertTrue(FileFormatValidator.isSystemJunkEntry("__MACOSX/._001.jpg"))
        assertTrue(FileFormatValidator.isSystemJunkEntry(".DS_Store"))
        assertTrue(FileFormatValidator.isSystemJunkEntry("../outside.png"))
        assertFalse(FileFormatValidator.isSupportedImageName("__MACOSX/page1.png"))
        assertTrue(FileFormatValidator.isSupportedImageName("chapter_01/page_01.webp"))
        assertTrue(FileFormatValidator.isArchiveName("volume_01.cbz"))
        assertTrue(FileFormatValidator.isArchiveName("volume_01.zip"))
        assertTrue(FileFormatValidator.isCbzName("volume_01.zip"))
        assertTrue(FileFormatValidator.isPdfName("chapter_01.pdf"))
        assertEquals(SupportedLocalFileType.CBZ, FileFormatValidator.classifyByExtension("volume_01.zip"))
        assertEquals(SupportedLocalFileType.PDF, FileFormatValidator.classifyByExtension("chapter_01.pdf"))
        assertEquals("application/zip", FileFormatValidator.mimeTypeForFilename("volume_01.zip"))
        assertEquals("application/pdf", FileFormatValidator.mimeTypeForFilename("chapter_01.pdf"))
    }

    @Test
    fun `ComicInfoMetadataParser extracts XML tags and handles malformed XML gracefully`() {
        val validXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <ComicInfo>
                <Series>Chronicles of Mist</Series>
                <Title>The Glass Meridian</Title>
                <Number>12.5</Number>
                <Writer>Haruka Takeda</Writer>
                <Summary>Airship expedition notes.</Summary>
                <Genre>Adventure, Steampunk</Genre>
                <PageCount>24</PageCount>
            </ComicInfo>
        """.trimIndent()

        val parsed = ComicInfoMetadataParser.parse(ByteArrayInputStream(validXml.toByteArray()))
        assertNotNull(parsed)
        assertEquals("Chronicles of Mist", parsed?.series)
        assertEquals("The Glass Meridian", parsed?.title)
        assertEquals(12.5, parsed?.number ?: 0.0, 0.001)
        assertEquals("Haruka Takeda", parsed?.writer)
        assertEquals(listOf("Adventure", "Steampunk"), parsed?.genres)
        assertEquals(24, parsed?.pageCount)

        // Malformed XML must never throw — returns null cleanly
        val brokenXml = "<ComicInfo><Series>Unclosed"
        assertNull(ComicInfoMetadataParser.parse(ByteArrayInputStream(brokenXml.toByteArray())))

        // Filename fallback inference for .cbz and .zip
        val inferred = ComicInfoMetadataParser.inferFromDisplayName(
            "[Mio Sakurai] Lanterns Over Kamo - Ch. 04.cbz"
        )
        assertEquals("Mio Sakurai", inferred.author)
        assertEquals("Lanterns Over Kamo", inferred.seriesTitle)
        assertEquals(4.0, inferred.chapterNumber ?: 0.0, 0.001)

        val zipInferred = ComicInfoMetadataParser.inferFromDisplayName(
            "[Mio Sakurai] Lanterns Over Kamo - Ch. 05.zip"
        )
        assertEquals("Mio Sakurai", zipInferred.author)
        assertEquals("Lanterns Over Kamo", zipInferred.seriesTitle)
        assertEquals(5.0, zipInferred.chapterNumber ?: 0.0, 0.001)
    }
}
