package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.remote.HealthArticle
import ca.kpu.visitwise.data.remote.MedlinePlusConnectApi
import ca.kpu.visitwise.data.remote.MedlinePlusTopicsApi
import ca.kpu.visitwise.data.remote.NetworkError
import ca.kpu.visitwise.data.remote.NetworkMonitor
import ca.kpu.visitwise.data.remote.networkErrorFor
import ca.kpu.visitwise.data.remote.parseConnectArticles
import ca.kpu.visitwise.data.remote.parseHealthTopics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** The outcome of asking MedlinePlus for an explanation. */
sealed interface HealthInfoResult {
    /** Articles to show, best first. */
    data class Found(val articles: List<HealthArticle>) : HealthInfoResult

    /** MedlinePlus has nothing for this. */
    data object NothingFound : HealthInfoResult

    /** MedlinePlus could not be reached. */
    data class Failed(val error: NetworkError) : HealthInfoResult
}

/**
 * The one place ViewModels go for plain-language health explanations from MedlinePlus
 * (U.S. National Library of Medicine). It needs the internet; only the medicine names or the
 * word being looked up are sent, never anything about the patient.
 *
 * @param networkMonitor Whether the phone is online, so an offline phone is told so at once
 * instead of waiting for MedlinePlus to time out.
 */
class HealthInfoRepository(
    private val connectApi: MedlinePlusConnectApi,
    private val topicsApi: MedlinePlusTopicsApi,
    private val networkMonitor: NetworkMonitor,
) {

    /**
     * One drug information article for each of [ingredientNames] (for example "amlodipine"),
     * asked for at the same time. A medicine with several ingredients gets one article each, up
     * to 4. If some lookups fail but others work, the ones that worked are shown.
     */
    suspend fun aboutMedicine(ingredientNames: List<String>): HealthInfoResult {
        val names = ingredientNames.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
            .take(MAX_INGREDIENTS)
        if (names.isEmpty()) return HealthInfoResult.NothingFound
        if (!networkMonitor.isOnline()) return HealthInfoResult.Failed(NetworkError.NO_CONNECTION)
        val outcomes = coroutineScope {
            names.map { name -> async { attempt { bestArticleFor(name) } } }.awaitAll()
        }
        val articles = outcomes.mapNotNull { it.getOrNull() }
        val firstError = outcomes.firstNotNullOfOrNull { it.exceptionOrNull() }
        return when {
            articles.isNotEmpty() -> HealthInfoResult.Found(articles)
            firstError != null -> HealthInfoResult.Failed(networkErrorFor(firstError))
            else -> HealthInfoResult.NothingFound
        }
    }

    /** Health topics that explain [word], for example "hypertension", best first. */
    suspend fun explainWord(word: String): HealthInfoResult {
        val term = word.trim()
        if (term.isEmpty()) return HealthInfoResult.NothingFound
        if (!networkMonitor.isOnline()) return HealthInfoResult.Failed(NetworkError.NO_CONNECTION)
        return attempt { parseHealthTopics(topicsApi.healthTopics(term, MAX_TOPICS).string()) }.fold(
            onSuccess = { if (it.isEmpty()) HealthInfoResult.NothingFound else HealthInfoResult.Found(it) },
            onFailure = { HealthInfoResult.Failed(networkErrorFor(it)) },
        )
    }

    /**
     * The article for [name] itself, such as "Acetaminophen" rather than "Acetaminophen
     * Injection", or the first one when no title matches exactly; null when there is none.
     */
    private suspend fun bestArticleFor(name: String): HealthArticle? {
        val articles = parseConnectArticles(connectApi.medicineInformation(name).string())
        return articles.firstOrNull { it.title.equals(name, ignoreCase = true) } ?: articles.firstOrNull()
    }

    /** Runs [block], keeping any failure as a value, but never swallowing a cancellation. */
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    private companion object {
        const val MAX_INGREDIENTS = 4
        const val MAX_TOPICS = 3
    }
}
