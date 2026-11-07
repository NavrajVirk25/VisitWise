package ca.kpu.visitwise.visits

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ca.kpu.visitwise.R
import ca.kpu.visitwise.ai.showSummaryStatus
import ca.kpu.visitwise.ai.summaryStatusOf
import ca.kpu.visitwise.core.shortDateText
import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.databinding.ItemVisitBinding

/**
 * Shows one card per completed visit in [VisitSummaryActivity]'s list: its date, reason, how
 * many of its follow-ups are done, and whether it was recorded and summarised.
 *
 * @param onVisitClick Called when a card is tapped.
 */
class VisitAdapter(
    private val onVisitClick: (Visit) -> Unit,
) : ListAdapter<VisitListItem, VisitAdapter.VisitViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VisitViewHolder {
        val binding = ItemVisitBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VisitViewHolder(binding)
    }

    override fun onBindViewHolder(holder: VisitViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    /** Holds the views of one card so they are looked up once, not on every scroll. */
    inner class VisitViewHolder(
        private val binding: ItemVisitBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /** Fills the card with [item]'s date, reason, follow-up progress and summary status. */
        fun bind(item: VisitListItem) {
            binding.textDate.text = shortDateText(item.visit.date)
            binding.textReason.text = item.visit.reason
            binding.textFollowUps.isVisible = item.followUpsTotal > 0
            binding.textFollowUps.text = binding.root.resources.getQuantityString(
                R.plurals.visit_follow_ups_done,
                item.followUpsTotal,
                item.followUpsDone,
                item.followUpsTotal,
            )
            binding.textSummaryStatus.showSummaryStatus(summaryStatusOf(item.visit))
            binding.root.setOnClickListener { onVisitClick(item.visit) }
        }
    }

    /** Tells ListAdapter which cards are the same visit and whether their content changed. */
    private object DiffCallback : DiffUtil.ItemCallback<VisitListItem>() {
        override fun areItemsTheSame(oldItem: VisitListItem, newItem: VisitListItem): Boolean =
            oldItem.visit.id == newItem.visit.id

        override fun areContentsTheSame(oldItem: VisitListItem, newItem: VisitListItem): Boolean = oldItem == newItem
    }
}
