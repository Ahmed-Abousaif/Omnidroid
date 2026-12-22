package com.omnidroid.app.shared.settings

import com.omnidroid.lib.storage.GamesFolders
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.omnidroid.R
import com.omnidroid.app.shared.library.LibraryIndexScheduler
import com.omnidroid.app.tv.folderpicker.TVFolderPickerLauncher
import com.omnidroid.app.tv.shared.TVHelper
import com.omnidroid.app.utils.android.displayErrorDialog
import com.omnidroid.lib.android.RetrogradeActivity
import com.omnidroid.lib.storage.DirectoriesManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class StorageFrameworkPickerLauncher : RetrogradeActivity() {
    @Inject
    lateinit var directoriesManager: DirectoriesManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            val intent =
                Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                    this.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    // Only for deleting a game the player chose to delete.
                    this.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    this.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                    this.addFlags(Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                    this.putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                }
            try {
                startActivityForResult(intent, REQUEST_CODE_PICK_FOLDER)
            } catch (e: Exception) {
                showStorageAccessFrameworkNotSupportedDialog()
            }
        }
    }

    private fun showStorageAccessFrameworkNotSupportedDialog() {
        val message = getString(R.string.dialog_saf_not_found, directoriesManager.getInternalRomsDirectory())
        val actionLabel = getString(R.string.ok)
        displayErrorDialog(message, actionLabel) { finish() }
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        resultData: Intent?,
    ) {
        super.onActivityResult(requestCode, resultCode, resultData)

        if (requestCode == REQUEST_CODE_PICK_FOLDER && resultCode == Activity.RESULT_OK) {
            resultData?.data?.let { folder ->
                contentResolver.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                // Some storage is read-only. Games still work from there.
                runCatching {
                    contentResolver.takePersistableUriPermission(folder, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }
                GamesFolders(this).addTree(folder).forEach { GamesFolderAccess.release(this, it) }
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
            if (!TVHelper.isSAFSupported(context)) {
                TVFolderPickerLauncher.pickFolder(context)
                return
            }
            context.startActivity(Intent(context, StorageFrameworkPickerLauncher::class.java))
        }
    }
}
