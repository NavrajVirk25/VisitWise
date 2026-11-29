package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.drugs.DrugDao
import ca.kpu.visitwise.data.drugs.DrugInfo
import ca.kpu.visitwise.data.drugs.dinFrom
import ca.kpu.visitwise.data.drugs.escapeForLike
import ca.kpu.visitwise.data.drugs.toDrugInfo
import ca.kpu.visitwise.data.remote.HealthCanadaApi
import ca.kpu.visitwise.data.remote.LiveDrugProduct
import ca.kpu.visitwise.data.remote.NetworkError
import ca.kpu.visitwise.data.remote.NetworkMonitor
import ca.kpu.visitwise.data.remote.networkErrorFor
import ca.kpu.visitwise.data.remote.parseLiveIngredients
import ca.kpu.visitwise.data.remote.parseLiveProducts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** The outcome of a medicine search. */
sealed interface DrugSearchResult {
    /** Matching medicines, best matches first. */
    data class Found(val drugs: List<DrugInfo>) : DrugSearchResult

    /** Neither the bundled data nor the online service has a match. */
    data object NothingFound : DrugSearchResult

    /** Nothing in the bundled data, and the online service could not be reached. */
    data class Failed(val error: NetworkError) : DrugSearchResult
}

/**
 * The one place ViewModels go to look up medicines in Health Canada's Drug Product Database.
 *
 * The bundled copy is searched first: it has every marketed human drug as of the app's build,
 * works offline and answers instantly. Only when it has no match is the online service asked,
 * which covers products approved since. Only the typed search words are sent, never anything
 * about the patient.
 *
 * @param drugDao The bundled copy.
 * @param api The online service.
 * @param networkMonitor Whether the phone is online, so an offline phone is told so at once
 * instead of waiting for the online service to time out.
 */
class DrugRepository(
    private val drugDao: DrugDao,
    private val api: HealthCanadaApi,
    private val networkMonitor: NetworkMonitor,
) {

    /**
     * Finds medicines matching [query]: an 8-digit DIN (as printed on the box), or part of a
     * brand or ingredient name. Fewer than 2 characters finds nothing.
     */
    suspend fun search(query: String): DrugSearchResult {
        val text = query.trim()
        if (text.length < MIN_QUERY_LENGTH) return DrugSearchResult.NothingFound
        val din = dinFrom(text)

        val bundled = if (din != null) {
            listOfNotNull(drugDao.findByDin(din))
        } else {
            drugDao.search(escapeForLike(text), MAX_RESULTS)
        }
        if (bundled.isNotEmpty()) return DrugSearchResult.Found(bundled.map { it.toDrugInfo() })
        if (!networkMonitor.isOnline()) return DrugSearchResult.Failed(NetworkError.NO_CONNECTION)

        return try {
            val live = searchOnline(text, din)
            if (live.isEmpty()) DrugSearchResult.NothingFound else DrugSearchResult.Found(live)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The exception's text is not shown or logged: it could contain the search words.
            DrugSearchResult.Failed(networkErrorFor(e))
        }
    }

    /**
     * Asks the online service, then fetches each product's ingredients, at the same time rather
     * than one after another.
     */
    private suspend fun searchOnline(text: String, din: String?): List<DrugInfo> = coroutineScope {
        val answer = if (din != null) api.productsByDin(din) else api.productsByBrandName(text)
        parseLiveProducts(answer.string())
            .filter { it.className.equals(HUMAN_CLASS, ignoreCase = true) }
            .take(MAX_ONLINE_RESULTS)
            .map { product -> async { product.withIngredients() } }
            .awaitAll()
    }

    private suspend fun LiveDrugProduct.withIngredients(): DrugInfo =
        DrugInfo(
            din = din,
            brandName = brandName,
            company = company,
            form = null,
            ingredients = parseLiveIngredients(api.activeIngredients(drugCode).string()),
            fromLiveService = true,
        )

    private companion object {
        const val MIN_QUERY_LENGTH = 2
        const val MAX_RESULTS = 25

        /** Each online result costs one more request for its ingredients, so fewer are fetched. */
        const val MAX_ONLINE_RESULTS = 10

        /** The online service also lists veterinary and other products; only human ones are kept. */
        const val HUMAN_CLASS = "Human"
    }
}
