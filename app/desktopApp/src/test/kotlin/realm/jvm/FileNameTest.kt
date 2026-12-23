package realm.jvm

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FileNameTest {
    @Test
    fun oddCharactersStayUnlessAFileSystemRefusesThem() {
        assertEquals("Año #1 100% & ünï 📷.jpg", fileNameOf("Año #1 100% & ünï 📷.jpg"))
        assertEquals("a_b_c_.txt", fileNameOf("a/b\\c?.txt"))
        assertEquals("_.._etc_passwd", fileNameOf("/../etc/passwd"))
        assertEquals("file", fileNameOf(".."))
        assertEquals("file", fileNameOf(" "))
    }

    @Test
    fun aLongNameKeepsItsExtensionAndFits() {
        val short = fileNameOf("📷".repeat(200) + ".jpeg")
        assertTrue(short.endsWith("📷.jpeg"))
        assertTrue(short.toByteArray().size <= 200)
    }
}
