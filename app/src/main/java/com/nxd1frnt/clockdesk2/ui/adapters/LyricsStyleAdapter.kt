package com.nxd1frnt.clockdesk2.ui.adapters

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.utils.LyricsStyle
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager

class LyricsStyleAdapter(
    private val styles: List<LyricsStyle>,
    private val onStyleSelected: (LyricsStyle) -> Unit
) : RecyclerView.Adapter<LyricsStyleAdapter.LyricsStyleViewHolder>() {

    var selectedPosition: Int = 0

    class LyricsStyleViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val cardContainer: FrameLayout = itemView.findViewById(R.id.lyrics_style_card_container)
        val titleText: TextView = itemView.findViewById(R.id.lyrics_style_title)
        val singlePreview: LinearLayout = itemView.findViewById(R.id.lyrics_preview_single)
        val singleText: TextView = itemView.findViewById(R.id.lyrics_preview_single_text)
        val focusPreview: LinearLayout = itemView.findViewById(R.id.lyrics_preview_focus)
        val focusTop: TextView = itemView.findViewById(R.id.lyrics_preview_focus_top)
        val focusMid: TextView = itemView.findViewById(R.id.lyrics_preview_focus_mid)
        val focusBot: TextView = itemView.findViewById(R.id.lyrics_preview_focus_bot)
        val cardPreview: MaterialCardView = itemView.findViewById(R.id.lyrics_preview_card)
        val bar1: View = itemView.findViewById(R.id.lyrics_preview_bar_1)
        val bar2: View = itemView.findViewById(R.id.lyrics_preview_bar_2)
        val bar3: View = itemView.findViewById(R.id.lyrics_preview_bar_3)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LyricsStyleViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_lyrics_style, parent, false)
        return LyricsStyleViewHolder(view)
    }

    override fun onBindViewHolder(holder: LyricsStyleViewHolder, position: Int) {
        val style = styles[position]
        val context = holder.itemView.context
        val label = context.getString(style.titleRes)
        holder.titleText.text = label
        holder.itemView.contentDescription = label

        val isSelected = position == selectedPosition
        holder.itemView.isSelected = isSelected

        val palette = UiMonetThemeManager.getPalette(context)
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
        holder.singlePreview.visibility = View.GONE
        holder.focusPreview.visibility = View.GONE
        holder.cardPreview.visibility = View.GONE

        when (style) {
            LyricsStyle.SINGLE_LINE -> {
                holder.singlePreview.visibility = View.VISIBLE
                holder.singleText.setTextColor(fgColor)
            }
            LyricsStyle.FOCUS_THREE_LINE -> {
                holder.focusPreview.visibility = View.VISIBLE
                holder.focusTop.setTextColor(fgColor)
                holder.focusMid.background = null
                holder.focusMid.setPadding(0, 0, 0, 0)
                holder.focusMid.setTextColor(fgColor)
                holder.focusBot.setTextColor(fgColor)
            }
            LyricsStyle.EXPRESSIVE_HIGHLIGHT -> {
                holder.focusPreview.visibility = View.VISIBLE
                holder.focusTop.setTextColor(fgColor)
                val density = context.resources.displayMetrics.density
                holder.focusMid.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 8f * density
                    setColor(palette.primaryContainer)
                }
                holder.focusMid.setPadding((6 * density).toInt(), (1 * density).toInt(), (6 * density).toInt(), (1 * density).toInt())
                holder.focusMid.setTextColor(palette.onPrimaryContainer)
                holder.focusBot.setTextColor(fgColor)
            }
            LyricsStyle.SCROLLING_CARD -> {
                holder.cardPreview.visibility = View.VISIBLE
                holder.cardPreview.setCardBackgroundColor(
                    if (isSelected) palette.primaryContainer else palette.surfaceContainerHigh
                )
                val barColor = if (isSelected) palette.onPrimaryContainer else palette.onSurface
                holder.bar1.setBackgroundColor(barColor)
                holder.bar2.setBackgroundColor(barColor)
                holder.bar3.setBackgroundColor(barColor)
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

    fun setSelectedStyle(style: LyricsStyle) {
        val index = styles.indexOf(style)
        if (index != -1 && index != selectedPosition) {
            val prev = selectedPosition
            selectedPosition = index
            if (prev != -1) notifyItemChanged(prev)
            notifyItemChanged(selectedPosition)
        }
    }
}
