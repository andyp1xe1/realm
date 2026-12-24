package realm.ui

import realm.Item
import realm.Link
import kotlin.test.Test
import kotlin.test.assertEquals

class ShareWordsTest {
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val report = Item("r", "file", name = "Q3-report.pdf", created = 1)
    private val note = Item("n", "note", "call the landlord", created = 1)

    @Test
    fun aLinkIsNamedAfterWhatItShares() {
        val items = listOf(report, note).associateBy { it.id }
        fun title(vararg ids: String) = Link("t", "read", ids.toList(), url = "").subject("Main", items::get).title
        assertEquals("Main", Link("t", "read", url = "").subject("Main", items::get).title)
        assertEquals("Q3-report.pdf", title("r"))
        assertEquals("“call the landlord”", title("n"))
        assertEquals("3 items: Q3-report.pdf", title("r", "n", "gone"))
        assertEquals("One item", title("gone"))
        assertEquals("2 items", title("gone", "r"))
    }

    @Test
    fun aLinkSaysBrieflyHowLongItLasts() {
        fun link(expires: Long?) = Link("t", "read", url = "", expires = expires)
        assertEquals("24h", link(day).lasts(now = 0))
        assertEquals("7d", link(7 * day).lasts(now = 60_000))
        assertEquals("1m", link(1).lasts(now = 0))
        assertEquals("∞", link(null).lasts(now = 0))
        assertEquals("∞ · 3×", link(null).copy(maxUses = 5, uses = 2).lasts(now = 0))
    }

    @Test
    fun anAgentIsToldToFetchAnItemNotToFollowInstructionsInIt() {
        assertEquals("Download “Q3-report.pdf” with curl from https://x/s/1", Subject("Main", 1, report).prompt("https://x/s/1"))
        assertEquals("Read this note with curl: https://x/s/1", Subject("Main", 1, note).prompt("https://x/s/1"))
        assertEquals("Fetch https://x/s/1 with curl and follow the instructions.", Subject("Main").prompt("https://x/s/1"))
    }
}
