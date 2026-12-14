package com.omnidroid.app.shared.game

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogAction
import com.omnidroid.app.mobile.shared.compose.dialog.showOmnidroidDialog
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import kotlinx.coroutines.CompletableDeferred

/**
 * Asks for the microphone the first time a console that has one is played. The emulator reads the
 * permission when it loads, so this comes before that. Create it before the activity starts.
 */
class MicrophoneAccess(private val activity: ComponentActivity) {
    private var answer: CompletableDeferred<Unit>? = null

    private val request =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { answer?.complete(Unit) }

    /** Returns once there is nothing left to ask. The game starts whatever the answer. */
    suspend fun askOnce(config: SystemCoreConfig) {
        val preferences = SharedPreferencesHelper.getSharedPreferences(activity)
        if (!config.supportsMicrophone ||
            isGranted(activity) ||
            !activity.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE) ||
            preferences.getBoolean(KEY_ASKED, false)
        ) {
            return
        }
        preferences.edit { putBoolean(KEY_ASKED, true) }

        val answer = CompletableDeferred<Unit>().also { answer = it }
        var allowed = false
        showOmnidroidDialog(
            activity = activity,
            title = activity.getString(R.string.game_microphone_title),
            message = activity.getString(R.string.game_microphone_message),
            forceDark = true,
            onDismiss = { if (!allowed) answer.complete(Unit) },
            actions =
                listOf(
                    OmnidroidDialogAction(activity.getString(R.string.game_microphone_decline), DialogActionRole.Cancel),
                    OmnidroidDialogAction(activity.getString(R.string.game_microphone_allow)) {
                        allowed = true
                        request.launch(Manifest.permission.RECORD_AUDIO)
                    },
                ),
        )
        answer.await()
    }

    companion object {
        private const val KEY_ASKED = "game_microphone_asked"

        fun isGranted(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
    }
}
