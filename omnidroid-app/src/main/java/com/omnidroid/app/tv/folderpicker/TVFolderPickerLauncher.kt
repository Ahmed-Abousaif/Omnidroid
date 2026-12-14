package com.omnidroid.app.tv.folderpicker

import java.io.File
import com.omnidroid.lib.storage.GamesFolders
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.omnidroid.R
import com.omnidroid.app.shared.ImmersiveActivity
import com.omnidroid.app.shared.library.LibraryIndexScheduler

class TVFolderPickerLauncher : ImmersiveActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            startActivityForResult(Intent(this, TVFolderPickerActivity::class.java), REQUEST_CODE_PICK_FOLDER)
        }
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        resultData: Intent?,
    ) {
        super.onActivityResult(requestCode, resultCode, resultData)

        if (requestCode == REQUEST_CODE_PICK_FOLDER && resultCode == Activity.RESULT_OK) {
            resultData?.getStringExtra(TVFolderPickerActivity.RESULT_DIRECTORY_PATH)?.let {
                GamesFolders(this).addDirectory(File(it))
            }

            startLibraryIndexWork()
        }
        finish()
    }

    private fun startLibraryIndexWork() {
        LibraryIndexScheduler.scheduleLibrarySync(applicationContext)
    }

    companion object {
        private const val REQUEST_CODE_PICK_FOLDER = 1

        fun pickFolder(context: Context) {
            context.startActivity(Intent(context, TVFolderPickerLauncher::class.java))
        }
    }
}
