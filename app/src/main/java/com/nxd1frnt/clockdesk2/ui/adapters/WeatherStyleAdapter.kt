package com.nxd1frnt.clockdesk2.ui.adapters

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.utils.ExpressiveShape
import com.nxd1frnt.clockdesk2.utils.ExpressiveShapeDrawable
import com.nxd1frnt.clockdesk2.utils.ExpressiveShapePaths
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import com.nxd1frnt.clockdesk2.utils.WeatherStyle

class WeatherStyleAdapter(
    private val styles: List<WeatherStyle>,
    private val onStyleSelected: (WeatherStyle) -> Unit
) : RecyclerView.Adapter<WeatherStyleAdapter.WeatherStyleViewHolder>() {

    var selectedPosition: Int = 0

    class WeatherStyleViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val cardContainer: FrameLayout = itemView.findViewById(R.id.weather_style_card_container)
        val titleText: TextView = itemView.findViewById(R.id.weather_style_title)

        val previewMinimal: LinearLayout = itemView.findViewById(R.id.weather_preview_minimal)
        val minimalIcon: ImageView = itemView.findViewById(R.id.weather_preview_minimal_icon)
        val minimalText: TextView = itemView.findViewById(R.id.weather_preview_minimal_text)

        val previewBadge: LinearLayout = itemView.findViewById(R.id.weather_preview_badge)
        val badgeIcon: ImageView = itemView.findViewById(R.id.weather_preview_badge_icon)
        val badgeText: TextView = itemView.findViewById(R.id.weather_preview_badge_text)

        val previewHero: LinearLayout = itemView.findViewById(R.id.weather_preview_hero)
        val heroText: TextView = itemView.findViewById(R.id.weather_preview_hero_text)
        val heroPill: LinearLayout = itemView.findViewById(R.id.weather_preview_hero_pill)
        val heroIcon: ImageView = itemView.findViewById(R.id.weather_preview_hero_icon)

        val previewSplit: LinearLayout = itemView.findViewById(R.id.weather_preview_split)
        val splitLeft: FrameLayout = itemView.findViewById(R.id.weather_preview_split_left)
        val splitIcon: ImageView = itemView.findViewById(R.id.weather_preview_split_icon)
        val splitRight: FrameLayout = itemView.findViewById(R.id.weather_preview_split_right)
        val splitText: TextView = itemView.findViewById(R.id.weather_preview_split_text)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WeatherStyleViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_weather_style, parent, false)
        return WeatherStyleViewHolder(view)
    }

    override fun onBindViewHolder(holder: WeatherStyleViewHolder, position: Int) {
        val style = styles[position]
        val context = holder.itemView.context
        val label = context.getString(style.titleRes)
        holder.titleText.text = label
        holder.itemView.contentDescription = label

        val isSelected = position == selectedPosition
        holder.itemView.isSelected = isSelected
        val palette = UiMonetThemeManager.getPalette(context)
        val density = context.resources.displayMetrics.density

        if (isSelected) {
            holder.cardContainer.setBackgroundResource(R.drawable.bg_clock_style_selected)
            (holder.cardContainer.background?.mutate() as? GradientDrawable)?.setColor(palette.primary)
            holder.titleText.setTextColor(palette.onSurface)
        } else {
            holder.cardContainer.setBackgroundResource(R.drawable.bg_clock_style_unselected)
            (holder.cardContainer.background?.mutate() as? GradientDrawable)?.setColor(palette.surfaceContainer)
            holder.titleText.setTextColor(palette.onSurfaceVariant)
        }

        val fgColor = if (isSelected) palette.onPrimary else palette.onSurface

        holder.previewMinimal.visibility = View.GONE
        holder.previewBadge.visibility = View.GONE
        holder.previewHero.visibility = View.GONE
        holder.previewSplit.visibility = View.GONE

        when (style) {
            WeatherStyle.MINIMAL -> {
                holder.previewMinimal.visibility = View.VISIBLE
                holder.minimalText.setTextColor(fgColor)
                holder.minimalIcon.imageTintList = ColorStateList.valueOf(fgColor)
            }
            WeatherStyle.SHAPE_BADGE -> {
                holder.previewBadge.visibility = View.VISIBLE
                holder.previewBadge.background = ExpressiveShapeDrawable(
                    shape = ExpressiveShape.SCALLOP,
                    fillColor = palette.primaryContainer
                )
                holder.badgeText.setTextColor(palette.onPrimaryContainer)
                holder.badgeIcon.imageTintList = ColorStateList.valueOf(palette.onPrimaryContainer)
            }
            WeatherStyle.HERO_TEMP_PILL -> {
                holder.previewHero.visibility = View.VISIBLE
                holder.heroText.setTextColor(fgColor)
                holder.heroPill.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 12f * density
                    setColor(palette.secondaryContainer)
                }
                holder.heroIcon.imageTintList = ColorStateList.valueOf(palette.onSecondaryContainer)
            }
            WeatherStyle.SPLIT_PILL -> {
                holder.previewSplit.visibility = View.VISIBLE
                val outer = 12f * density
                val inner = 3f * density
                holder.splitLeft.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadii = ExpressiveShapePaths.buildConnectedPillRadii(true, outer, inner)
                    setColor(palette.tertiaryContainer)
                }
                holder.splitIcon.imageTintList = ColorStateList.valueOf(palette.onTertiaryContainer)
                holder.splitRight.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadii = ExpressiveShapePaths.buildConnectedPillRadii(false, outer, inner)
                    setColor(palette.surfaceContainerHigh)
                }
                holder.splitText.setTextColor(palette.onSurface)
            }
        }

        holder.itemView.setOnClickListener {
            val previousPosition = selectedPosition
            val adapterPos = holder.bindingAdapterPosition
            if (adapterPos == RecyclerView.NO_POSITION) return@setOnClickListener
            selectedPosition = adapterPos
            if (previousPosition != -1) notifyItemChanged(previousPosition)
            notifyItemChanged(selectedPosition)
            (holder.itemView.parent as? RecyclerView)?.smoothScrollToPosition(selectedPosition)
            onStyleSelected(style)
        }
    }

    override fun getItemCount(): Int = styles.size

    fun setSelectedStyle(style: WeatherStyle) {
        val index = styles.indexOf(style)
        if (index != -1 && index != selectedPosition) {
            val prev = selectedPosition
            selectedPosition = index
            if (prev != -1) notifyItemChanged(prev)
            notifyItemChanged(selectedPosition)
        }
    }
}
