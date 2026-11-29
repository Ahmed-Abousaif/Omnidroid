package com.omnidroid.app.mobile.feature.coversearch

import android.app.Application
import android.graphics.Bitmap
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE)
class OnlineCoverDownloadTest {
    private fun image(): ByteArray = ByteArrayOutputStream().use { output ->
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        bitmap.recycle()
        output.toByteArray()
    }
    private fun client(bytes: ByteArray) = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(bytes.toResponseBody("image/png".toMediaType())).build()
    }.build()

    @Test fun selectedHttpsImageWorksWithoutBroadeningTheAutomaticArtworkPolicy() {
        val bytes = image()
        val url = "https://user-selected-image.example/cover.png"
        assertArrayEquals(bytes, OnlineCoverDownload.fetch(url, client(bytes)))
        assertFalse(com.omnidroid.app.shared.covers.CoverUtils.isAllowedRemoteCoverUrl(url))
    }
    @Test fun googleInlineThumbnailsAreValidatedAsImages() {
        val bytes = image()
        val inline = "data:image/png;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        assertArrayEquals(bytes, OnlineCoverDownload.fetch(inline))
        assertTrue(runCatching { OnlineCoverDownload.fetch("data:image/png;base64,aGVsbG8=") }.isFailure)
    }
    @Test fun rejectsCleartextAndLocalFileSources() {
        assertTrue(runCatching { OnlineCoverDownload.fetch("http://images.example/cover.png") }.isFailure)
        assertTrue(runCatching { OnlineCoverDownload.fetch("file:///private/image.png") }.isFailure)
        assertTrue(runCatching { OnlineCoverDownload.fetch("content://private/image.png") }.isFailure)
    }
    @Test fun htmlAndOversizedBodiesCannotBecomeCustomCovers() {
        assertTrue(runCatching { OnlineCoverDownload.fetch("https://images.example/not-image", client("<html>denied</html>".toByteArray())) }.isFailure)
        assertTrue(runCatching { OnlineCoverDownload.fetch("https://images.example/too-large", client(ByteArray(10 * 1024 * 1024 + 1))) }.isFailure)
    }
}
