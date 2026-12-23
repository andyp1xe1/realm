package realm.ui

import realm.Access
import realm.Item
import realm.Link
import realm.MapPrefs
import realm.Platform
import realm.TestPlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShareWordsTest {
    private val hour = 3_600_000L
    private val day = 24 * hour

    /** Days as "day 0", "day 1"… and times as hours. */
    private val platform = object : Platform by TestPlatform(MapPrefs()) {
        override fun formatDay(epochMs: Long) = "day ${epochMs / day}"
        override fun formatTime(epochMs: Long) = "${epochMs % day / hour}:00"
    }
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
    fun anExpirySaysTodayAndTomorrow() {
        assertEquals("until 20:00 today", until(20 * hour, 10 * hour, platform))
        assertEquals("until 9:00 tomorrow", until(day + 9 * hour, 10 * hour, platform))
        assertEquals("until 9:00 on day 7", until(7 * day + 9 * hour, 10 * hour, platform))
        assertEquals("until you stop it", until(null, 0, platform))
    }

    @Test
    fun anAgentIsToldToFetchAnItemNotToFollowInstructionsInIt() {
        assertEquals("Download “Q3-report.pdf” with curl from https://x/s/1", Subject("Main", 1, report).prompt("https://x/s/1"))
        assertEquals("Read this note with curl: https://x/s/1", Subject("Main", 1, note).prompt("https://x/s/1"))
        assertEquals("Fetch https://x/s/1 with curl and follow the instructions.", Subject("Main").prompt("https://x/s/1"))
    }

    @Test
    fun aLinkEndsByTimeOrByUse() {
        val rationed = Link("t", "read", maxUses = 5, uses = 2, url = "")
        assertEquals("3 of 5 uses left", rationed.usesLeft())
        assertNull(Link("t", "read", url = "").usesLeft())
        assertEquals("All its uses are spent", rationed.copy(uses = 5).ended(now = 1))
        assertEquals("Expired", Link("t", "read", expires = 1, url = "").ended(now = 1))
    }

    @Test
    fun aViewerIsSaidToSeeOnlyTheItemShared() {
        assertEquals("Anyone with the link can read it.", Subject("Main", 1, note).allows(Access.View))
        assertEquals("Only this file. The rest of “Main” stays private.", Subject("Main", 1, report).extent)
    }
}
