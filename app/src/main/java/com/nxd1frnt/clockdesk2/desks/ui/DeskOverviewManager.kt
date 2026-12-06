package com.nxd1frnt.clockdesk2.desks.ui

import android.app.Activity
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.text.InputFilter
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.desks.DeskItem
import com.nxd1frnt.clockdesk2.desks.DeskManager
import com.nxd1frnt.clockdesk2.desks.DeskType
import com.nxd1frnt.clockdesk2.utils.MotionUtils
import com.nxd1frnt.clockdesk2.utils.UiMonetPalette
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager

class DeskOverviewManager(
    private val activity: Activity,
    private val overlayView: View,
    private val deskManager: DeskManager,
    private val previews: DeskPreviewStore,
    private val selectedDeskId: () -> String?,
    private val capturePreviews: () -> Unit,
    private val onOpenDesk: (Int) -> Unit
) {

    private val recyclerDesks: RecyclerView = overlayView.findViewById(R.id.recycler_overview_desks)
    private val btnDone: MaterialButton = overlayView.findViewById(R.id.btn_overview_done)
    private val adapter: OverviewAdapter

    var isVisible: Boolean = false
        private set

    init {
        recyclerDesks.layoutManager = LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false)
        adapter = OverviewAdapter(
            context = activity,
            desks = deskManager.getDesks().toMutableList(),
            previews = previews,
            selectedDeskId = selectedDeskId,
            startDeskId = { deskManager.getStartDeskId() },
            cardHeightProvider = {
                val density = activity.resources.displayMetrics.density
                val maxPx = (240f * density).toInt()
                val h = overlayView.height
                if (h > 0) (h - (136f * density).toInt()).coerceIn((150f * density).toInt(), maxPx) else maxPx
            },
            onOptions = { showOptions(it) },
            onDeskClick = { position ->
                hide()
                onOpenDesk(position)
            },
            onDeleteDesk = { desk ->
                showDeleteConfirm(desk)
            },
            onAddDesk = {
                showAddDeskDialog()
            }
        )
        recyclerDesks.adapter = adapter

        val itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
            0
        ) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val fromPos = viewHolder.bindingAdapterPosition
                val toPos = target.bindingAdapterPosition
                val deskCount = adapter.getDesksCount()
                if (fromPos in 0 until deskCount && toPos in 0 until deskCount) {
                    adapter.moveItem(fromPos, toPos)
                    return true
                }
                return false
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                deskManager.reorderDesks(adapter.getCurrentDesks())
            }

            override fun isLongPressDragEnabled(): Boolean = true
        })
        itemTouchHelper.attachToRecyclerView(recyclerDesks)

        btnDone.setOnClickListener {
            hide()
        }
    }

    fun show() {
        if (isVisible) return
        isVisible = true
        capturePreviews()
        refreshMonetTheme()
        refreshList()
        overlayView.visibility = View.VISIBLE
        if (!MotionUtils.areAnimatorsEnabled()) {
            overlayView.alpha = 1f
            overlayView.scaleX = 1f
            overlayView.scaleY = 1f
            return
        }
        overlayView.alpha = 0f
        overlayView.scaleX = 0.95f
        overlayView.scaleY = 0.95f
        overlayView.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
            .setDuration(250)
            .start()
    }

    fun hide() {
        if (!isVisible) return
        isVisible = false
        if (!MotionUtils.areAnimatorsEnabled()) {
            overlayView.visibility = View.GONE
            return
        }
        overlayView.animate()
            .alpha(0f)
            .scaleX(0.95f)
            .scaleY(0.95f)
            .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
            .setDuration(200)
            .withEndAction {
                overlayView.visibility = View.GONE
            }
            .start()
    }

    fun refreshMonetTheme() {
        val palette = UiMonetThemeManager.getPalette(activity)
        overlayView.setBackgroundColor(ColorUtils.setAlphaComponent(palette.surface, 230))
        overlayView.findViewById<TextView>(R.id.txt_overview_header_title)?.setTextColor(palette.onSurface)
        overlayView.findViewById<TextView>(R.id.txt_overview_header_hint)?.setTextColor(palette.onSurfaceVariant)
        UiMonetThemeManager.styleMaterialButton(btnDone, palette)
        adapter.notifyDataSetChanged()
    }

    fun refreshList() {
        adapter.updateList(deskManager.getDesks())
    }

    private fun showOptions(desk: DeskItem) {
        val actions = mutableListOf<Pair<String, () -> Unit>>(
            activity.getString(R.string.desk_rename) to { showRenameDialog(desk) },
            activity.getString(R.string.desk_duplicate) to {
                capturePreviews()
                deskManager.duplicateDesk(desk.id)?.let { copy ->
                    hide()
                    onOpenDesk(deskManager.getDesks().indexOfFirst { it.id == copy.id })
                }
            },
            activity.getString(R.string.desk_set_start) to { deskManager.setStartDesk(desk.id) }
        )
        if (deskManager.getStartDeskId() != null) {
            actions.add(activity.getString(R.string.desk_resume_last) to { deskManager.setStartDesk(null) })
        }
        val dialog = MaterialAlertDialogBuilder(activity).setTitle(desk.title)
            .setItems(actions.map { it.first }.toTypedArray()) { _, index -> actions[index].second() }
            .setNegativeButton(R.string.cancel, null).create()
        dialog.show()
        UiMonetThemeManager.styleAlertDialog(dialog)
    }

    private fun showRenameDialog(desk: DeskItem) {
        val palette = UiMonetThemeManager.getPalette(activity)
        val density = activity.resources.displayMetrics.density
        val til = TextInputLayout(activity).apply {
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            hint = activity.getString(R.string.desk_name)
        }
        val input = TextInputEditText(til.context).apply {
            setSingleLine(true)
            filters = arrayOf(InputFilter.LengthFilter(80))
            setText(desk.title)
            selectAll()
        }
        til.addView(input, android.widget.LinearLayout.LayoutParams(-1, -2))
        UiMonetThemeManager.styleTextInputLayout(til, palette)
        val padding = (24 * density).toInt()
        val wrapper = android.widget.FrameLayout(activity).apply {
            setPadding(padding, (8 * density).toInt(), padding, 0)
            addView(til)
        }
        val dialog = MaterialAlertDialogBuilder(activity).setTitle(R.string.desk_rename).setView(wrapper)
            .setPositiveButton(R.string.apply, null).setNegativeButton(R.string.cancel, null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                if (deskManager.renameDesk(desk.id, input.text?.toString().orEmpty())) {
                    til.error = null
                    dialog.dismiss()
                } else {
                    til.error = activity.getString(R.string.desk_name_required)
                }
            }
        }
        dialog.show()
        UiMonetThemeManager.styleAlertDialog(dialog, palette)
    }

    private fun showDeleteConfirm(desk: DeskItem) {
        val palette = UiMonetThemeManager.getPalette(activity)
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.delete_desk)
            .setMessage(activity.getString(R.string.delete_desk_confirm, desk.title))
            .setPositiveButton(R.string.delete_desk) { _, _ ->
                deskManager.removeDesk(desk.id)
                refreshList()
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.show()
        UiMonetThemeManager.styleAlertDialog(dialog, palette)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(palette.error)
    }

    private fun showAddDeskDialog() {
        val types = DeskType.entries
        val palette = UiMonetThemeManager.getPalette(activity)
        val density = activity.resources.displayMetrics.density
        val spanCount = if (activity.resources.configuration.screenWidthDp >= 600) 2 else 1

        lateinit var dialog: AlertDialog
        val recycler = RecyclerView(activity).apply {
            layoutManager = GridLayoutManager(activity, spanCount)
            setPadding(
                (12 * density).toInt(),
                (8 * density).toInt(),
                (12 * density).toInt(),
                (4 * density).toInt()
            )
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            adapter = AddDeskTypeAdapter(types, palette) { selectedType ->
                dialog.dismiss()
                val newDesk = deskManager.addDesk(selectedType)
                refreshList()
                hide()
                onOpenDesk(newDesk.order)
            }
        }

        dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.select_desk_type)
            .setView(recycler)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.show()
        UiMonetThemeManager.styleAlertDialog(dialog, palette)
    }

    internal class AddDeskTypeAdapter(
        private val types: List<DeskType>,
        private val palette: UiMonetPalette,
        private val onSelect: (DeskType) -> Unit
    ) : RecyclerView.Adapter<AddDeskTypeAdapter.ViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_add_desk_type, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val type = types[position]
            val density = holder.itemView.resources.displayMetrics.density
            val mask = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16f * density
                setColor(Color.WHITE)
            }
            holder.itemView.background = RippleDrawable(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 32)),
                null,
                mask
            )
            holder.iconBadge.setCardBackgroundColor(palette.secondaryContainer)
            holder.icon.setImageResource(type.iconResId)
            holder.icon.imageTintList = ColorStateList.valueOf(palette.onSecondaryContainer)
            holder.title.setText(type.titleResId)
            holder.title.setTextColor(palette.onSurface)
            holder.desc.setText(type.descriptionResId)
            holder.desc.setTextColor(palette.onSurfaceVariant)
            holder.itemView.setOnClickListener { onSelect(type) }
        }

        override fun getItemCount(): Int = types.size

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val iconBadge: MaterialCardView = view.findViewById(R.id.add_desk_icon_badge)
            val icon: ImageView = view.findViewById(R.id.add_desk_type_icon)
            val title: TextView = view.findViewById(R.id.add_desk_type_title)
            val desc: TextView = view.findViewById(R.id.add_desk_type_desc)
        }
    }

    internal class OverviewAdapter(
        private val context: Context,
        private val desks: MutableList<DeskItem>,
        private val previews: DeskPreviewStore,
        private val selectedDeskId: () -> String?,
        private val startDeskId: () -> String?,
        private val cardHeightProvider: () -> Int,
        private val onOptions: (DeskItem) -> Unit,
        private val onDeskClick: (Int) -> Unit,
        private val onDeleteDesk: (DeskItem) -> Unit,
        private val onAddDesk: () -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        init { setHasStableIds(true) }

        companion object {
            private const val TYPE_DESK = 0
            private const val TYPE_ADD = 1
        }

        fun getDesksCount(): Int = desks.size

        fun getCurrentDesks(): List<DeskItem> = desks.toList()

        fun updateList(newList: List<DeskItem>) {
            desks.clear()
            desks.addAll(newList)
            notifyDataSetChanged()
        }

        fun moveItem(from: Int, to: Int) {
            if (from !in desks.indices || to !in desks.indices) return
            desks.add(to, desks.removeAt(from))
            notifyItemMoved(from, to)
        }

        override fun getItemId(position: Int): Long =
            if (position == desks.size) Long.MIN_VALUE else desks[position].id.hashCode().toLong()

        override fun getItemViewType(position: Int): Int {
            return if (position < desks.size) TYPE_DESK else TYPE_ADD
        }

        override fun getItemCount(): Int = desks.size + 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == TYPE_DESK) {
                val view = LayoutInflater.from(parent.context).inflate(R.layout.item_desk_overview_card, parent, false)
                DeskViewHolder(view)
            } else {
                val view = LayoutInflater.from(parent.context).inflate(R.layout.item_desk_overview_add, parent, false)
                AddViewHolder(view)
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val palette = UiMonetThemeManager.getPalette(context)
            val cardHeight = cardHeightProvider()
            val density = context.resources.displayMetrics.density
            if (holder is DeskViewHolder) {
                val desk = desks[position]
                val lp = holder.card.layoutParams
                if (lp != null && lp.height != cardHeight) {
                    lp.height = cardHeight
                    holder.card.layoutParams = lp
                }
                holder.txtTitle.text = desk.title
                val typeTitle = context.getString(desk.type.titleResId)
                holder.txtType.text = if (desk.id == startDeskId()) context.getString(R.string.desk_start_label, typeTitle) else typeTitle
                holder.imgIcon.setImageResource(desk.type.iconResId)
                holder.preview.setImageBitmap(previews.get(desk))
                holder.btnOptions.setOnClickListener { onOptions(desk) }

                val isSelected = desk.id == selectedDeskId()
                holder.card.isSelected = isSelected
                holder.card.setCardBackgroundColor(if (isSelected) palette.primaryContainer else palette.surfaceContainerHigh)
                holder.card.strokeWidth = if (isSelected) (2.5f * density).toInt() else 0
                holder.card.strokeColor = if (isSelected) palette.primary else palette.outlineVariant
                holder.card.rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 32))
                holder.txtTitle.setTextColor(if (isSelected) palette.onPrimaryContainer else palette.onSurface)
                holder.txtType.setTextColor(if (isSelected) palette.onPrimaryContainer else palette.onSurfaceVariant)
                holder.imgIcon.imageTintList = ColorStateList.valueOf(if (isSelected) palette.onPrimaryContainer else palette.primary)
                holder.btnOptions.imageTintList = ColorStateList.valueOf(if (isSelected) palette.onPrimaryContainer else palette.onSurfaceVariant)
                holder.btnDelete.imageTintList = ColorStateList.valueOf(palette.error)
                holder.dragHandle.imageTintList = ColorStateList.valueOf(if (isSelected) palette.onPrimaryContainer else palette.onSurfaceVariant)

                holder.btnDelete.visibility = if (desks.size > 1) View.VISIBLE else View.GONE
                holder.btnDelete.setOnClickListener {
                    onDeleteDesk(desk)
                }

                holder.card.setOnClickListener {
                    val currentPosition = desks.indexOfFirst { it.id == desk.id }
                    if (currentPosition >= 0) onDeskClick(currentPosition)
                }
            } else if (holder is AddViewHolder) {
                val lp = holder.card.layoutParams
                if (lp != null && lp.height != cardHeight) {
                    lp.height = cardHeight
                    holder.card.layoutParams = lp
                }
                holder.card.setCardBackgroundColor(palette.surfaceContainer)
                holder.card.strokeColor = palette.outline
                holder.card.rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 32))
                holder.imgAdd.imageTintList = ColorStateList.valueOf(palette.primary)
                holder.txtAdd.setTextColor(palette.onSurface)
                holder.card.setOnClickListener {
                    onAddDesk()
                }
            }
        }

        class DeskViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val card: MaterialCardView = view.findViewById(R.id.card_overview_desk)
            val imgIcon: ImageView = view.findViewById(R.id.img_overview_icon)
            val preview: ImageView = view.findViewById(R.id.img_overview_preview)
            val btnOptions: ImageView = view.findViewById(R.id.btn_overview_options)
            val txtTitle: TextView = view.findViewById(R.id.txt_overview_title)
            val txtType: TextView = view.findViewById(R.id.txt_overview_type)
            val btnDelete: ImageView = view.findViewById(R.id.btn_overview_delete)
            val dragHandle: ImageView = view.findViewById(R.id.img_overview_drag_handle)
        }

        class AddViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val card: MaterialCardView = view.findViewById(R.id.card_overview_add_desk)
            val imgAdd: ImageView = view.findViewById(R.id.img_overview_add_icon)
            val txtAdd: TextView = view.findViewById(R.id.txt_overview_add_title)
        }
    }
}
