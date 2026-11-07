package ca.kpu.visitwise.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks reading MedlinePlus Connect's JSON and the health topic search's XML. */
class MedlinePlusParsingTest {

    @Test
    fun connect_readsEachEntry() {
        val articles = parseConnectArticles(
            """{"feed":{"title":{"_value":"MedlinePlus Connect"},"entry":[
                {"title":{"_value":"Amlodipine","type":"text"},
                 "link":[{"href":"https://medlineplus.gov/druginfo/meds/a692044.html","rel":"alternate"}],
                 "summary":{"type":"html","_value":"Amlodipine is used to treat high blood pressure."}}]}}""",
        )

        assertEquals(
            listOf(
                HealthArticle(
                    "Amlodipine",
                    "Amlodipine is used to treat high blood pressure.",
                    "https://medlineplus.gov/druginfo/meds/a692044.html",
                ),
            ),
            articles,
        )
    }

    @Test
    fun connect_noEntries_isEmpty() {
        assertTrue(parseConnectArticles("""{"feed":{"title":{"_value":"MedlinePlus Connect"}}}""").isEmpty())
    }

    @Test
    fun healthTopics_readsDocuments_andRemovesHighlightTags() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <nlmSearchResult><term>hypertension</term><list num="97" start="0" per="1">
              <document rank="0" url="https://medlineplus.gov/highbloodpressure.html">
                <content name="title">&lt;span class="qt0"&gt;High Blood Pressure&lt;/span&gt;</content>
                <content name="altTitle">Hypertension</content>
                <content name="FullSummary">&lt;p&gt;Blood pressure is the force of your blood.&lt;/p&gt;</content>
              </document>
            </list></nlmSearchResult>"""

        val articles = parseHealthTopics(xml)

        assertEquals(1, articles.size)
        assertEquals("High Blood Pressure", articles[0].title)
        assertEquals("<p>Blood pressure is the force of your blood.</p>", articles[0].summaryHtml)
        assertEquals("https://medlineplus.gov/highbloodpressure.html", articles[0].url)
    }

    @Test
    fun healthTopics_noDocuments_isEmpty() {
        val xml = """<?xml version="1.0"?><nlmSearchResult><term>xyzzy</term><count>0</count></nlmSearchResult>"""

        assertTrue(parseHealthTopics(xml).isEmpty())
    }
}
