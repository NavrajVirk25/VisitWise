package ca.kpu.visitwise.healthinfo

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Spanned
import android.view.inputmethod.EditorInfo
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.text.HtmlCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.networkErrorText
import ca.kpu.visitwise.core.setTextIfDifferent
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.data.remote.HealthArticle
import ca.kpu.visitwise.databinding.ActivityHealthInfoBinding
import ca.kpu.visitwise.databinding.ItemHealthArticleBinding
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * Plain-language health information from MedlinePlus (U.S. National Library of Medicine), for
 * one of the patient's medicines ("About this medicine") or a word they type ("Look up a word").
 * Each article shows its summary and a link to the full page.
 *
 * It informs, it does not advise: the screen says so under the articles.
 */
class HealthInfoActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHealthInfoBinding

    private val viewModel: HealthInfoViewModel by viewModels { HealthInfoViewModel.Factory }

    /** The articles the cards show, so they are only rebuilt when the articles change. */
    private var shownArticles: List<HealthArticle>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityHealthInfoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop(includeKeyboard = true)
        val isMedicine = viewModel.uiState.value.isMedicine
        setUpToolbar(
            binding.appBar.toolbar,
            if (isMedicine) R.string.health_info_medicine_title else R.string.health_info_word_title,
            showUpArrow = true,
        )
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        ViewCompat.setAccessibilityHeading(binding.textIntro, true)
        binding.groupWordSearch.isVisible = !isMedicine
        binding.inputWord.setText(viewModel.uiState.value.word)
        listenForInput()
        observeState()
    }

    /**
     * Opened from several screens, so the up arrow simply closes this one and returns to
     * whichever screen opened it.
     */
    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun listenForInput() {
        binding.inputWord.doAfterTextChanged { viewModel.onWordChanged(it.toString()) }
        binding.inputWord.setOnEditorActionListener { _, actionId, _ ->
            val isSearch = actionId == EditorInfo.IME_ACTION_SEARCH
            if (isSearch) lookUpWord()
            isSearch
        }
        binding.buttonLookUp.setOnClickListener { lookUpWord() }
        binding.buttonRetry.setOnClickListener { viewModel.lookUp() }
    }

    /** Closes the keyboard so the answer is not hidden behind it, then looks the word up. */
    private fun lookUpWord() {
        WindowCompat.getInsetsController(window, binding.inputWord).hide(WindowInsetsCompat.Type.ime())
        viewModel.lookUp()
    }

    /** Redraws the screen each time the state changes, but only while the screen is visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: HealthInfoUiState) {
        binding.textIntro.text = if (state.isMedicine) {
            getString(R.string.health_info_medicine_intro, state.medicationName)
        } else {
            getString(R.string.health_info_word_intro)
        }
        binding.inputWord.setTextIfDifferent(state.word)

        val lookup = state.lookup
        binding.progress.isVisible = lookup is HealthInfoLookup.Loading
        binding.buttonLookUp.isEnabled = lookup !is HealthInfoLookup.Loading
        val status = when (lookup) {
            HealthInfoLookup.Idle, HealthInfoLookup.Loading, is HealthInfoLookup.Found -> null
            HealthInfoLookup.NothingFound -> getString(
                if (state.isMedicine) R.string.health_info_none_medicine else R.string.health_info_none_word,
            )
            is HealthInfoLookup.Failed ->
                getString(R.string.health_info_failed, getString(networkErrorText(lookup.error)))
        }
        binding.textStatus.isVisible = status != null
        binding.textStatus.text = status
        binding.buttonRetry.isVisible = lookup is HealthInfoLookup.Failed
        renderArticles((lookup as? HealthInfoLookup.Found)?.articles.orEmpty())
        binding.textAttribution.isVisible = lookup is HealthInfoLookup.Found
    }

    /** One card per article, with its summary and a link to the full page. */
    private fun renderArticles(articles: List<HealthArticle>) {
        if (articles == shownArticles) return
        shownArticles = articles
        binding.listArticles.removeAllViews()
        articles.forEach { article ->
            val card = ItemHealthArticleBinding.inflate(layoutInflater, binding.listArticles, false)
            card.textTitle.text = article.title
            ViewCompat.setAccessibilityHeading(card.textTitle, true)
            val summary = shortSummary(article.summaryHtml)
            card.textSummary.isVisible = summary.isNotEmpty()
            card.textSummary.text = summary
            card.buttonReadMore.contentDescription =
                getString(R.string.health_info_read_more_description, article.title)
            card.buttonReadMore.setOnClickListener { openPage(article.url) }
            binding.listArticles.addView(card.root)
        }
    }

    /**
     * The article's summary as formatted text, cut at a paragraph after about [SUMMARY_LENGTH]
     * characters; some MedlinePlus summaries are whole pages, and the full page is one tap away.
     */
    private fun shortSummary(html: String): CharSequence {
        val text: Spanned = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT)
        val trimmed = text.trim()
        if (trimmed.length <= SUMMARY_LENGTH) return trimmed
        val cut = trimmed.lastIndexOf('\n', SUMMARY_LENGTH).takeIf { it > SUMMARY_LENGTH / 2 } ?: SUMMARY_LENGTH
        return trimmed.subSequence(0, cut).trim().toString() + getString(R.string.health_info_ellipsis)
    }

    /** Opens [url] in the phone's browser, or says so when there is no browser. */
    private fun openPage(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (e: ActivityNotFoundException) {
            Snackbar.make(binding.root, R.string.health_info_no_browser, Snackbar.LENGTH_LONG).show()
        }
    }

    companion object {
        /** Intent extra: the row ID of the medication to explain. */
        const val EXTRA_MEDICATION_ID = "medication_id"

        /** Intent extra: the medication's name, shown in the introduction. */
        const val EXTRA_MEDICATION_NAME = "medication_name"

        private const val SUMMARY_LENGTH = 1_200

        /** An Intent that explains the medication with [medicationId] called [name]. */
        fun medicineIntent(context: Context, medicationId: Long, name: String): Intent =
            Intent(context, HealthInfoActivity::class.java)
                .putExtra(EXTRA_MEDICATION_ID, medicationId)
                .putExtra(EXTRA_MEDICATION_NAME, name)

        /** An Intent that lets the patient look up a word. */
        fun wordIntent(context: Context): Intent = Intent(context, HealthInfoActivity::class.java)
    }
}
