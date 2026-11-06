package ca.kpu.visitwise.visits

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.MenuRes
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.shortDateText
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.databinding.ItemVisitChecklistBinding

/**
 * A menu shown from each checklist row's three-dot button.
 *
 * @property menuRes The menu to show.
 * @property onItemClick Called with the menu item's ID and the row's [VisitItem].
 */
class ChecklistMenu(
    @param:MenuRes val menuRes: Int,
    val onItemClick: (menuItemId: Int, item: VisitItem) -> Unit,
)

/**
 * Shows follow-ups or questions as a checklist. Ticking a box reports it straight away, so the
 * screen can save it.
 *
 * Used by the visit detail screen (follow-ups and questions) and the prepare screen
 * (questions, which also have an edit and delete menu).
 *
 * @param onCheckedChange Called when the user ticks or unticks an item.
 * @param menu The menu for each row, or null when rows have no menu.
 */
class VisitItemAdapter(
    private val onCheckedChange: (VisitItem, Boolean) -> Unit,
    private val menu: ChecklistMenu? = null,
) : ListAdapter<VisitItem, VisitItemAdapter.ItemViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ItemViewHolder {
        val binding = ItemVisitChecklistBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ItemViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ItemViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    /** Holds the views of one row so they are looked up once, not on every scroll. */
    inner class ItemViewHolder(
        private val binding: ItemVisitChecklistBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /** Fills the row with [item]'s text, tick and due date, and connects its menu. */
        fun bind(item: VisitItem) {
            val context = binding.root.context
            // The listener is removed before setting the tick: a recycled row would otherwise
            // report the old row's tick as a change made by the user.
            binding.checkboxItem.setOnCheckedChangeListener(null)
            binding.checkboxItem.text = item.text
            binding.checkboxItem.isChecked = item.done
            binding.checkboxItem.setOnCheckedChangeListener { _, isChecked -> onCheckedChange(item, isChecked) }

            val dueDate = item.dueDate
            binding.textDue.isVisible = dueDate != null
            if (dueDate != null) {
                binding.textDue.text = context.getString(R.string.visit_item_due, shortDateText(dueDate))
            }

            binding.buttonMore.isVisible = menu != null
            binding.buttonMore.contentDescription = context.getString(R.string.prepare_question_more_options, item.text)
            binding.buttonMore.setOnClickListener { anchor -> menu?.let { showMenu(anchor, it, item) } }
        }

        private fun showMenu(anchor: View, menu: ChecklistMenu, item: VisitItem) {
            PopupMenu(anchor.context, anchor).apply {
                inflate(menu.menuRes)
                setOnMenuItemClickListener { menuItem ->
                    menu.onItemClick(menuItem.itemId, item)
                    true
                }
                show()
            }
        }
    }

    /** Tells ListAdapter which rows are the same item and whether their content changed. */
    private object DiffCallback : DiffUtil.ItemCallback<VisitItem>() {
        override fun areItemsTheSame(oldItem: VisitItem, newItem: VisitItem): Boolean = oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: VisitItem, newItem: VisitItem): Boolean = oldItem == newItem
    }
}
