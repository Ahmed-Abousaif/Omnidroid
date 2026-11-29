package com.omnidroid.app.testing

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Base64
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.mobile.feature.coversearch.CoverImageSearchActivity
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicReference

class OnlineCoverPickerTest {
    @get:Rule val compose = createAndroidComposeRule<LibraryStressActivity>()

    @Test fun googleSearchOpensAndASelectedImageIsPreviewedAndSavedWithoutChangingTheTitle() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = compose.activity.applicationContext
        val dao = (context as OmnidroidApplication).retrogradeDb.gameDao()
        val game = Game(id = -915301, fileName = "online-fixture.nes", fileUri = "file:///workflow/online-fixture.nes",
            title = "Online cover test fixture", systemId = "nes", developer = null, coverFrontUrl = null, lastIndexedAt = 0)
        runBlocking { dao.insert(listOf(game)) }
        val scenario = ActivityScenario.launch<CoverImageSearchActivity>(CoverImageSearchActivity.intent(context, game, "NES box art"))
        try {
            var web: WebView? = null
            fun find(view: View): WebView? {
                if (view is WebView) return view
                if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
                return null
            }
            compose.waitUntil(15_000) { scenario.onActivity { web = find(it.window.decorView) }; web != null }
            val url = AtomicReference("")
            scenario.onActivity { url.set(web!!.url.orEmpty()) }
            assertTrue("Real picker must start Google Images", url.get().startsWith("https://www.google.com/search"))

            // A deterministic, generated cover exercises Android hit-testing and the full image-save
            // workflow without making the test depend on Google's changing results or copyrighted art.
            val image = Bitmap.createBitmap(80, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.CYAN) }
            val bytes = ByteArrayOutputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it); it.toByteArray() }
            image.recycle()
            val source = "data:image/png;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
            scenario.onActivity { web!!.loadDataWithBaseURL("https://www.google.com/", "<html><body><img id='cover' width='200' height='240' src='$source'></body></html>", "text/html", "utf-8", null) }
            val coordinates = AtomicReference<String?>(null)
            compose.waitUntil(10_000) {
                scenario.onActivity { web!!.evaluateJavascript("(function(){var i=document.getElementById('cover');if(!i)return null;var r=i.getBoundingClientRect();return JSON.stringify({x:r.x+r.width/2,y:r.y+r.height/2,w:innerWidth})})()") { coordinates.set(it) } }
                coordinates.get()?.let { it != "null" } == true
            }
            val decoded = org.json.JSONTokener(coordinates.get()).nextValue() as String
            val point = JSONObject(decoded)
            val location = IntArray(2)
            var scale = 1f
            scenario.onActivity { web!!.getLocationOnScreen(location); scale = web!!.width / point.getDouble("w").toFloat() }
            val x = location[0] + point.getDouble("x").toFloat() * scale
            val y = location[1] + point.getDouble("y").toFloat() * scale
            val time = SystemClock.uptimeMillis()
            instrumentation.sendPointerSync(MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, y, 0))
            SystemClock.sleep(1100)
            instrumentation.sendPointerSync(MotionEvent.obtain(time, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0))
            compose.waitUntil(15_000) { compose.onAllNodesWithText("Use this cover?").fetchSemanticsNodes().isNotEmpty() }
            instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
                File(context.getExternalFilesDir(null), "workflow-online-picker.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
            compose.onNodeWithText("Use cover").performClick()
            compose.waitUntil(10_000) { runBlocking { dao.selectById(game.id)?.customCoverPath != null } }
            val saved = runBlocking { dao.selectById(game.id) }!!
            assertEquals(game.title, saved.title)
            assertEquals("user", saved.customCoverOrigin)
            assertTrue(File(saved.customCoverPath!!.substringBefore('?')).isFile)
        } finally {
            scenario.close()
            runBlocking {
                dao.selectById(game.id)?.customCoverPath?.let { File(it.substringBefore('?')).delete() }
                dao.delete(listOf(game))
            }
        }
    }
}
