package com.nxd1frnt.clockdesk2.desks.ui

import android.app.Application
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.desks.DeskManager
import com.nxd1frnt.clockdesk2.desks.DeskType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class AddDeskDialogTest {

    @Test
    fun everyDeskTypeHasNonBlankTitleAndDescription() {
        val context = Robolectric.buildActivity(FragmentActivity::class.java).get().apply {
            setTheme(R.style.Theme_ClockDesk)
        }
        DeskType.entries.forEach { type ->
            assertFalse(context.getString(type.titleResId).isBlank())
            assertFalse(context.getString(type.descriptionResId).isBlank())
        }
    }

    @Test
    fun addDeskDialogShowsAllTypesWithDescriptionsAndAddsSelectedDesk() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_ClockDesk)
        controller.setup()

        try {
            val overlay = LayoutInflater.from(activity).inflate(R.layout.overlay_desk_overview, FrameLayout(activity), false)
            activity.setContentView(overlay)

            val deskManager = DeskManager(activity)
            val initialCount = deskManager.getDesks().size
            var openedOrder = -1

            val overview = DeskOverviewManager(
                activity = activity,
                overlayView = overlay,
                deskManager = deskManager,
                previews = DeskPreviewStore(activity),
                selectedDeskId = { deskManager.getDesks().firstOrNull()?.id },
                capturePreviews = {},
                onOpenDesk = { order -> openedOrder = order }
            )
            overview.show()

            val recycler = overlay.findViewById<RecyclerView>(R.id.recycler_overview_desks)
            recycler.measure(
                View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY)
            )
            recycler.layout(0, 0, 1200, 800)

            val addHolder = recycler.findViewHolderForAdapterPosition(initialCount)
            assertNotNull("Expected Add Desk card at position $initialCount", addHolder)
            addHolder!!.itemView.findViewById<View>(R.id.card_overview_add_desk).performClick()

            val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
            assertNotNull("Expected AlertDialog to be shown", dialog)
            assertTrue(dialog!!.isShowing)

            val listRecycler = dialog.findViewById<android.view.ViewGroup>(androidx.appcompat.R.id.custom)?.let { container ->
                (0 until container.childCount).firstNotNullOfOrNull { idx ->
                    container.getChildAt(idx) as? RecyclerView
                }
            }
            assertNotNull("Expected RecyclerView inside Add Desk dialog", listRecycler)
            assertEquals(DeskType.entries.size, listRecycler!!.adapter!!.itemCount)

            listRecycler.measure(
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY)
            )
            listRecycler.layout(0, 0, 800, 600)

            val firstItem = listRecycler.findViewHolderForAdapterPosition(0)!!.itemView
            assertFalse(firstItem.findViewById<TextView>(R.id.add_desk_type_title).text.isNullOrBlank())
            assertFalse(firstItem.findViewById<TextView>(R.id.add_desk_type_desc).text.isNullOrBlank())

            firstItem.performClick()
            shadowOf(activity.mainLooper).idle()

            assertFalse("Dialog should dismiss on selection", dialog.isShowing)
            assertEquals(initialCount + 1, deskManager.getDesks().size)
            assertTrue("Expected onOpenDesk to be called", openedOrder >= 0)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
