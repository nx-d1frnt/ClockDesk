package com.nxd1frnt.clockdesk2.ui.adapters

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
import com.nxd1frnt.clockdesk2.utils.MediaStyle
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager

class MediaStyleAdapter(
    private val styles: List<MediaStyle>,
    private val onStyleSelected: (MediaStyle) -> Unit
) : RecyclerView.Adapter<MediaStyleAdapter.MediaStyleViewHolder>() {

    var selectedPosition: Int = 0

    class MediaStyleViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val cardContainer: FrameLayout = itemView.findViewById(R.id.media_card_container)
        val minimalContainer: LinearLayout = itemView.findViewById(R.id.minimal_ticker_preview)
        val minimalText: TextView = itemView.findViewById(R.id.minimal_preview_text)
        val minimalIcon: ImageView = itemView.findViewById(R.id.minimal_preview_icon)

        val compactContainer: LinearLayout = itemView.findViewById(R.id.compact_card_preview)
        val compactTitle: TextView = itemView.findViewById(R.id.compact_preview_title)
        val compactArtist: TextView = itemView.findViewById(R.id.compact_preview_artist)

        val artworkContainer: FrameLayout = itemView.findViewById(R.id.artwork_player_preview)
        val expandedContainer: LinearLayout = itemView.findViewById(R.id.expanded_player_preview)
        val expandedTitle: TextView = itemView.findViewById(R.id.expanded_preview_title)
        val expandedArtist: TextView = itemView.findViewById(R.id.expanded_preview_artist)

        val floatingPillContainer: LinearLayout = itemView.findViewById(R.id.floating_pill_preview)
        val pillPreviewArt: View = itemView.findViewById(R.id.pill_preview_art)
        val pillPreviewLine: View = itemView.findViewById(R.id.pill_preview_line)
        val pillPreviewBtn: View = itemView.findViewById(R.id.pill_preview_btn)

        val shapedExpressiveContainer: LinearLayout = itemView.findViewById(R.id.shaped_expressive_preview)
        val expressivePreviewArt: View = itemView.findViewById(R.id.expressive_preview_art)
        val expressivePreviewBar1: View = itemView.findViewById(R.id.expressive_preview_bar1)
        val expressivePreviewBar2: View = itemView.findViewById(R.id.expressive_preview_bar2)
        val expressivePreviewBtn1: View = itemView.findViewById(R.id.expressive_preview_btn1)
        val expressivePreviewBtn2: View = itemView.findViewById(R.id.expressive_preview_btn2)
        val expressivePreviewBtn3: View = itemView.findViewById(R.id.expressive_preview_btn3)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MediaStyleViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_media_style, parent, false)
        return MediaStyleViewHolder(view)
    }

    override fun onBindViewHolder(holder: MediaStyleViewHolder, position: Int) {
        val style = styles[position]
        val context = holder.itemView.context
        holder.itemView.contentDescription = context.getString(style.titleRes)
        val isSelected = position == selectedPosition
        val palette = UiMonetThemeManager.getPalette(context)

        if (isSelected) {
            holder.cardContainer.setBackgroundResource(R.drawable.bg_clock_style_selected)
            (holder.cardContainer.background?.mutate() as? android.graphics.drawable.GradientDrawable)?.setColor(palette.primary)
        } else {
            holder.cardContainer.setBackgroundResource(R.drawable.bg_clock_style_unselected)
            (holder.cardContainer.background?.mutate() as? android.graphics.drawable.GradientDrawable)?.setColor(palette.surfaceContainer)
        }

        val textColor = if (isSelected) {
            palette.onPrimary
        } else {
            palette.onSurface
        }

        holder.minimalContainer.visibility = View.GONE
        holder.compactContainer.visibility = View.GONE
        holder.expandedContainer.visibility = View.GONE
        holder.artworkContainer.visibility = View.GONE
        holder.floatingPillContainer.visibility = View.GONE
        holder.shapedExpressiveContainer.visibility = View.GONE

        val density = context.resources.displayMetrics.density

        when (style) {
            MediaStyle.MINIMAL_TICKER -> {
                holder.minimalContainer.visibility = View.VISIBLE
                holder.minimalText.setTextColor(textColor)
                holder.minimalIcon.setColorFilter(textColor)
            }
            MediaStyle.COMPACT_CARD -> {
                holder.compactContainer.visibility = View.VISIBLE
                holder.compactTitle.setTextColor(textColor)
                holder.compactArtist.setTextColor(textColor)
            }
            MediaStyle.ARTWORK_PLAYER -> {
                holder.artworkContainer.visibility = View.VISIBLE
            }
            MediaStyle.EXPANDED_PLAYER -> {
                holder.expandedContainer.visibility = View.VISIBLE
                holder.expandedTitle.setTextColor(textColor)
                holder.expandedArtist.setTextColor(textColor)
            }
            MediaStyle.FLOATING_PILL -> {
                holder.floatingPillContainer.visibility = View.VISIBLE
                holder.floatingPillContainer.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 14f * density
                    setColor(palette.surfaceContainerHighest)
                }
                holder.pillPreviewArt.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(palette.secondaryContainer)
                }
                holder.pillPreviewLine.setBackgroundColor(palette.onSurface)
                holder.pillPreviewBtn.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 8f * density
                    setColor(palette.primaryContainer)
                }
            }
            MediaStyle.SHAPED_EXPRESSIVE -> {
                holder.shapedExpressiveContainer.visibility = View.VISIBLE
                holder.expressivePreviewArt.background = ExpressiveShapeDrawable(
                    shape = ExpressiveShape.SCALLOP,
                    fillColor = palette.secondaryContainer
                )
                holder.expressivePreviewBar1.setBackgroundColor(textColor)
                holder.expressivePreviewBar2.setBackgroundColor(textColor)
                val outer = 6f * density
                val inner = 2f * density
                holder.expressivePreviewBtn1.background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadii = ExpressiveShapePaths.buildConnectedPillRadii(true, outer, inner)
                    setColor(palette.secondaryContainer)
                }
                holder.expressivePreviewBtn2.background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 4f * density
                    setColor(palette.primaryContainer)
                }
                holder.expressivePreviewBtn3.background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadii = ExpressiveShapePaths.buildConnectedPillRadii(false, outer, inner)
                    setColor(palette.secondaryContainer)
                }
            }
        }

        holder.itemView.setOnClickListener {
            val previousPosition = selectedPosition
            selectedPosition = holder.bindingAdapterPosition

            if (previousPosition != -1) notifyItemChanged(previousPosition)
            notifyItemChanged(selectedPosition)

            (holder.itemView.parent as? RecyclerView)?.smoothScrollToPosition(selectedPosition)
            onStyleSelected(style)
        }
    }

    override fun getItemCount(): Int = styles.size

    fun setSelectedStyle(style: MediaStyle) {
        val index = styles.indexOf(style)
        if (index != -1 && index != selectedPosition) {
            val prev = selectedPosition
            selectedPosition = index
            if (prev != -1) notifyItemChanged(prev)
            notifyItemChanged(selectedPosition)
        }
    }

    private fun getThemeColor(context: android.content.Context, attrResId: Int, fallbackColorRes: Int): Int {
        val typedValue = android.util.TypedValue()
        if (context.theme.resolveAttribute(attrResId, typedValue, true)) {
            if (typedValue.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT &&
                typedValue.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) {
                return typedValue.data
            }
        }
        return androidx.core.content.ContextCompat.getColor(context, fallbackColorRes)
    }
}
