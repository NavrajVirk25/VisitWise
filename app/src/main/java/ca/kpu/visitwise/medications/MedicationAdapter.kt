package ca.kpu.visitwise.medications

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ca.kpu.visitwise.R
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.databinding.ItemMedicationBinding
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors

/**
 * Shows one outlined card per medication in [MedicationsActivity]'s list.
 *
 * A ListAdapter compares each new list with the old one on a background thread (using
 * [DiffCallback]) and only redraws the cards that changed, with an animation.
 *
 * @param formatter Builds the dose and refill text.
 * @param onStopClick Called when "Stop taking" is picked in a card's menu.
 * @param onDeleteClick Called when "Delete" is picked in a card's menu.
 */
class MedicationAdapter(
    private val formatter: MedicationFormatter,
    private val onStopClick: (Medication) -> Unit,
    private val onDeleteClick: (Medication) -> Unit,
) : ListAdapter<MedicationListItem, MedicationAdapter.MedicationViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MedicationViewHolder {
        val binding = ItemMedicationBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return MedicationViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MedicationViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    /** Holds the views of one card so they are looked up once, not on every scroll. */
    inner class MedicationViewHolder(
        private val binding: ItemMedicationBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /** Fills the card with [item]'s name, dose, refill date and menu. */
        fun bind(item: MedicationListItem) {
            val medication = item.medication
            val context = binding.root.context
            binding.textTitle.text = formatter.title(medication)
            binding.textDose.text = formatter.doseSummary(medication)
            bindRefill(item)
            binding.buttonMore.contentDescription =
                context.getString(R.string.medication_more_options, medication.name)
            binding.buttonMore.setOnClickListener { anchor -> showMenu(anchor, medication) }
        }

        /**
         * Shows the refill date, or hides the row when it is unknown. When the refill is due
         * soon the text turns the warning colour and a warning icon appears, so the meaning
         * does not depend on colour alone.
         */
        private fun bindRefill(item: MedicationListItem) {
            val refillDate = item.refillDate
            binding.layoutRefill.isVisible = refillDate != null
            if (refillDate == null) return

            binding.textRefill.text = formatter.refillBy(refillDate)
            binding.imageRefillWarning.isVisible = item.refillSoon
            // Both branches set a colour because a recycled card may still have the other one.
            val textColor = if (item.refillSoon) {
                ContextCompat.getColor(binding.root.context, R.color.on_warning)
            } else {
                MaterialColors.getColor(binding.textRefill, MaterialR.attr.colorOnSurfaceVariant)
            }
            binding.textRefill.setTextColor(textColor)
        }

        private fun showMenu(anchor: View, medication: Medication) {
            PopupMenu(anchor.context, anchor).apply {
                inflate(R.menu.menu_medication_item)
                setOnMenuItemClickListener { menuItem ->
                    when (menuItem.itemId) {
                        R.id.action_stop_taking -> onStopClick(medication)
                        R.id.action_delete -> onDeleteClick(medication)
                    }
                    true
                }
                show()
            }
        }
    }

    /** Tells ListAdapter which rows are the same medication and whether their content changed. */
    private object DiffCallback : DiffUtil.ItemCallback<MedicationListItem>() {
        override fun areItemsTheSame(oldItem: MedicationListItem, newItem: MedicationListItem): Boolean =
            oldItem.medication.id == newItem.medication.id

        override fun areContentsTheSame(oldItem: MedicationListItem, newItem: MedicationListItem): Boolean =
            oldItem == newItem
    }
}
