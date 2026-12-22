package com.omnidroid.lib.saves

import org.junit.Assert.assertEquals
import org.junit.Test

class StatesPreviewManagerTest {
    @Test
    fun previewsKeepTheWholePictureAndItsShape() {
        assertEquals(96 to 72, StatesPreviewManager.fitPreview(640, 480, 96))
        assertEquals(96 to 64, StatesPreviewManager.fitPreview(240, 160, 96))
        assertEquals(96 to 54, StatesPreviewManager.fitPreview(1920, 1080, 96))
        assertEquals(64 to 96, StatesPreviewManager.fitPreview(256, 384, 96))
    }

    @Test
    fun smallPicturesAreNotEnlarged() {
        assertEquals(40 to 30, StatesPreviewManager.fitPreview(40, 30, 96))
        assertEquals(96 to 1, StatesPreviewManager.fitPreview(9600, 2, 96))
    }
}
