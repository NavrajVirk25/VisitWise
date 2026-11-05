package ca.kpu.visitwise.tracking

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ca.kpu.visitwise.R
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.databinding.ItemHealthEntryBinding

/**
 * Shows one outlined card per entry in [HealthLogActivity]'s list.
 *
 * A ListAdapter compares each new list with the old one on a background thread (using
 * [DiffCallback]) and only redraws the rows that changed, with an animation.
 *
 * @param formatter Builds the value and time text.
 * @param onDeleteClick Called when "Delete" is picked in a row's menu.
 */
class HealthEntryAdapter(
    private val formatter: HealthFormatter,
    private val onDeleteClick: (HealthEntry) -> Unit,
) : ListAdapter<HealthLogItem, HealthEntryAdapter.EntryViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EntryViewHolder {
        val binding = ItemHealthEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return EntryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: EntryViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    /** Holds the views of one row so they are looked up once, not on every scroll. */
    inner class EntryViewHolder(
        private val binding: ItemHealthEntryBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /** Fills the row with [item]'s value, severity, time, flag and menu. */
        fun bind(item: HealthLogItem) {
            val entry = item.entry
            val value = formatter.value(entry)
            val time = formatter.dateTime(entry.recordedAt)
            binding.textValue.text = value
            binding.textTime.text = time
            bindSeverity(entry)
            bindFlag(item.flag)
            binding.buttonMore.contentDescription =
                binding.root.context.getString(R.string.health_entry_more_options, value, time)
            binding.buttonMore.setOnClickListener { anchor -> showMenu(anchor, entry) }
        }

        /** Shows "Severity 8 of 10" for a symptom and hides the line for readings. */
        private fun bindSeverity(entry: HealthEntry) {
            val severity = entry.severity
            val showSeverity = entry.type == HealthEntryType.SYMPTOM && severity != null
            binding.textDetail.isVisible = showSeverity
            if (showSeverity && severity != null) {
                binding.textDetail.text = formatter.severity(severity)
            }
        }

        /** Shows an icon and a label when the entry is outside the usual range; hides them otherwise. */
        private fun bindFlag(flag: HealthFlag) {
            binding.layoutFlag.isVisible = flag != HealthFlag.NORMAL
            val look = flagLook(flag) ?: return
            binding.imageFlag.setImageResource(look.iconRes)
            binding.textFlag.setText(look.labelRes)
        }

        private fun showMenu(anchor: View, entry: HealthEntry) {
            PopupMenu(anchor.context, anchor).apply {
                inflate(R.menu.menu_health_entry_item)
                setOnMenuItemClickListener { menuItem ->
                    if (menuItem.itemId == R.id.action_delete_entry) onDeleteClick(entry)
                    true
                }
                show()
            }
        }
    }

    /** The icon and label shown for a flag. */
    private data class FlagLook(@DrawableRes val iconRes: Int, @StringRes val labelRes: Int)

    /** An up arrow for high, a down arrow for low, a warning sign for severe; null for normal. */
    private fun flagLook(flag: HealthFlag): FlagLook? = when (flag) {
        HealthFlag.HIGH -> FlagLook(R.drawable.ic_arrow_upward, R.string.health_flag_high)
        HealthFlag.LOW -> FlagLook(R.drawable.ic_arrow_downward, R.string.health_flag_low)
        HealthFlag.SEVERE -> FlagLook(R.drawable.ic_warning, R.string.health_flag_severe)
        HealthFlag.NORMAL -> null
    }

    /** Tells ListAdapter which rows are the same entry and whether their content changed. */
    private object DiffCallback : DiffUtil.ItemCallback<HealthLogItem>() {
        override fun areItemsTheSame(oldItem: HealthLogItem, newItem: HealthLogItem): Boolean =
            oldItem.entry.id == newItem.entry.id

        override fun areContentsTheSame(oldItem: HealthLogItem, newItem: HealthLogItem): Boolean =
            oldItem == newItem
    }
}
