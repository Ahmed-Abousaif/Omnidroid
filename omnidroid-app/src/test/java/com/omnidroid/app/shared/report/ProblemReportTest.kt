package com.omnidroid.app.shared.report

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ProblemReportTest {
    @Test
    fun logLosesPathsAccountsAndSecretsButKeepsTheError() {
        val cases =
            mapOf(
                "Cannot open content://com.android.externalstorage/tree/primary%3ARoms/My%20Game.iso" to "Cannot open <file>",
                "ENOENT: /storage/emulated/0/My Games/Game (USA).iso: open failed" to "ENOENT: <path>: open failed",
                "GET https://api.example.com/v1/list?key=abc&user=me failed" to
                    "GET https://api.example.com/v1/list?<removed> failed",
                "#01 pc 0012 /data/app/x==/lib/arm64/libcore.so (run+12)" to
                    "#01 pc 0012 /data/app/x==/lib/arm64/libcore.so (run+12)",
                "signed in as some.one@example.com" to "signed in as <email>",
                "Authorization: Bearer abcdef.123456" to "Authorization: Bearer <removed>",
                "access_token=abc123 next" to "access_token=<removed> next",
                "connect 192.168.1.20 failed" to "connect <address> failed",
                "Fatal signal 11 (SIGSEGV), code 1, fault addr 0x0" to "Fatal signal 11 (SIGSEGV), code 1, fault addr 0x0",
            )
        cases.forEach { (line, expected) -> assertEquals(expected, LogScrubber.scrub(line)) }
    }

    @Test
    fun longLogKeepsItsWholeLastLines() {
        assertEquals("second\nthird", "first\nsecond\nthird".takeLastLines(14))
        assertEquals("short", "short".takeLastLines(14))
    }

    @Test
    fun sendsWhatThePreviewShowsAndReturnsTheCode() =
        runBlocking {
            var sent = ""
            val reporter = ProblemReporter(client(200, """{"id":"K7M2QX"}""") { sent = it }, "https://site.test")
            assertEquals("K7M2QX", reporter.send(report))
            assertTrue(sent.contains("\"log\":\"line one\""))
            assertFalse("Empty fields are left out", sent.contains("\"game\""))
            assertTrue(report.preview().contains("line one"))
        }

    @Test(expected = IOException::class)
    fun refusedReportFails() {
        runBlocking { ProblemReporter(client(429, "{}") {}, "https://site.test").send(report) }
    }

    private val report =
        ProblemReport(app = "4.0.0", device = "Device", android = "15", cpu = "arm64", memoryMb = 8, log = "line one")

    private fun client(
        code: Int,
        body: String,
        onSent: (String) -> Unit,
    ) = OkHttpClient
        .Builder()
        .addInterceptor { chain ->
            val request = chain.request()
            assertEquals("https://site.test/api/reports", request.url.toString())
            onSent(Buffer().also { request.body!!.writeTo(it) }.readUtf8())
            Response
                .Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
}
