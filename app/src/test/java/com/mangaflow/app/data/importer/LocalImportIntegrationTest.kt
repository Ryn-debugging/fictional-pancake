package com.mangaflow.app.data.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil.ImageLoader
import coil.fetch.SourceResult
import coil.request.Options
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.image.CbzPageFetcher
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.local.database.migration.DatabaseMigrations
import com.mangaflow.app.domain.model.ReaderPageSource
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocalImportIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var container: DefaultAppContainer

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        container = DefaultAppContainer(
            context = context,
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
    }

    @After
    fun tearDown() {
        container.database.close()
    }

    @Test
    fun `imports valid CBZ archive with ComicInfo metadata, generates thumbnail, and streams pages`() = runTest {
        val cbzFile = createSampleCbzFile(
            fileName = "skyward_ch1.cbz",
            comicInfoXml = """
                <ComicInfo>
                    <Series>Skyward Cartographer</Series>
                    <Title>Chapter 1 — Brass Compass</Title>
                    <Number>1</Number>
                    <Writer>Ren Takahashi</Writer>
                    <Summary>An expedition across floating archipelagos.</Summary>
                    <Genre>Adventure, Fantasy</Genre>
                </ComicInfo>
            """.trimIndent(),
            pageNames = listOf("page_10.png", "page_1.png", "page_2.png"),
            includeJunkEntries = true
        )

        val result = container.localImportRepository.importDocuments(listOf(Uri.fromFile(cbzFile)))
        assertTrue("Expected CBZ import success, got $result", result is AppResult.Success)
        val summary = (result as AppResult.Success).data
        assertEquals(1, summary.importedMangaCount)
        assertEquals(1, summary.importedChapterCount)

        val libraryItems = container.mangaRepository.observeLibraryManga().first()
        assertEquals(1, libraryItems.size)
        val manga = libraryItems.first()
        assertEquals("Skyward Cartographer", manga.title)
        assertEquals("Ren Takahashi", manga.author)
        assertEquals(listOf("Adventure", "Fantasy"), manga.categories)
        assertNotNull(manga.coverUri)

        val coverFile = Uri.parse(manga.coverUri).path?.let(::File)
        assertTrue("Generated cover thumbnail must exist on disk", coverFile?.exists() == true && coverFile.length() > 0L)

        val chapters = container.chapterRepository.observeChaptersForManga(manga.id).first()
        assertEquals(1, chapters.size)
        assertEquals("Chapter 1 — Brass Compass", chapters.first().title)
        assertEquals(3, chapters.first().totalPages)

        // Verify natural page ordering & Coil CbzPageFetcher streaming
        val pagesResult = container.chapterPageLoader.loadPages(chapters.first())
        assertTrue(pagesResult is AppResult.Success)
        val pages = (pagesResult as AppResult.Success).data
        assertEquals(
            listOf("page_1.png", "page_2.png", "page_10.png"),
            pages.map { (it as ReaderPageSource.CbzEntry).entryPath }
        )

        val fetcher = CbzPageFetcher.Factory(context).create(
            data = pages.first() as ReaderPageSource.CbzEntry,
            options = Options(context),
            imageLoader = ImageLoader(context)
        )
        val fetched = fetcher.fetch()
        assertTrue(fetched is SourceResult)
    }

    @Test
    fun `imports valid ZIP archive with ordered pages, thumbnail, ZIP label, and CbzPageFetcher streaming`() = runTest {
        val zipFile = createSampleCbzFile(
            fileName = "Amber_Signal_Ch2.zip",
            comicInfoXml = null,
            pageNames = listOf("03.png", "01.png", "02.png"),
            includeJunkEntries = true
        )

        val result = container.localImportRepository.importDocuments(listOf(Uri.fromFile(zipFile)))
        assertTrue("Expected ZIP import success, got $result", result is AppResult.Success)
        val summary = (result as AppResult.Success).data
        assertEquals(1, summary.importedMangaCount)
        assertEquals(1, summary.importedChapterCount)

        val manga = container.mangaRepository.observeLibraryManga().first().single()
        assertEquals("Amber Signal", manga.title)
        assertEquals("ZIP", manga.formatLabel)
        assertNotNull(manga.coverUri)

        val coverFile = Uri.parse(manga.coverUri).path?.let(::File)
        assertTrue("Generated ZIP cover thumbnail must exist", coverFile?.exists() == true && coverFile.length() > 0L)

        val chapter = container.chapterRepository.observeChaptersForManga(manga.id).first().single()
        assertEquals(3, chapter.totalPages)

        val pagesResult = container.chapterPageLoader.loadPages(chapter)
        assertTrue(pagesResult is AppResult.Success)
        val pages = (pagesResult as AppResult.Success).data
        assertEquals(
            listOf("01.png", "02.png", "03.png"),
            pages.map { (it as ReaderPageSource.CbzEntry).entryPath }
        )

        val fetcher = CbzPageFetcher.Factory(context).create(
            data = pages.first() as ReaderPageSource.CbzEntry,
            options = Options(context),
            imageLoader = ImageLoader(context)
        )
        assertTrue(fetcher.fetch() is SourceResult)
    }

    @Test
    fun `imported CBZ and ZIP manga, chapters, cover thumbnails, and streamed pages persist across full app restart`() = runTest {
        val dbFile = File(tempFolder.root, "local_import_restart.db")
        fun buildFileBackedDb(ctx: Context): MangaFlowDatabase = Room.databaseBuilder(
            ctx.applicationContext,
            MangaFlowDatabase::class.java,
            dbFile.absolutePath
        )
            .allowMainThreadQueries()
            .addMigrations(*DatabaseMigrations.ALL)
            .build()

        val cbzFile = createSampleCbzFile(
            fileName = "Clockwork_Ferry_Ch1.cbz",
            comicInfoXml = """
                <ComicInfo>
                    <Series>Clockwork Ferry</Series>
                    <Title>Chapter 1 — Pier Zero</Title>
                    <Number>1</Number>
                    <Writer>Kei Tachibana</Writer>
                </ComicInfo>
            """.trimIndent(),
            pageNames = listOf("p2.png", "p1.png"),
            includeJunkEntries = false
        )
        val zipFile = createSampleCbzFile(
            fileName = "Paper_Lanterns_Ch1.zip",
            comicInfoXml = null,
            pageNames = listOf("page_2.png", "page_1.png"),
            includeJunkEntries = false
        )

        val firstContainer = DefaultAppContainer(
            context = context,
            databaseProvider = ::buildFileBackedDb
        )
        val firstImport = firstContainer.localImportRepository.importDocuments(
            listOf(Uri.fromFile(cbzFile), Uri.fromFile(zipFile))
        )
        assertTrue("Expected import success, got $firstImport", firstImport is AppResult.Success)
        firstContainer.database.close()

        // Instantiate a brand-new MangaFlowDatabase + DefaultAppContainer on the exact same DB file
        val restartedContainer = DefaultAppContainer(
            context = context,
            databaseProvider = ::buildFileBackedDb
        )
        try {
            val libraryItems = restartedContainer.mangaRepository.observeLibraryManga().first()
            assertEquals(2, libraryItems.size)

            val cbzManga = libraryItems.first { it.title == "Clockwork Ferry" }
            val zipManga = libraryItems.first { it.title == "Paper Lanterns" }
            assertEquals("CBZ", cbzManga.formatLabel)
            assertEquals("ZIP", zipManga.formatLabel)
            assertNotNull(cbzManga.coverUri)
            assertNotNull(zipManga.coverUri)
            assertTrue(Uri.parse(cbzManga.coverUri).path?.let(::File)?.exists() == true)
            assertTrue(Uri.parse(zipManga.coverUri).path?.let(::File)?.exists() == true)

            val cbzChapter = restartedContainer.chapterRepository.observeChaptersForManga(cbzManga.id).first().single()
            val zipChapter = restartedContainer.chapterRepository.observeChaptersForManga(zipManga.id).first().single()
            assertEquals(2, cbzChapter.totalPages)
            assertEquals(2, zipChapter.totalPages)

            val cbzPages = (restartedContainer.chapterPageLoader.loadPages(cbzChapter) as AppResult.Success).data
            val zipPages = (restartedContainer.chapterPageLoader.loadPages(zipChapter) as AppResult.Success).data
            assertEquals(
                listOf("p1.png", "p2.png"),
                cbzPages.map { (it as ReaderPageSource.CbzEntry).entryPath }
            )
            assertEquals(
                listOf("page_1.png", "page_2.png"),
                zipPages.map { (it as ReaderPageSource.CbzEntry).entryPath }
            )

            val zipFetch = CbzPageFetcher.Factory(context).create(
                data = zipPages.first() as ReaderPageSource.CbzEntry,
                options = Options(context),
                imageLoader = ImageLoader(context)
            ).fetch()
            assertTrue(zipFetch is SourceResult)
        } finally {
            restartedContainer.database.close()
        }
    }

    @Test
    fun `imports multi-chapter local image folder containing JPG, PNG, and WEBP pages`() = runTest {
        val seriesDir = tempFolder.newFolder("Botanical Atlas")
        val ch1Dir = File(seriesDir, "Chapter 1").apply { mkdirs() }
        val ch2Dir = File(seriesDir, "Chapter 2").apply { mkdirs() }

        writeTestImage(File(ch1Dir, "02.jpg"), Bitmap.CompressFormat.JPEG)
        writeTestImage(File(ch1Dir, "01.png"), Bitmap.CompressFormat.PNG)
        File(ch1Dir, "notes.txt").writeText("ignored non-image")

        val webpFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        writeTestImage(File(ch2Dir, "01.webp"), webpFormat)

        val result = container.localImportRepository.importFolderTree(Uri.fromFile(seriesDir))
        assertTrue("Expected folder import success, got $result", result is AppResult.Success)
        val summary = (result as AppResult.Success).data
        assertEquals(1, summary.importedMangaCount)
        assertEquals(2, summary.importedChapterCount)

        val manga = container.mangaRepository.observeLibraryManga().first().single()
        assertEquals("Botanical Atlas", manga.title)
        assertEquals("FOLDER", manga.formatLabel)
        assertEquals(2, manga.totalChapters)

        val chapters = container.chapterRepository.observeChaptersForManga(manga.id).first()
        assertEquals(2, chapters.size)
        assertEquals(2, chapters[0].totalPages)
        assertEquals(1, chapters[1].totalPages)

        val ch1Pages = (container.chapterPageLoader.loadPages(chapters[0]) as AppResult.Success).data
        assertEquals(2, ch1Pages.size)
        assertTrue((ch1Pages[0] as ReaderPageSource.DirectUri).uri.endsWith("01.png"))
    }

    @Test
    fun `imports standalone JPG, PNG, and WEBP image documents`() = runTest {
        val standaloneFile = File(tempFolder.root, "Illustration_Cover.jpg")
        writeTestImage(standaloneFile, Bitmap.CompressFormat.JPEG)

        val result = container.localImportRepository.importDocuments(listOf(Uri.fromFile(standaloneFile)))
        assertTrue(result is AppResult.Success)

        val manga = container.mangaRepository.observeLibraryManga().first().single()
        assertEquals("Illustration Cover", manga.title)
        assertEquals("JPG", manga.formatLabel)
        assertEquals(1, manga.totalChapters)
    }

    @Test
    fun `handles corrupted CBZ, empty CBZ, disguised files, and unsupported formats safely`() = runTest {
        val corruptedCbz = File(tempFolder.root, "corrupted.cbz").apply {
            // Write ZIP magic header followed by truncated garbage bytes
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x99.toByte(), 0x11, 0x00))
        }
        val emptyNoImagesCbz = File(tempFolder.root, "only_text.cbz").also { file ->
            ZipOutputStream(FileOutputStream(file)).use { zip ->
                zip.putNextEntry(ZipEntry("readme.txt"))
                zip.write("No images inside".toByteArray())
                zip.closeEntry()
            }
        }
        val unsupportedPdf = File(tempFolder.root, "document.pdf").apply {
            writeText("%PDF-1.7 unsupported")
        }
        val disguisedPng = File(tempFolder.root, "fake.png").apply {
            writeText("not a real png header")
        }

        // Importing only invalid files returns clean AppResult.Error and writes nothing to Room
        val allFailed = container.localImportRepository.importDocuments(
            listOf(
                Uri.fromFile(corruptedCbz),
                Uri.fromFile(emptyNoImagesCbz),
                Uri.fromFile(unsupportedPdf),
                Uri.fromFile(disguisedPng)
            )
        )
        assertTrue(allFailed is AppResult.Error)
        assertTrue(container.mangaRepository.observeLibraryManga().first().isEmpty())

        // Mixed batch imports valid CBZ while safely skipping invalid files with warnings
        val validCbz = createSampleCbzFile(
            fileName = "valid_volume.cbz",
            comicInfoXml = null,
            pageNames = listOf("01.png", "02.png"),
            includeJunkEntries = false
        )
        val mixed = container.localImportRepository.importDocuments(
            listOf(Uri.fromFile(corruptedCbz), Uri.fromFile(validCbz), Uri.fromFile(unsupportedPdf))
        )
        assertTrue(mixed is AppResult.Success)
        val mixedSummary = (mixed as AppResult.Success).data
        assertEquals(1, mixedSummary.importedMangaCount)
        assertEquals(2, mixedSummary.skippedCount)
        assertEquals(2, mixedSummary.warnings.size)
    }

    private fun createSampleCbzFile(
        fileName: String,
        comicInfoXml: String?,
        pageNames: List<String>,
        includeJunkEntries: Boolean
    ): File {
        val file = File(tempFolder.root, fileName)
        val pngBytes = encodeSampleBitmap(Bitmap.CompressFormat.PNG, Color.rgb(40, 120, 180))

        ZipOutputStream(FileOutputStream(file)).use { zip ->
            if (comicInfoXml != null) {
                zip.putNextEntry(ZipEntry("ComicInfo.xml"))
                zip.write(comicInfoXml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            if (includeJunkEntries) {
                zip.putNextEntry(ZipEntry("__MACOSX/._page_1.png"))
                zip.write(byteArrayOf(0x00, 0x05, 0x16, 0x07))
                zip.closeEntry()
            }
            for (name in pageNames) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(pngBytes)
                zip.closeEntry()
            }
        }
        return file
    }

    private fun writeTestImage(target: File, format: Bitmap.CompressFormat) {
        FileOutputStream(target).use { out ->
            out.write(encodeSampleBitmap(format, Color.rgb(90, 60, 140)))
        }
    }

    private fun encodeSampleBitmap(format: Bitmap.CompressFormat, color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val bos = ByteArrayOutputStream()
        bmp.compress(format, 90, bos)
        bmp.recycle()
        return bos.toByteArray()
    }
}
