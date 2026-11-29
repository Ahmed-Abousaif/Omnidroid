package com.omnidroid.app.testing

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelStore
import com.omnidroid.app.mobile.feature.main.CoverSearchDialog
import com.omnidroid.app.mobile.feature.gamemenu.GameMenuRequest
import com.omnidroid.app.mobile.feature.gamemenu.cheats.GameMenuCheatsScreen
import com.omnidroid.app.mobile.feature.gamemenu.cheats.GameMenuCheatsViewModel
import com.omnidroid.app.mobile.shared.compose.ui.AppTheme
import com.omnidroid.app.shared.cheats.Cheat
import com.omnidroid.app.shared.cheats.CheatsStore
import com.omnidroid.app.shared.covers.CoverCacheStore
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.metadata.libretrodb.CoverSearcher
import com.omnidroid.metadata.libretrodb.db.LibretroDBManager
import com.omnidroid.touchinput.radial.sensors.TiltConfiguration
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

/** Real Android UI, generated artwork and isolated synthetic metadata rows; no game assets. */
class ArcaduneInspiredWorkflowTest {
    @get:Rule val compose = createAndroidComposeRule<LibraryStressActivity>()
    private val prefix = "OmnidroidWorkflowFixture"
    private fun game() = Game(id = -915000, fileName = "$prefix.nes", fileUri = "file:///workflow/$prefix.nes",
        title = prefix, systemId = "nes", developer = null, coverFrontUrl = null, lastIndexedAt = 0L)

    @Test fun coverDialogPortrait() = coverDialog(false)
    @Test fun coverDialogLandscape() = coverDialog(true)

