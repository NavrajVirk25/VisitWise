package ca.kpu.visitwise.visits

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.shortDateText
import ca.kpu.visitwise.databinding.ItemFollowUpDraftBinding

/**
 * Shows the follow-ups added on [RecordVisitActivity]'s form, each with a remove button.
 *
 * @param onRemoveClick Called with the row's position when its remove button is pressed.
 */
class FollowUpDraftAdapter(
    private val onRemoveClick: (Int) -> Unit,
) : ListAdapter<FollowUpDraft, FollowUpDraftAdapter.DraftViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DraftViewHolder {
        val binding = ItemFollowUpDraftBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return DraftViewHolder(binding)
    }

    override fun onBindViewHolder(holder: DraftViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    /** Holds the views of one row so they are looked up once, not on every scroll. */
    inner class DraftViewHolder(
        private val binding: ItemFollowUpDraftBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /** Fills the row with [draft]'s text and due date, and connects its remove button. */
        fun bind(draft: FollowUpDraft) {
            val context = binding.root.context
            binding.textFollowUp.text = draft.text
            val dueDate = draft.dueDate
            binding.textDue.isVisible = dueDate != null
            if (dueDate != null) {
                binding.textDue.text = context.getString(R.string.visit_item_due, shortDateText(dueDate))
            }
            binding.buttonRemove.contentDescription =
                context.getString(R.string.record_visit_remove_follow_up, draft.text)
            binding.buttonRemove.setOnClickListener {
                // The position now, not when the row was bound: rows above may have been removed.
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) onRemoveClick(position)
            }
        }
    }

    /**
     * Drafts have no ID yet, so two rows are the same follow-up when they hold the same text and
     * date. That is enough for the add and remove animations.
     */
    private object DiffCallback : DiffUtil.ItemCallback<FollowUpDraft>() {
        override fun areItemsTheSame(oldItem: FollowUpDraft, newItem: FollowUpDraft): Boolean = oldItem == newItem

        override fun areContentsTheSame(oldItem: FollowUpDraft, newItem: FollowUpDraft): Boolean = oldItem == newItem
    }
}
