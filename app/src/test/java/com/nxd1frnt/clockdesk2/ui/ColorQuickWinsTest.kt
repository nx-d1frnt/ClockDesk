package com.nxd1frnt.clockdesk2.ui

import android.annotation.SuppressLint
import android.app.Application
import android.graphics.Color
import com.google.android.material.color.utilities.Scheme
import com.nxd1frnt.clockdesk2.ui.adapters.contrastingInkColor
import com.nxd1frnt.clockdesk2.utils.FontManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class ColorQuickWinsTest {

    @Test
    fun contrastingInkColor_returnsBlackOnLightColors() {
        assertEquals(Color.BLACK, contrastingInkColor(Color.WHITE))
        assertEquals(Color.BLACK, contrastingInkColor(Color.parseColor("#FFFF8D")))
    }

    @Test
    fun contrastingInkColor_returnsWhiteOnDarkColors() {
        assertEquals(Color.WHITE, contrastingInkColor(Color.BLACK))
        assertEquals(Color.WHITE, contrastingInkColor(Color.parseColor("#1C0A26")))
    }

    @SuppressLint("RestrictedApi")
    @Test
    fun buildDynamicColorItems_hasNoDuplicateRoleKeys() {
        val items = FontManager.buildDynamicColorItems(Scheme.dark(0xFF4285F4.toInt()))
        val roleKeys = items.map { it.roleKey }
        assertEquals(roleKeys.size, roleKeys.distinct().size)
        assertEquals(10, items.size)
    }

    @SuppressLint("RestrictedApi")
    @Test
    fun resolveColorFromScheme_matchesEveryDynamicColorItem() {
        val scheme = Scheme.dark(0xFF4285F4.toInt())
        val items = FontManager.buildDynamicColorItems(scheme)
        items.forEach { item ->
            assertEquals(
                "Role ${item.roleKey} should resolve to its scheme color",
                item.color,
                FontManager.resolveColorFromScheme(scheme, item.roleKey)
            )
        }
    }
}
