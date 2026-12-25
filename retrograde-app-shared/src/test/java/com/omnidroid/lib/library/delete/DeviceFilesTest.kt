package com.omnidroid.lib.library.delete

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceFilesTest {
    @Test
    fun aFileThatIsGoneFromAChosenFolderIsMissing() {
        val error =
            IllegalArgumentException(
                "Failed to determine if primary:Roms/Game (Track 2).bin is child of primary:Roms: " +
                    "java.io.FileNotFoundException: Missing file for primary:Roms/Game (Track 2).bin at /storage/emulated/0",
            )

        assertTrue(AndroidDeviceFiles.isMissingFile(error))
    }

    @Test
    fun otherFailuresAreNotMissingFiles() {
        assertFalse(AndroidDeviceFiles.isMissingFile(SecurityException("Permission Denial: reading a document")))
        assertFalse(AndroidDeviceFiles.isMissingFile(IllegalArgumentException("Unsupported Uri")))
        assertFalse(AndroidDeviceFiles.isMissingFile(IllegalArgumentException()))
    }
}
