package ca.kpu.visitwise.tracking

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.appcompat.R as AppCompatR
import ca.kpu.visitwise.R
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors
import kotlin.math.max

/**
 * The text around the chart, already formatted: [top] and [bottom] are the ends of the scale,
 * [start] and [end] the first and last day of the window.
 */
data class TrendChartLabels(
    val top: String,
    val bottom: String,
    val start: String,
    val end: String,
)

/**
 * A small line chart of one [TrendChart]: the usual range as a shaded band, a line with a dot for
 * each reading (two lines for blood pressure), and the scale and dates at the edges.
 *
 * Drawn on a Canvas rather than with a chart library, to keep the app free of extra dependencies.
 * The second line is dashed with hollow dots, so the two blood pressure numbers can be told apart
 * without seeing colour. Screen readers get the trend in words from the content description,
 * which [HealthSummaryAdapter] sets.
 *
 * Every size comes from dimens.xml and every colour from the theme, so the chart scales with the
 * font size and follows the app's palette.
 */
class TrendChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private var chart: TrendChart? = null

    private var labels: TrendChartLabels? = null

    private val plotMinHeight = resources.getDimension(R.dimen.trend_chart_plot_height)

    private val dotRadius = resources.getDimension(R.dimen.trend_chart_dot_radius)

    private val labelGap = resources.getDimension(R.dimen.spacing_small)

    private val bandPaint = Paint().apply {
        style = Paint.Style.FILL
        color = themeColor(MaterialR.attr.colorPrimaryContainer)
    }

    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.getDimension(R.dimen.trend_chart_axis_width)
        color = themeColor(MaterialR.attr.colorOutline)
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // The same size as other small labels, in sp, so it grows with the font size setting.
        textSize = resources.getDimension(R.dimen.text_size_tile_label)
        color = themeColor(MaterialR.attr.colorOnSurfaceVariant)
    }

    /** Read once, since the label size never changes, so onDraw does not allocate. */
    private val labelMetrics: Paint.FontMetrics = labelPaint.fontMetrics

    private val mainLinePaint = linePaint(themeColor(AppCompatR.attr.colorPrimary))

    private val mainDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = mainLinePaint.color
    }

    private val secondaryLinePaint = linePaint(themeColor(MaterialR.attr.colorSecondary)).apply {
        val dash = resources.getDimension(R.dimen.trend_chart_dash_length)
        pathEffect = DashPathEffect(floatArrayOf(dash, dash), 0f)
    }

    /** The hollow dots' outline; [hollowFillPaint] fills the middle. */
    private val secondaryDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = secondaryLinePaint.strokeWidth
        color = secondaryLinePaint.color
    }

    private val hollowFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = themeColor(MaterialR.attr.colorSurface)
    }

    // Kept between frames so onDraw does not allocate while drawing.
    private val linePath = Path()

    private val plot = RectF()

    private val band = RectF()

    /** Shows [chart] with [labels] around it. */
    fun show(chart: TrendChart, labels: TrendChartLabels) {
        if (chart == this.chart && labels == this.labels) return
        this.chart = chart
        this.labels = labels
        // The scale labels may be wider or narrower, which moves the plot, so lay out again.
        requestLayout()
        invalidate()
    }

    /**
     * As wide as the parent allows; as tall as the plot's minimum height plus a line of date
     * labels, so larger fonts make the chart taller instead of squeezing the plot.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredHeight = paddingTop + plotMinHeight + labelGap + labelHeight() + paddingBottom
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(desiredHeight.toInt(), heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val chart = chart ?: return
        val labels = labels ?: return
        val scaleWidth = max(labelPaint.measureText(labels.top), labelPaint.measureText(labels.bottom))
        plot.set(
            paddingLeft + scaleWidth + labelGap,
            paddingTop.toFloat(),
            (width - paddingRight).toFloat(),
            height - paddingBottom - labelHeight() - labelGap,
        )
        drawBands(canvas, chart)
        drawAxes(canvas)
        drawLabels(canvas, labels)
        drawLine(canvas, chart, chart.secondary, secondaryLinePaint)
        drawLine(canvas, chart, chart.main, mainLinePaint)
        drawDots(canvas, chart, chart.secondary, hollowFillPaint)
        drawDots(canvas, chart, chart.secondary, secondaryDotPaint)
        drawDots(canvas, chart, chart.main, mainDotPaint)
    }

    /** Shades each usual range across the whole width of the plot. */
    private fun drawBands(canvas: Canvas, chart: TrendChart) {
        for (range in chart.bands) {
            band.set(plot.left, yFor(chart, range.high), plot.right, yFor(chart, range.low))
            canvas.drawRect(band, bandPaint)
        }
    }

    private fun drawAxes(canvas: Canvas) {
        canvas.drawLine(plot.left, plot.top, plot.left, plot.bottom, axisPaint)
        canvas.drawLine(plot.left, plot.bottom, plot.right, plot.bottom, axisPaint)
    }

    /** The top and bottom of the scale beside the plot, and the window's dates below it. */
    private fun drawLabels(canvas: Canvas, labels: TrendChartLabels) {
        val metrics = labelMetrics
        val scaleRight = plot.left - labelGap
        labelPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(labels.top, scaleRight, plot.top - metrics.ascent, labelPaint)
        canvas.drawText(labels.bottom, scaleRight, plot.bottom - metrics.descent, labelPaint)
        val dateBaseline = plot.bottom + labelGap - metrics.ascent
        labelPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(labels.start, plot.left, dateBaseline, labelPaint)
        labelPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(labels.end, plot.right, dateBaseline, labelPaint)
    }

    private fun drawLine(canvas: Canvas, chart: TrendChart, points: List<ChartPoint>, paint: Paint) {
        if (points.size < 2) return
        linePath.reset()
        points.forEachIndexed { index, point ->
            val x = xFor(chart, point.x)
            val y = yFor(chart, point.y)
            if (index == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
        }
        canvas.drawPath(linePath, paint)
    }

    private fun drawDots(canvas: Canvas, chart: TrendChart, points: List<ChartPoint>, paint: Paint) {
        for (point in points) {
            canvas.drawCircle(xFor(chart, point.x), yFor(chart, point.y), dotRadius, paint)
        }
    }

    /**
     * Where day [days] of the window sits. The plot is inset by a dot's radius on each side, so
     * a reading at the very start or end of the window is not cut in half.
     */
    private fun xFor(chart: TrendChart, days: Double): Float {
        val left = plot.left + dotRadius
        val right = plot.right - dotRadius
        return (left + days / chart.windowDays * (right - left)).toFloat()
    }

    /** Where [value] sits on the scale, inset like [xFor] so the top and bottom dots fit. */
    private fun yFor(chart: TrendChart, value: Double): Float {
        val top = plot.top + dotRadius
        val bottom = plot.bottom - dotRadius
        return (bottom - (value - chart.minY) / (chart.maxY - chart.minY) * (bottom - top)).toFloat()
    }

    private fun labelHeight(): Float = labelMetrics.descent - labelMetrics.ascent

    private fun linePaint(@ColorInt lineColor: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.getDimension(R.dimen.trend_chart_line_width)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = lineColor
    }

    @ColorInt
    private fun themeColor(@AttrRes attr: Int): Int = MaterialColors.getColor(this, attr)
}
