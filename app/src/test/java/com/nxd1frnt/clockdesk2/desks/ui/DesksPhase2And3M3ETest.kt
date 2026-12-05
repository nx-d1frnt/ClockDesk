package com.nxd1frnt.clockdesk2.desks.ui

import android.app.Application
import android.os.Looper
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.alarms.DeskAlarm
import com.nxd1frnt.clockdesk2.alarms.DeskAlarmManager
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class DesksPhase2And3M3ETest {

    private fun themedContext() = RuntimeEnvironment.getApplication().apply {
        setTheme(R.style.Theme_ClockDesk)
    }

    @Before
    fun setup() {
        DeskAlarmManager.init(themedContext())
        DeskAlarmManager.getAlarms().forEach { DeskAlarmManager.deleteAlarm(it.id) }
    }

    @After
    fun cleanup() {
        DeskAlarmManager.getAlarms().forEach { DeskAlarmManager.deleteAlarm(it.id) }
    }

    @Test
    fun alarmsDeskUsesSegmentedListWithoutOuterListCard() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_ClockDesk)
        controller.setup()
        try {
            DeskAlarmManager.addOrUpdateAlarm(DeskAlarm(id = "a1", hour = 7, minute = 0))
            DeskAlarmManager.addOrUpdateAlarm(DeskAlarm(id = "a2", hour = 8, minute = 0))
            val view = AlarmsDeskView(activity)
            activity.setContentView(view)
            shadowOf(Looper.getMainLooper()).idle()
            val rv = view.findViewById<RecyclerView>(R.id.rv_alarms)
            assertFalse(rv.parent is MaterialCardView)
            assertFalse(rv.parent?.parent is MaterialCardView)
            rv.measure(
                View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
            )
            rv.layout(0, 0, 600, 400)
            assertEquals(2, rv.adapter?.itemCount)
            val firstCard = rv.findViewHolderForAdapterPosition(0)?.itemView as MaterialCardView
            assertEquals(0, firstCard.strokeWidth)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun timerSilentButtonIsCheckable() {
        val context = themedContext()
        val view = TimerDeskView(context)
        val silent = view.findViewById<MaterialButton>(R.id.btn_timer_silent)
        assertTrue(silent.isCheckable)
    }

    @Test
    fun appsDeskContainsGridAndUpdatesSpanCountOnResize() {
        val context = themedContext()
        val view = AppsDeskView(context)
        assertNotNull(view.findViewById<MaterialCardView>(R.id.card_apps_grid))
        val density = context.resources.displayMetrics.density
        view.layout(0, 0, (1000 * density).toInt(), (600 * density).toInt())
        val rv = view.findViewById<RecyclerView>(R.id.recycler_apps)
        val span = (rv.layoutManager as GridLayoutManager).spanCount
        assertEquals(9, span)
    }

    @Test
    fun agendaCalendarUses40dpDayHeightOnTabletViewport() {
        val context = themedContext()
        val cal = AgendaCalendarView(context)
        val density = context.resources.displayMetrics.density
        cal.setViewportHeight((600 * density).toInt())
        cal.measure(
            View.MeasureSpec.makeMeasureSpec((400 * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((600 * density).toInt(), View.MeasureSpec.UNSPECIFIED)
        )
        val grid = (0 until cal.childCount).map { cal.getChildAt(it) }
            .first { it is android.widget.GridLayout } as android.widget.GridLayout
        val dayCell = grid.getChildAt(10)
        assertTrue(dayCell.layoutParams.height >= (40 * density).toInt())
    }
}
