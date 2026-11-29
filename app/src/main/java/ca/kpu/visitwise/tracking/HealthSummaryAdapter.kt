package ca.kpu.visitwise.tracking

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ca.kpu.visitwise.R
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.databinding.ItemHealthSummaryBinding

/**
 * What the top of the health log list shows for the selected [type]: the [summary] card, or the
 * empty state when [HealthSummary.latest] is null. [bmi] is shown when it is not null, and
 * [chart] below the summary when it is not null (every type but symptoms).
 */
data class HealthLogHeader(
    val type: HealthEntryType,
    val summary: HealthSummary,
    val bmi: BmiReading? = null,
    val chart: TrendChart? = null,
)

/**
 * Shows the summary card (or the empty state) as the first item of the health log list.
 *
 * It holds at most one item. [HealthLogActivity] joins it with [HealthEntryAdapter] in a
 * ConcatAdapter, so the summary and the entries scroll together as one list.
 *
 * @param formatter Builds the value, average and time text.
 */
class HealthSummaryAdapter(
    private val formatter: HealthFormatter,
) : ListAdapter<HealthLogHeader, HealthSummaryAdapter.SummaryViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SummaryViewHolder {
        val binding = ItemHealthSummaryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return SummaryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: SummaryViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    /** Holds the summary's views so they are looked up once. */
    inner class SummaryViewHolder(
        private val binding: ItemHealthSummaryBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        init {
            // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
            ViewCompat.setAccessibilityHeading(binding.textLatestLabel, true)
            ViewCompat.setAccessibilityHeading(binding.textEmptyTitle, true)
            ViewCompat.setAccessibilityHeading(binding.textChartTitle, true)
        }

        /** Shows [header]'s summary and chart, or its empty state when there are no entries. */
        fun bind(header: HealthLogHeader) {
            val latest = header.summary.latest
            binding.cardSummary.isVisible = latest != null
            binding.textRangesNote.isVisible = latest != null
            binding.layoutEmpty.isVisible = latest == null
            binding.cardChart.isVisible = latest != null && header.chart != null
            if (latest == null) {
                bindEmpty(header.type)
            } else {
                binding.textLatestValue.text = formatter.latest(latest)
                binding.textLatestTime.text = formatter.dateTime(latest.recordedAt)
                bindWeek(header.type, header.summary)
                bindBmi(header.bmi)
                header.chart?.let(::bindChart)
            }
        }

        /** The chart with its key, or a short message when there are too few readings to draw it. */
        private fun bindChart(chart: TrendChart) {
            binding.textChartTitle.text = formatter.chartTitle(chart.type)
            val trend = chart.trend
            val keyRes = chartKeyFor(chart)
            binding.chartTrend.isVisible = trend != null
            binding.textChartKey.isVisible = trend != null && keyRes != null
            binding.textChartTooFew.isVisible = trend == null
            if (trend == null) return
            binding.chartTrend.show(chart, formatter.chartLabels(chart))
            binding.chartTrend.contentDescription = formatter.trend(chart.type, trend)
            if (keyRes != null) binding.textChartKey.setText(keyRes)
        }

        private fun bindBmi(bmi: BmiReading?) {
            binding.textBmi.isVisible = bmi != null
            if (bmi != null) binding.textBmi.text = formatter.bmi(bmi)
        }

        private fun bindEmpty(type: HealthEntryType) {
            val text = textFor(type)
            binding.textEmptyTitle.setText(text.emptyTitle)
            binding.textEmptyMessage.setText(text.emptyMessage)
        }

        /** The 7-day average, how many entries there were and how many were flagged. */
        private fun bindWeek(type: HealthEntryType, summary: HealthSummary) {
            val resources = binding.root.resources
            val average = summary.average
            binding.textAverage.text = if (average == null) {
                resources.getString(R.string.health_summary_no_average)
            } else {
                formatter.average(type, average)
            }
            binding.textCount.text = resources.getQuantityString(
                R.plurals.health_summary_count,
                summary.countLast7Days,
                summary.countLast7Days,
            )
            // Weight has no usual range, so a count of flagged readings would mean nothing.
            binding.textFlagged.isVisible = type != HealthEntryType.WEIGHT
            val flaggedRes = if (type == HealthEntryType.SYMPTOM) {
                R.plurals.health_summary_severe
            } else {
                R.plurals.health_summary_out_of_range
            }
            binding.textFlagged.text =
                resources.getQuantityString(flaggedRes, summary.flaggedLast7Days, summary.flaggedLast7Days)
        }
    }

    /** There is only ever one header, so any two headers are the same item. */
    private object DiffCallback : DiffUtil.ItemCallback<HealthLogHeader>() {
        override fun areItemsTheSame(oldItem: HealthLogHeader, newItem: HealthLogHeader): Boolean = true

        override fun areContentsTheSame(oldItem: HealthLogHeader, newItem: HealthLogHeader): Boolean =
            oldItem == newItem
    }
}
