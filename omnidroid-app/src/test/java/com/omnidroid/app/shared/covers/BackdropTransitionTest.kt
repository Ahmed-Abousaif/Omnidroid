package com.omnidroid.app.shared.covers

import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.view.View
import coil.decode.DataSource
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.transition.CrossfadeTransition
import coil.transition.TransitionTarget
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class BackdropTransitionTest {
    private val context = RuntimeEnvironment.getApplication()
    private val target =
        object : TransitionTarget {
            override val view = View(context)
            override val drawable: Drawable? = null
        }

    private fun fades(
        overAnother: Boolean,
        from: DataSource,
    ): Boolean {
        val result = SuccessResult(ColorDrawable(), ImageRequest.Builder(context).data(null).build(), from)
        return BackdropTransition { overAnother }.create(target, result) is CrossfadeTransition
    }

    @Test
    fun `a cached backdrop fades only over another one`() {
        assertEquals(true, fades(overAnother = true, from = DataSource.MEMORY_CACHE))
        assertEquals(false, fades(overAnother = false, from = DataSource.MEMORY_CACHE))
    }

    @Test
    fun `a loaded backdrop always fades in`() {
        assertEquals(true, fades(overAnother = true, from = DataSource.DISK))
        assertEquals(true, fades(overAnother = false, from = DataSource.DISK))
    }
}