    private fun coverDialog(landscape: Boolean) {
        compose.runOnUiThread { compose.activity.requestedOrientation =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        compose.waitUntil(10_000) { (compose.activity.resources.configuration.orientation == 2) == landscape }
        val context = compose.activity.applicationContext
        val manager = LibretroDBManager(context)
        val searcher = CoverSearcher(manager)
        val ids = (0..7).map { -915100 - it }
        try {
            runBlocking {
                ids.forEachIndexed { i, id ->
                    manager.dbInstance.openHelper.writableDatabase.execSQL(
                        "INSERT OR REPLACE INTO games(id,name,system,rawName,normalizedName,thumbnailPath) VALUES(?,?,?,?,?,?)",
                        arrayOf<Any>(id, "$prefix $i", "nes", "$prefix $i", "$prefix $i".lowercase(), "Named_Boxarts/$prefix $i.png"),
                    )
                }
                val bitmap = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).apply {
                    drawColor(Color.rgb(28, 60, 74))
                    drawText("TEST", 12f, 80f, Paint().apply { color = Color.WHITE; textSize = 28f })
                }
                val bytes = ByteArrayOutputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it); it.toByteArray() }
                bitmap.recycle()
                val client = OkHttpClient.Builder().addInterceptor { chain ->
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body(bytes.toResponseBody()).build()
                }.build()
                val cache = CoverCacheStore(context, client)
                searcher.search("nes", prefix).forEach { assertNotNull(cache.ensureGrid(0, it.coverUrl)) }
            }
            compose.setContent { AppTheme { CoverSearchDialog(game(), searcher, {}, {}, {}) } }
            compose.waitUntil(20_000) { compose.onAllNodesWithTag("cover-match-thumbnail", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            val field = compose.onNodeWithTag("cover-match-query").fetchSemanticsNode().boundsInRoot
            val igdb = compose.onNodeWithTag("cover-search-igdb").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val online = compose.onNodeWithTag("cover-search-online").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val density = compose.activity.resources.displayMetrics.density
            assertEquals(igdb.width, online.width, 1f)
            assertEquals(field.left, igdb.left, 1f)
            assertEquals(field.right, online.right, 1f)
            assertTrue("Buttons must be adjacent", online.left - igdb.right <= 7 * density)
            screenshot("covers-${if (landscape) "landscape" else "portrait"}", true)
            assertTrue("Button gap is ${(igdb.top - field.bottom) / density} dp", igdb.top - field.bottom <= 9 * density)
            val thumb = compose.onAllNodesWithTag("cover-match-thumbnail", useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
            assertTrue("Covers remain compact", thumb.width <= 45 * density && thumb.height <= 61 * density)
            screenshot("covers-${if (landscape) "landscape" else "portrait"}", true)
            // Verify selecting a candidate opens the existing cover-only/full-match choice.
            compose.onNodeWithText("$prefix 0").performClick()
            compose.onNodeWithText(compose.activity.getString(com.omnidroid.R.string.game_match_apply_cover_only)).assertIsDisplayed()
        } finally {
            ids.forEach { manager.dbInstance.openHelper.writableDatabase.execSQL("DELETE FROM games WHERE id = ?", arrayOf(it)) }
            manager.dbInstance.close()
        }
    }

    @Test fun cheatEditorPersistsDisabledCodesAndEnforcesHardcoreUi() {
        val context = compose.activity.applicationContext
        val fixture = game()
        val store = CheatsStore(File(context.filesDir, "cheats"))
        store.save(fixture, listOf(Cheat("Infinite lives", "0000:09")))
        val request = GameMenuRequest(emptyList(), emptyList(), fixture, GameSystem.findById("nes").systemCoreConfigs.first(),
            true, true, 1, 0, 0, TiltConfiguration.Disabled, emptyList())
        val vm = GameMenuCheatsViewModel(context, request)
        val owner = ViewModelStore().apply { put("cheats", vm) }
        val hardcore = androidx.compose.runtime.mutableStateOf(false)
        try {
            compose.setContent { AppTheme { GameMenuCheatsScreen(vm, request, hardcore.value) } }
            compose.waitUntil(10_000) { !vm.state.value.busy }
            compose.onNodeWithText("Add code").performClick()
            compose.onNodeWithText("Code name").performTextInput("Extra health")
            compose.onNodeWithText("Code", substring = false).performTextInput("0001:20")
            compose.onNodeWithText("Save code").performClick()
            compose.waitUntil(10_000) { vm.state.value.cheats.size == 2 && !vm.state.value.busy }
            assertFalse(store.load(fixture).last().enabled)
            compose.onNodeWithText("Infinite lives").performScrollTo().performClick()
            compose.waitUntil(10_000) { vm.state.value.cheats.first().enabled && !vm.state.value.busy }
            assertTrue(store.load(fixture).first().enabled)
            screenshot("cheats", false)
            compose.runOnIdle { hardcore.value = true }
            compose.onNodeWithText("Add code").performScrollTo().assertIsNotEnabled()
        } finally { owner.clear(); store.save(fixture, emptyList()) }
    }

    @Test fun coverManagerSeparatesReadableAndBrokenLocalArtwork() {
        val context = compose.activity.applicationContext
        val database = androidx.room.Room.inMemoryDatabaseBuilder(context,
            com.omnidroid.lib.library.db.RetrogradeDatabase::class.java).build()
        val directory = File(context.cacheDir, "workflow-cover-manager").apply { mkdirs() }
        val readable = File(directory, "readable.png")
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        readable.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val broken = File(directory, "broken.png").apply { writeText("not an image") }
        runBlocking {
            database.gameDao().insert(listOf(
                game().copy(id = -915201, title = "Fixture readable", customCoverPath = readable.path),
                game().copy(id = -915202, fileUri = "file:///workflow/missing.nes", title = "Fixture missing"),
                game().copy(id = -915203, fileUri = "file:///workflow/broken.nes", title = "Fixture broken", customCoverPath = broken.path),
            ))
        }
        val vm = com.omnidroid.app.mobile.feature.covermanager.CoverManagerViewModel(context, database)
        val owner = ViewModelStore().apply { put("covers", vm) }
        val manager = LibretroDBManager(context)
        try {
            compose.setContent { AppTheme {
                com.omnidroid.app.mobile.feature.covermanager.CoverManagerScreen(vm, CoverSearcher(manager))
            } }
            compose.waitUntil(20_000) { vm.state.value.finished }
            assertEquals(setOf("Fixture missing", "Fixture broken"), vm.state.value.issues.map { it.game.title }.toSet())
            compose.onNodeWithText("Fixture missing").assertIsDisplayed()
            compose.onNodeWithText("Fixture broken").assertIsDisplayed()
            screenshot("cover-manager", false)
        } finally {
            owner.clear(); database.close(); manager.dbInstance.close()
            readable.delete(); broken.delete(); directory.delete()
        }
    }

    private fun screenshot(name: String, dialog: Boolean) {
        val bitmap = (if (dialog) compose.onNode(isDialog()) else compose.onRoot()).captureToImage().asAndroidBitmap()
        File(compose.activity.getExternalFilesDir(null), "workflow-$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
