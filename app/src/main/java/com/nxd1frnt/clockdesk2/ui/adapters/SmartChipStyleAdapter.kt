package com.nxd1frnt.clockdesk2.ui.adapters

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.utils.SmartChipStyle
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager

class SmartChipStyleAdapter(
    private val styles: List<SmartChipStyle>,
    private val onStyleSelected: (SmartChipStyle) -> Unit
) : RecyclerView.Adapter<SmartChipStyleAdapter.SmartChipStyleViewHolder>() {

    var selectedPosition: Int = 0

    class SmartChipStyleViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val cardContainer: FrameLayout = itemView.findViewById(R.id.smart_chip_style_card_container)
        val titleText: TextView = itemView.findViewById(R.id.smart_chip_style_title)
        val topBar: View = itemView.findViewById(R.id.chip_preview_top)
        val midBar: View = itemView.findViewById(R.id.chip_preview_mid)
        val botBar: View = itemView.findViewById(R.id.chip_preview_bot)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SmartChipStyleViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_smart_chip_style, parent, false)
        return SmartChipStyleViewHolder(view)
    }

    override fun onBindViewHolder(holder: SmartChipStyleViewHolder, position: Int) {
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

        val barColor = if (isSelected) palette.primaryContainer else palette.surfaceContainerHigh
        when (style) {
            SmartChipStyle.CONNECTED_GROUP -> {
                val outer = 7f * density
                val inner = 2f * density
                (holder.midBar.layoutParams as? LinearLayout.LayoutParams)?.apply {
                    topMargin = (2 * density).toInt()
                    width = ViewGroup.LayoutParams.MATCH_PARENT
                }
                (holder.botBar.layoutParams as? LinearLayout.LayoutParams)?.apply {
                    topMargin = (2 * density).toInt()
                    width = ViewGroup.LayoutParams.MATCH_PARENT
                }
                holder.topBar.layoutParams?.width = ViewGroup.LayoutParams.MATCH_PARENT
                holder.topBar.background = GradientDrawable().apply {
                    cornerRadii = floatArrayOf(outer, outer, outer, outer, inner, inner, inner, inner)
                    setColor(palette.tertiaryContainer)
                }
                holder.midBar.background = GradientDrawable().apply {
                    cornerRadius = inner
                    setColor(barColor)
                }
                holder.botBar.background = GradientDrawable().apply {
                    cornerRadii = floatArrayOf(inner, inner, inner, inner, outer, outer, outer, outer)
                    setColor(barColor)
                }
            }
            SmartChipStyle.PILL_CAPSULE -> {
                val r = 10f * density
                listOf(holder.topBar, holder.midBar, holder.botBar).forEachIndexed { idx, bar ->
                    (bar.layoutParams as? LinearLayout.LayoutParams)?.apply {
                        topMargin = if (idx == 0) 0 else (4 * density).toInt()
                        width = ViewGroup.LayoutParams.MATCH_PARENT
                    }
                    bar.background = GradientDrawable().apply {
                        cornerRadius = r
                        setColor(if (idx == 0) palette.secondaryContainer else barColor)
                    }
                }
            }
            SmartChipStyle.COMPACT_BADGE -> {
                val r = 6f * density
                listOf(holder.topBar, holder.midBar, holder.botBar).forEachIndexed { idx, bar ->
                    (bar.layoutParams as? LinearLayout.LayoutParams)?.apply {
                        topMargin = if (idx == 0) 0 else (3 * density).toInt()
                        width = ((if (idx == 1) 44 else 36) * density).toInt()
                    }
                    bar.background = GradientDrawable().apply {
                        cornerRadius = r
                        setColor(if (idx == 0) palette.tertiaryContainer else barColor)
                    }
                }
            }
            SmartChipStyle.STANDARD -> {
                val r = 6f * density
                listOf(holder.topBar, holder.midBar, holder.botBar).forEachIndexed { idx, bar ->
                    (bar.layoutParams as? LinearLayout.LayoutParams)?.apply {
                        topMargin = if (idx == 0) 0 else (4 * density).toInt()
                        width = ViewGroup.LayoutParams.MATCH_PARENT
                    }
                    bar.background = GradientDrawable().apply {
                        cornerRadius = r
                        setColor(barColor)
                    }
                }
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

    fun setSelectedStyle(style: SmartChipStyle) {
        val index = styles.indexOf(style)
        if (index != -1 && index != selectedPosition) {
            val prev = selectedPosition
            selectedPosition = index
            if (prev != -1) notifyItemChanged(prev)
            notifyItemChanged(selectedPosition)
        }
    }
}
