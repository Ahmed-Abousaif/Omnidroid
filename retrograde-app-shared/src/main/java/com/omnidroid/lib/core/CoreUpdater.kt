package com.omnidroid.lib.core

import android.content.Context
import com.omnidroid.lib.library.CoreID
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Streaming
import retrofit2.http.Url

data class CoreDownloadProgress(
    val coreID: CoreID,
    val downloadedBytes: Long,
    val totalBytes: Long,
)

interface CoreUpdater {
    /**
     * Brings [coreIDs] and their support files up to date. One core failing does not stop the others;
     * the first failure is thrown at the end.
     */
    suspend fun downloadCores(
        context: Context,
        coreIDs: List<CoreID>,
        onProgress: (CoreDownloadProgress) -> Unit = {},
    )

    /**
     * Deletes downloaded core binaries for [coreIDs]. Bundled (APK-packaged) natives are never
     * removed. Callers must ensure the core is not still required by another installed console.
     */
    suspend fun uninstallCores(
        context: Context,
        coreIDs: List<CoreID>,
    )

    suspend fun refreshAssets(context: Context, coreIDs: List<CoreID>)

    suspend fun removeAssets(context: Context, coreIDs: List<CoreID>)

    interface CoreManagerApi {
        @GET
        @Streaming
        suspend fun downloadFile(
            @Url url: String,
        ): Response<ResponseBody>

        @GET
        @Streaming
        suspend fun downloadZip(
            @Url url: String,
        ): Response<ResponseBody>
    }
}
