package com.nxd1frnt.clockdesk2.ui.settings

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentTransaction
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.CollapsingToolbarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.DynamicColors
import com.google.android.material.shape.ShapeAppearanceModel
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.music.ui.LastFmSettingsFragment
import com.nxd1frnt.clockdesk2.music.ui.MusicSourcesFragment
import com.nxd1frnt.clockdesk2.smartchips.ui.SmartChipsPluginsFragment
import com.nxd1frnt.clockdesk2.alarms.DeskAlarmManager
import com.nxd1frnt.clockdesk2.utils.PowerSaveObserver
import com.nxd1frnt.clockdesk2.utils.PowerSavePolicy
import com.nxd1frnt.clockdesk2.utils.PowerStateManager
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager

class SettingsActivity : AppCompatActivity(), PowerSaveObserver {
    private lateinit var toolbar: MaterialToolbar
    private lateinit var collapsingToolbar: CollapsingToolbarLayout

    private var isTablet: Boolean = false
    private var categoryRecyclerView: RecyclerView? = null
    private var tabletAdapter: TabletCategoryAdapter? = null
    private var selectedCategoryId: String = "general"

    override fun onStart() {
        super.onStart()
        PowerStateManager.getInstance(this).registerObserver(this)
    }

    override fun onStop() {
        PowerStateManager.getInstance(this).unregisterObserver(this)
        super.onStop()
    }

    override fun onPowerSaveModeChanged(isEnabled: Boolean) {}

    override fun onCriticalBatterySleepChanged(shouldAllowSleep: Boolean) {
        val alarmOrSunrise = DeskAlarmManager.ringingAlarm != null || DeskAlarmManager.isSunriseActive
        if (PowerSavePolicy.shouldKeepScreenOn(shouldAllowSleep, alarmOrSunrise)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Apply dynamic colors for Material You / Background Monet
        UiMonetThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)

        // Enable Edge-to-Edge
        WindowCompat.setDecorFitsSystemWindows(window, false)

        setContentView(R.layout.activity_settings)
        toolbar = findViewById(R.id.toolbar)
        collapsingToolbar = findViewById(R.id.collapsingToolbar)
        UiMonetThemeManager.applyToSettingsActivity(this)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Keep landscape for desk clock consistency
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        isTablet = resources.getBoolean(R.bool.is_tablet)

        setupToolbar()

        val requestedCategoryId = intent.getStringExtra("category_id")
        val targetFragment = intent.getStringExtra("target_fragment")
        val requestedCategory = if (savedInstanceState == null && requestedCategoryId != null) {
            SettingsCategoryProvider.getCategories(this).firstOrNull { it.id == requestedCategoryId }
        } else {
            null
        }

        if (isTablet) {
            if (requestedCategory != null) {
                selectedCategoryId = requestedCategory.id
            }
            categoryRecyclerView = findViewById(R.id.category_recycler_view)
            setupTabletNavigation(savedInstanceState)
            if (targetFragment == "changelog_history") {
                val changelogFragment = ChangelogHistoryFragment()
                supportFragmentManager.beginTransaction()
                    .replace(R.id.settings_container, changelogFragment)
                    .commit()
                updateToolbarTitle(changelogFragment)
            }
        } else {
            // Phone single-pane default layout is inflated via XML (SettingsCategoryListFragment)
            if (savedInstanceState == null) {
                supportFragmentManager.beginTransaction()
                    .replace(R.id.settings_container, SettingsCategoryListFragment())
                    .commit()
                if (targetFragment == "changelog_history") {
                    val changelogFragment = ChangelogHistoryFragment()
                    supportFragmentManager.beginTransaction()
                        .setTransition(FragmentTransaction.TRANSIT_FRAGMENT_OPEN)
                        .replace(R.id.settings_container, changelogFragment)
                        .addToBackStack(null)
                        .commit()
                    updateToolbarTitle(changelogFragment)
                } else if (requestedCategory != null) {
                    val fragment = requestedCategory.fragmentClass.getDeclaredConstructor().newInstance()
                    supportFragmentManager.beginTransaction()
                        .setTransition(FragmentTransaction.TRANSIT_FRAGMENT_OPEN)
                        .replace(R.id.settings_container, fragment)
                        .addToBackStack(null)
                        .commit()
                    updateToolbarTitle(fragment)
                }
            }
        }
    }

