package com.nxd1frnt.clockdesk2.ui.adapters

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.utils.ColorItem
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import kotlin.math.roundToInt

/**
 * Returns high-contrast ink ([Color.BLACK] or [Color.WHITE]) for content rendered on [backgroundColor].
 */
internal fun contrastingInkColor(backgroundColor: Int): Int {
    return if (ColorUtils.calculateLuminance(backgroundColor) > 0.5) Color.BLACK else Color.WHITE
}

class ColorAdapter(
    private var items: List<ColorItem>,
    private var selectedColor: Int,
    private var useDynamic: Boolean,
    private var selectedRole: String?,
    private val onColorSelected: (ColorItem) -> Unit,
    private val onColorLongClick: ((ColorItem.Solid) -> Unit)? = null
) : RecyclerView.Adapter<ColorAdapter.ColorViewHolder>() {

    class ColorViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val colorPreview: View = itemView.findViewById(R.id.color_preview)
        val selectionRing: View = itemView.findViewById(R.id.selection_ring)
        val icon: ImageView = itemView.findViewById(R.id.color_icon)
    }

    fun updateSelection(newColor: Int, newUseDynamic: Boolean, newRole: String?) {
        this.selectedColor = newColor
        this.useDynamic = newUseDynamic
        this.selectedRole = newRole
        notifyDataSetChanged()
    }

    fun updateData(newItems: List<ColorItem>, newColor: Int, newUseDynamic: Boolean, newRole: String?) {
        this.items = newItems
        this.selectedColor = newColor
        this.useDynamic = newUseDynamic
        this.selectedRole = newRole
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ColorViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_color, parent, false)
        return ColorViewHolder(view)
    }

    private fun dpToPx(context: Context, dp: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            context.resources.displayMetrics
        )
    }

    override fun onBindViewHolder(holder: ColorViewHolder, position: Int) {
        val item = items[position]
        val context = holder.itemView.context
        val palette = UiMonetThemeManager.getPalette(context)

        val previewBackground = AppCompatResources.getDrawable(context, R.drawable.item_font_card)
        val drawable = previewBackground?.mutate() as? GradientDrawable

        val ringBackground = AppCompatResources.getDrawable(context, R.drawable.color_selection_ring)?.mutate()
        holder.selectionRing.background = ringBackground

        val outlineStrokePx = dpToPx(context, 1f).roundToInt().coerceAtLeast(1)
        val ringStrokePx = dpToPx(context, 2.5f).roundToInt().coerceAtLeast(2)

        var isSelected = false
        var swatchColor = palette.surfaceVariant

        when (item) {
            is ColorItem.Dynamic -> {
                swatchColor = item.color
                isSelected = useDynamic && selectedRole == item.roleKey
                drawable?.setColor(swatchColor)
                drawable?.setStroke(outlineStrokePx, palette.outlineVariant)

                holder.icon.visibility = View.VISIBLE
                holder.icon.setImageResource(if (isSelected) R.drawable.ic_check else R.drawable.ic_auto_awesome)
                holder.icon.setColorFilter(contrastingInkColor(swatchColor))
                holder.itemView.contentDescription = context.getString(R.string.cd_color_dynamic, item.name)
            }
            is ColorItem.Solid -> {
                swatchColor = item.color
                isSelected = !useDynamic && selectedColor == item.color
                drawable?.setColor(swatchColor)
                drawable?.setStroke(outlineStrokePx, palette.outlineVariant)

                if (isSelected) {
                    holder.icon.visibility = View.VISIBLE
                    holder.icon.setImageResource(R.drawable.ic_check)
                    holder.icon.setColorFilter(contrastingInkColor(swatchColor))
                } else {
                    holder.icon.visibility = View.GONE
                }

                val hex = String.format("#%06X", 0xFFFFFF and item.color)
                val descRes = if (item.isCustom) R.string.cd_color_custom else R.string.cd_color_solid
                holder.itemView.contentDescription = context.getString(descRes, hex)
            }
            is ColorItem.AddNew -> {
                drawable?.setColor(palette.surfaceVariant)
                drawable?.setStroke(outlineStrokePx, palette.outlineVariant)

                holder.icon.visibility = View.VISIBLE
                holder.icon.setImageResource(R.drawable.ic_palette_swatch)
                holder.icon.setColorFilter(palette.onSurfaceVariant)
                holder.itemView.contentDescription = context.getString(R.string.custom_color)

                isSelected = false
            }
        }

        drawable?.cornerRadius = dpToPx(context, if (isSelected) 12f else 20f)
        holder.colorPreview.background = drawable

        holder.icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        holder.itemView.isSelected = isSelected

        if (isSelected) {
            holder.selectionRing.visibility = View.VISIBLE
            (holder.selectionRing.background as? GradientDrawable)?.apply {
                shape = GradientDrawable.RECTANGLE
                setStroke(ringStrokePx, palette.primary)
                cornerRadius = dpToPx(context, 16f)
            }
        } else {
            holder.selectionRing.visibility = View.GONE
        }

        holder.itemView.setOnClickListener {
            onColorSelected(item)
        }

        if (item is ColorItem.Solid && item.isCustom && onColorLongClick != null) {
            holder.itemView.setOnLongClickListener {
                onColorLongClick.invoke(item)
                true
            }
        } else {
            holder.itemView.setOnLongClickListener(null)
        }
    }

    override fun getItemCount(): Int = items.size
}