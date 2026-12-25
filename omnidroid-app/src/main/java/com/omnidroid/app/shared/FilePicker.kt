package com.omnidroid.app.shared

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import com.omnidroid.R
import timber.log.Timber

/** Opens Android's file picker for any type of file, or says that this device, such as some TVs, has none. */
fun launchFilePicker(
    context: Context,
    picker: ActivityResultLauncher<Array<String>>,
) {
    try {
        picker.launch(arrayOf("*/*"))
    } catch (error: ActivityNotFoundException) {
        Timber.w(error, "No document picker")
        Toast.makeText(context, R.string.file_picker_missing, Toast.LENGTH_LONG).show()
    }
}
