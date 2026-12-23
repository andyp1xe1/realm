package realm

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LinkTest {
    private val link = Link("t", "read", url = "https://realm.jo.dev/s/t")

    @Test
    fun aLinkWorksUntilItExpiresOrItsUsesAreSpent() {
        assertTrue(link.works(now = 100))
        assertTrue(link.copy(expires = 101).works(now = 100))
        assertFalse(link.copy(expires = 100).works(now = 100))
        assertTrue(link.copy(maxUses = 2, uses = 1).works(now = 100))
        assertFalse(link.copy(maxUses = 2, uses = 2).works(now = 100))
    }
}
