package com.nxd1frnt.clockdesk2.ui

import android.app.Application
import android.graphics.Bitmap
import com.bumptech.glide.load.engine.DiskCacheStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class MainActivityEditBlurOptionsTest {

    @Test
    fun editModeBlurSkipsCachesForBitmapModels() {
        val context = RuntimeEnvironment.getApplication()
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        try {
            val bitmapOptions = MainActivity.buildEditModeBlurRequestOptions(context, bitmap)
            assertEquals(DiskCacheStrategy.NONE, bitmapOptions.diskCacheStrategy)
            assertFalse(bitmapOptions.isMemoryCacheable)

            val urlOptions = MainActivity.buildEditModeBlurRequestOptions(context, "https://example.com/bg.jpg")
            assertEquals(DiskCacheStrategy.RESOURCE, urlOptions.diskCacheStrategy)
            assertTrue(urlOptions.isMemoryCacheable)
        } finally {
            bitmap.recycle()
        }
    }
}