    private fun setupToolbar() {
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(false)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        toolbar.navigationIcon = null

        supportFragmentManager.addOnBackStackChangedListener {
            updateToolbarTitle()
        }

        findViewById<View>(R.id.btn_back)?.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            if (supportFragmentManager.backStackEntryCount > 0) {
                supportFragmentManager.popBackStack()
            } else {
                finish()
            }
        }

        updateToolbarTitle()
    }

    private fun updateToolbarTitle(
        currentFragment: Fragment? = supportFragmentManager.findFragmentById(R.id.settings_container)
    ) {
        val newTitle = when (currentFragment) {
            is GeneralSettingsFragment -> getString(R.string.sun_sunrise_api_settings)
            is MusicSettingsFragment -> getString(R.string.music_settings_title)
            is DisplaySettingsFragment -> getString(R.string.display_settings_title)
            is ScreensaverSettingsFragment -> getString(R.string.screensaver_settings_title)
            is BatterySettingsFragment -> getString(R.string.battery_saver_settings_title)
            is PerformanceSettingsFragment -> getString(R.string.performance_settings)
            is BackupSettingsFragment -> getString(R.string.backup_restore_title)
            is SmartChipsPluginsFragment -> getString(R.string.smart_chips_plugins_title)
            is com.nxd1frnt.clockdesk2.background.ui.BackgroundPluginsFragment -> getString(R.string.background_plugins_title)
            is com.nxd1frnt.clockdesk2.notifications.ui.NotificationsSettingsFragment -> getString(R.string.notifications_settings_title)
            is com.nxd1frnt.clockdesk2.notifications.ui.TimerNotificationSettingsFragment -> getString(R.string.notification_timers_title)
            is com.nxd1frnt.clockdesk2.notifications.ui.DeviceBatteryNotificationSettingsFragment -> getString(R.string.notification_device_battery_title)
            is com.nxd1frnt.clockdesk2.notifications.ui.RemoteNotificationSettingsFragment -> getString(R.string.notification_remote_title)
            is com.nxd1frnt.clockdesk2.notifications.ui.NotificationBannerSettingsFragment -> getString(R.string.notification_banner_appearance)
            is MusicSourcesFragment -> getString(R.string.music_sources_title)
            is LastFmSettingsFragment -> getString(R.string.lastfm_plugin_name)
            is UpdatesSettingsFragment -> getString(R.string.updates_settings_title)
            is ChangelogHistoryFragment -> getString(R.string.changelog_history_title)
            is AboutFragment -> getString(R.string.about_title)
            is ExperimentalSettingsFragment -> getString(R.string.experimental_settings_title)
            is DeveloperOptionsFragment -> getString(R.string.developer_options_title)
            is com.nxd1frnt.clockdesk2.connect.ui.DeskConnectSettingsFragment -> getString(R.string.deskconnect_settings_title)
            else -> getString(R.string.settings_title)
        }
        collapsingToolbar.title = newTitle
    }

    fun refreshCategories() {
        if (isTablet) {
            val categories = SettingsCategoryProvider.getCategories(this)
            tabletAdapter?.updateItems(categories)
        } else {
            val listFragment = supportFragmentManager.findFragmentById(R.id.settings_container)
            if (listFragment is SettingsCategoryListFragment) {
                listFragment.refreshCategories()
            }
        }
    }

    private fun setupTabletNavigation(savedInstanceState: Bundle?) {
        val categories = SettingsCategoryProvider.getCategories(this)
        
        if (savedInstanceState != null) {
            selectedCategoryId = savedInstanceState.getString("selected_category", "general")
        }

        tabletAdapter = TabletCategoryAdapter(categories, selectedCategoryId) { category ->
            selectCategory(category)
        }

        categoryRecyclerView?.apply {
            layoutManager = LinearLayoutManager(this@SettingsActivity)
            adapter = tabletAdapter
        }

        if (savedInstanceState == null) {
            val defaultCategory = categories.firstOrNull { it.id == selectedCategoryId } ?: categories.first()
            selectCategory(defaultCategory)
        }
    }

    private fun selectCategory(category: SettingsCategory) {
        selectedCategoryId = category.id
        tabletAdapter?.setSelectedId(selectedCategoryId)

        // Clear any back stack inside the detail card to start fresh in the new category
        supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)

        val fragment = category.fragmentClass.getDeclaredConstructor().newInstance()
        supportFragmentManager.beginTransaction()
            .setTransition(FragmentTransaction.TRANSIT_FRAGMENT_FADE)
            .replace(R.id.settings_container, fragment)
            .commit()
        updateToolbarTitle(fragment)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("selected_category", selectedCategoryId)
    }

    private class TabletCategoryAdapter(
        private var items: List<SettingsCategory>,
        private var selectedId: String,
        private val onSelected: (SettingsCategory) -> Unit
    ) : RecyclerView.Adapter<TabletCategoryAdapter.ViewHolder>() {

        fun updateItems(newItems: List<SettingsCategory>) {
            items = newItems
            notifyDataSetChanged()
        }

        fun setSelectedId(newId: String) {
            if (selectedId != newId) {
                val oldIndex = items.indexOfFirst { it.id == selectedId }
                val newIndex = items.indexOfFirst { it.id == newId }
                selectedId = newId
                if (oldIndex != -1) notifyItemChanged(oldIndex)
                if (newIndex != -1) notifyItemChanged(newIndex)
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_settings_category, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            holder.title.text = item.title
            holder.subtitle.text = item.subtitle
            holder.icon.setImageResource(item.iconResId)

            val isFirst = position == 0 || items[position - 1].groupId != item.groupId
            val isLast = position == items.lastIndex || items[position + 1].groupId != item.groupId

            val shapeRes = when {
                isFirst && isLast -> R.style.ShapeAppearance_ClockDesk_Single
                isFirst -> R.style.ShapeAppearance_ClockDesk_Top
                isLast -> R.style.ShapeAppearance_ClockDesk_Bottom
                else -> R.style.ShapeAppearance_ClockDesk_Middle
            }
            holder.cardContainer.shapeAppearanceModel = ShapeAppearanceModel.builder(holder.itemView.context, shapeRes, 0).build()

            val marginBottomDp = if (isLast) 16 else 4
            (holder.cardContainer.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.bottomMargin = (marginBottomDp * holder.itemView.context.resources.displayMetrics.density).toInt()
                holder.cardContainer.layoutParams = lp
            }

            val isSelected = item.id == selectedId
            val ctx = holder.itemView.context
            val palette = UiMonetThemeManager.getPalette(ctx)

            holder.cardContainer.rippleColor = ColorStateList.valueOf(
                androidx.core.graphics.ColorUtils.setAlphaComponent(palette.primary, 32)
            )
            if (isSelected) {
                holder.cardContainer.setCardBackgroundColor(palette.secondaryContainer)
                holder.iconBadge.setCardBackgroundColor(palette.secondary)
                holder.title.setTextColor(palette.onSecondaryContainer)
                holder.subtitle.setTextColor(palette.onSecondaryContainer)
                holder.icon.imageTintList = ColorStateList.valueOf(palette.onSecondary)
            } else {
                holder.cardContainer.setCardBackgroundColor(palette.surfaceContainerLow)
                holder.iconBadge.setCardBackgroundColor(palette.surfaceContainerHigh)
                holder.title.setTextColor(palette.onSurface)
                holder.subtitle.setTextColor(palette.onSurfaceVariant)
                holder.icon.imageTintList = ColorStateList.valueOf(palette.onSurfaceVariant)
            }

            holder.itemView.setOnClickListener { onSelected(item) }
        }

        override fun getItemCount(): Int = items.size

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val cardContainer: MaterialCardView = view.findViewById(R.id.card_container)
            val iconBadge: MaterialCardView = view.findViewById(R.id.icon_badge)
            val icon: ImageView = view.findViewById(R.id.category_icon)
            val title: TextView = view.findViewById(R.id.category_title)
            val subtitle: TextView = view.findViewById(R.id.category_subtitle)
        }
    }
}
