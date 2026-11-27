package com.mangaflow.app

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class Phase4EndToEndUiTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `imported local CBZ manga appears in Library and opens through Manga Detail into Reader`() {
        val app = composeRule.activity.application as MangaFlowApplication
        val testContainer = DefaultAppContainer(
            context = app,
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
        app.container = testContainer

        try {
            val cbzFile = File(tempFolder.root, "Harbor_Lights_Ch1.cbz")
            val pngBytes = ByteArrayOutputStream().also { out ->
                val bmp = Bitmap.createBitmap(100, 150, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.rgb(30, 110, 150))
                bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
                bmp.recycle()
            }.toByteArray()

            ZipOutputStream(FileOutputStream(cbzFile)).use { zip ->
                zip.putNextEntry(ZipEntry("ComicInfo.xml"))
                zip.write(
                    """
                    <ComicInfo>
                        <Series>Harbor Lights</Series>
                        <Title>Chapter 1 — Dawn Bell</Title>
                        <Number>1</Number>
                        <Writer>Sora Aoki</Writer>
                    </ComicInfo>
                    """.trimIndent().toByteArray()
                )
                zip.closeEntry()
                repeat(3) { idx ->
                    zip.putNextEntry(ZipEntry("page_${idx + 1}.png"))
                    zip.write(pngBytes)
                    zip.closeEntry()
                }
            }

            runBlocking {
                testContainer.localImportRepository.importDocuments(listOf(Uri.fromFile(cbzFile)))
            }

            // 1. Navigate to Library tab and verify Import FAB & imported manga card appear
            composeRule.onNodeWithTag("nav_tab_library").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Harbor Lights").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Harbor Lights").assertIsDisplayed()
            composeRule.onNodeWithTag("library_import_fab").assertIsDisplayed()

            // Verify Import Picker Dialog opens and closes cleanly
            composeRule.onNodeWithTag("library_import_fab").performClick()
            composeRule.onNodeWithTag("local_import_dialog").assertIsDisplayed()
            composeRule.onNodeWithText("Cancel").performClick()

            // 2. Open imported manga in Manga Detail screen
            composeRule.onNodeWithText("Harbor Lights").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Chapter 1 — Dawn Bell").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Sora Aoki").assertIsDisplayed()
            composeRule.onNodeWithText("Chapter 1 — Dawn Bell").assertIsDisplayed()

            // 3. Open chapter in Reader screen and verify real streamed page count & progress save
            composeRule.onNodeWithTag("detail_open_reader_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Page 1 / 3").fetchSemanticsNodes().isNotEmpty()
            }

            // Switch to Single page mode, verify page 1 renders, then advance to page 2
            composeRule.onNodeWithTag("reader_mode_chip_single_page").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("reader_rendered_page_1", useUnmergedTree = true)
                .assertIsDisplayed()
            composeRule.onNodeWithTag("reader_next_page_button").performClick()
            composeRule.onNodeWithText("Page 2 / 3").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_rendered_page_2", useUnmergedTree = true)
                .assertIsDisplayed()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                runBlocking {
                    val mangaId = testContainer.mangaRepository.getMangaIdBySourceKey(
                        "LOCAL",
                        "local-series:harbor lights"
                    ) ?: return@runBlocking false
                    val ch = testContainer.chapterRepository.observeChaptersForManga(mangaId)
                        .first()
                        .firstOrNull() ?: return@runBlocking false
                    testContainer.readingProgressRepository.getProgressForChapter(ch.id)?.currentPage == 2
                }
            }

            val savedChapterProgress = runBlocking {
                val mangaId = testContainer.mangaRepository.getMangaIdBySourceKey(
                    "LOCAL",
                    "local-series:harbor lights"
                )!!
                val ch = testContainer.chapterRepository.observeChaptersForManga(mangaId)
                    .first()
                    .single()
                testContainer.readingProgressRepository.getProgressForChapter(ch.id)
            }
            assertEquals(2, savedChapterProgress?.currentPage)
            assertEquals(3, savedChapterProgress?.totalPages)
        } finally {
            composeRule.activityRule.scenario.close()
            testContainer.database.close()
        }
    }
}
