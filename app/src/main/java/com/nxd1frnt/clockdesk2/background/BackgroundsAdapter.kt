package com.nxd1frnt.clockdesk2.background

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.google.android.material.card.MaterialCardView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.background.provider.BackgroundPayload
import com.nxd1frnt.clockdesk2.background.provider.BackgroundProviderManager
import com.nxd1frnt.clockdesk2.background.provider.DynamicGradientBackgroundProvider
import com.nxd1frnt.clockdesk2.background.provider.SolidColorBackgroundProvider
import com.nxd1frnt.clockdesk2.utils.MotionUtils
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import com.nxd1frnt.clockdesk2.utils.UiMonetPalette

class BackgroundsAdapter(
    private val context: Context,
    var items: List<String>,
    private val onClick: (String) -> Unit,
    private val onLongClick: (String) -> Unit,
    @Suppress("unused") private val onSettingsClick: ((String) -> Unit)? = null
) : RecyclerView.Adapter<BackgroundsAdapter.VH>() {

    companion object {
        const val PAYLOAD_SELECTION = "selection"
    }

    var selectedId: String? = null

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.background_card)
        val thumb: ImageView = view.findViewById(R.id.background_thumbnail)
        val selectionBadge: ImageView = view.findViewById(R.id.selection_badge)
        val pluginBadge: ImageView = view.findViewById(R.id.plugin_badge)
        var radiusAnimator: ValueAnimator? = null
        var strokeAnimator: ValueAnimator? = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_background, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_SELECTION)) {
            val id = items[position]
            val itemCtx = holder.itemView.context
            val palette = UiMonetThemeManager.getPalette(itemCtx)
            val isSelected = (id == selectedId && id != "__ADD__")
            applySelectionState(holder, itemCtx, palette, isSelected, animate = true)
            updateContentDescription(holder, itemCtx, id, isSelected)
            return
        }
        super.onBindViewHolder(holder, position, payloads)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val id = items[position]
        val itemCtx = holder.itemView.context
        val palette = UiMonetThemeManager.getPalette(itemCtx)
        val isSelected = (id == selectedId && id != "__ADD__")

        cancelItemAnimations(holder)

        // Reset recycled thumbnail state
        holder.thumb.background = null
        holder.card.setCardBackgroundColor(palette.surfaceContainerHighest)
        holder.card.rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 32))

        applySelectionState(holder, itemCtx, palette, isSelected, animate = false)

        try {
            when (id) {
                "__ADD__" -> {
                    Glide.with(context).clear(holder.thumb)
                    holder.pluginBadge.visibility = View.GONE
                    holder.card.setCardBackgroundColor(palette.surfaceContainer)
                    holder.card.strokeColor = palette.outline
                    holder.thumb.setImageResource(R.drawable.baseline_add_photo_alternate_24)
                    holder.thumb.scaleType = ImageView.ScaleType.CENTER_INSIDE
                    holder.thumb.imageTintList = ColorStateList.valueOf(palette.onSurfaceVariant)
                    holder.itemView.setOnLongClickListener(null)
                }
                "__DEFAULT_GRADIENT__",
                DynamicGradientBackgroundProvider.ID -> {
                    holder.pluginBadge.visibility = View.GONE
                    holder.thumb.imageTintList = null
                    holder.thumb.scaleType = ImageView.ScaleType.CENTER_CROP
                    Glide.with(context)
                        .load(R.drawable.gradient_background)
                        .centerCrop()
                        .into(holder.thumb)
                    holder.itemView.setOnLongClickListener(null)
                }
                SolidColorBackgroundProvider.ID -> {
                    Glide.with(context).clear(holder.thumb)
                    holder.pluginBadge.visibility = View.GONE
                    val color = SolidColorBackgroundProvider().getColor(context)
                    holder.card.setCardBackgroundColor(color)
                    holder.thumb.setImageResource(R.drawable.ic_palette_swatch)
                    holder.thumb.scaleType = ImageView.ScaleType.CENTER_INSIDE
                    val isLight = ColorUtils.calculateLuminance(color) > 0.5
                    val iconTint = if (isLight) Color.BLACK else Color.WHITE
                    holder.thumb.imageTintList = ColorStateList.valueOf(iconTint)
                    holder.itemView.setOnLongClickListener {
                        onLongClick(id)
                        true
                    }
                }
                else -> {
                    if (id.startsWith("external:")) {
                        val plugin = BackgroundProviderManager.getInstance(context)
                            .getExternalProviders().firstOrNull { it.id == id }

                        val previewModel = plugin?.getPreviewModel(context)
                        if (previewModel != null) {
                            holder.thumb.imageTintList = null
                            holder.thumb.scaleType = ImageView.ScaleType.CENTER_CROP
                            val isBitmapPreview = previewModel is Bitmap
                            Glide.with(context)
                                .load(previewModel)
                                .centerCrop()
                                .diskCacheStrategy(if (isBitmapPreview) DiskCacheStrategy.NONE else DiskCacheStrategy.AUTOMATIC)
                                .skipMemoryCache(isBitmapPreview)
                                .into(holder.thumb)

                            val pluginIcon = plugin.getPluginIcon(context)
                            if (pluginIcon != null) {
                                holder.pluginBadge.visibility = View.VISIBLE
                                holder.pluginBadge.backgroundTintList = ColorStateList.valueOf(
                                    ColorUtils.setAlphaComponent(palette.surfaceContainerHighest, 230)
                                )
                                holder.pluginBadge.setImageDrawable(pluginIcon)
                                if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && pluginIcon is AdaptiveIconDrawable) ||
                                    pluginIcon is BitmapDrawable
                                ) {
                                    holder.pluginBadge.imageTintList = null
                                } else {
                                    holder.pluginBadge.imageTintList = ColorStateList.valueOf(palette.onSurface)
                                }
                            } else {
                                holder.pluginBadge.visibility = View.GONE
                            }
                        } else {
                            holder.pluginBadge.visibility = View.GONE
                            Glide.with(context).clear(holder.thumb)
                            val payload = plugin?.getCurrentPayload(context)
                            if (payload is BackgroundPayload.SolidColor) {
                                holder.card.setCardBackgroundColor(payload.color)
                                val isLight = ColorUtils.calculateLuminance(payload.color) > 0.5
                                val iconTint = if (isLight) Color.BLACK else Color.WHITE
                                holder.thumb.imageTintList = ColorStateList.valueOf(iconTint)
                            } else {
                                holder.thumb.imageTintList = ColorStateList.valueOf(palette.primary)
                            }
                            holder.thumb.scaleType = ImageView.ScaleType.CENTER_INSIDE
                            holder.thumb.setImageDrawable(
                                plugin?.getPluginIcon(context)
                                    ?: ContextCompat.getDrawable(context, R.drawable.ic_layers)
                            )
                        }
                        holder.itemView.setOnLongClickListener {
                            onLongClick(id)
                            true
                        }
                    } else {
                        holder.pluginBadge.visibility = View.GONE
                        holder.thumb.imageTintList = null
                        holder.thumb.scaleType = ImageView.ScaleType.CENTER_CROP
                        Glide.with(context)
                            .load(Uri.parse(id))
                            .centerCrop()
                            .into(holder.thumb)
                        holder.itemView.setOnLongClickListener {
                            onLongClick(id)
                            true
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // ignore and leave fallback thumbnail
        }

        updateContentDescription(holder, itemCtx, id, isSelected)

        holder.itemView.setOnClickListener {
            onClick(id)
            if (id != "__ADD__") {
                updateSelection(id)
            }
        }
    }

    private fun cancelItemAnimations(holder: VH) {
        holder.radiusAnimator?.cancel()
        holder.radiusAnimator = null
        holder.strokeAnimator?.cancel()
        holder.strokeAnimator = null
        holder.card.animate().cancel()
        holder.selectionBadge.animate().cancel()
        holder.card.scaleX = 1f
        holder.card.scaleY = 1f
        holder.selectionBadge.alpha = 1f
        holder.selectionBadge.scaleX = 1f
        holder.selectionBadge.scaleY = 1f
    }

    private fun applySelectionState(
        holder: VH,
        itemCtx: Context,
        palette: UiMonetPalette,
        isSelected: Boolean,
        animate: Boolean
    ) {
        val targetRadius = dpToPx(itemCtx, if (isSelected) 24f else 16f)
        val targetStroke = dpToPx(itemCtx, if (isSelected) 3f else 1f).toInt()
        val targetStrokeColor = if (isSelected) palette.primary else palette.outlineVariant

        if (!animate || !MotionUtils.areAnimatorsEnabled()) {
            cancelItemAnimations(holder)
            holder.card.radius = targetRadius
            holder.card.strokeWidth = targetStroke
            holder.card.strokeColor = targetStrokeColor
            if (isSelected) {
                holder.selectionBadge.visibility = View.VISIBLE
                holder.selectionBadge.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(palette.primary)
                }
                holder.selectionBadge.imageTintList = ColorStateList.valueOf(palette.onPrimary)
            } else {
                holder.selectionBadge.visibility = View.GONE
            }
            return
        }

        holder.radiusAnimator?.cancel()
        holder.strokeAnimator?.cancel()
        holder.card.animate().cancel()
        holder.selectionBadge.animate().cancel()

        holder.card.strokeColor = targetStrokeColor

        val startRadius = holder.card.radius
        holder.radiusAnimator = ValueAnimator.ofFloat(startRadius, targetRadius).apply {
            duration = 240L
            interpolator = MotionUtils.EMPHASIZED
            addUpdateListener { anim ->
                holder.card.radius = anim.animatedValue as Float
            }
            start()
        }

        val startStroke = holder.card.strokeWidth
        holder.strokeAnimator = ValueAnimator.ofInt(startStroke, targetStroke).apply {
            duration = 200L
            interpolator = MotionUtils.EMPHASIZED
            addUpdateListener { anim ->
                holder.card.strokeWidth = anim.animatedValue as Int
            }
            start()
        }

        if (isSelected) {
            holder.selectionBadge.visibility = View.VISIBLE
            holder.selectionBadge.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(palette.primary)
            }
            holder.selectionBadge.imageTintList = ColorStateList.valueOf(palette.onPrimary)
            holder.selectionBadge.alpha = 0f
            holder.selectionBadge.scaleX = 0.4f
            holder.selectionBadge.scaleY = 0.4f
            holder.selectionBadge.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260L)
                .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                .start()

            holder.card.scaleX = 0.96f
            holder.card.scaleY = 0.96f
            holder.card.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260L)
                .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                .start()
        } else {
            if (holder.selectionBadge.visibility == View.VISIBLE) {
                holder.selectionBadge.animate()
                    .alpha(0f)
                    .scaleX(0.5f)
                    .scaleY(0.5f)
                    .setDuration(140L)
                    .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
                    .withEndAction {
                        holder.selectionBadge.visibility = View.GONE
                        holder.selectionBadge.alpha = 1f
                        holder.selectionBadge.scaleX = 1f
                        holder.selectionBadge.scaleY = 1f
                    }
                    .start()
            }
        }
    }

    private fun updateContentDescription(holder: VH, itemCtx: Context, id: String, isSelected: Boolean) {
        val baseDescription = when (id) {
            "__ADD__" -> itemCtx.getString(R.string.add_background_desc)
            "__DEFAULT_GRADIENT__",
            DynamicGradientBackgroundProvider.ID -> itemCtx.getString(R.string.backgrounds_title)
            SolidColorBackgroundProvider.ID -> itemCtx.getString(R.string.edit_color)
            else -> if (id.startsWith("external:")) {
                BackgroundProviderManager.getInstance(context)
                    .getExternalProviders().firstOrNull { it.id == id }?.displayName
                    ?: itemCtx.getString(R.string.external_plugin_desc)
            } else {
                itemCtx.getString(R.string.background_image)
            }
        }
        holder.itemView.isSelected = isSelected
        holder.itemView.contentDescription = if (isSelected) {
            "$baseDescription, ${itemCtx.getString(R.string.background_selected_desc)}"
        } else {
            baseDescription
        }
    }

    override fun getItemCount(): Int = items.size

    fun updateItems(newItems: List<String>) {
        items = newItems
        notifyDataSetChanged()
    }

    fun updateSelection(newId: String?) {
        val prevId = selectedId
        if (prevId == newId) return
        selectedId = newId

        val prevIndex = if (prevId != null) items.indexOf(prevId) else -1
        val newIndex = if (newId != null) items.indexOf(newId) else -1

        if (prevIndex < 0 && newIndex < 0) {
            notifyDataSetChanged()
            return
        }
        if (prevIndex >= 0) notifyItemChanged(prevIndex, PAYLOAD_SELECTION)
        if (newIndex >= 0) notifyItemChanged(newIndex, PAYLOAD_SELECTION)
    }

    private fun dpToPx(context: Context, dp: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.resources.displayMetrics)
    }
}
