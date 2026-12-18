package crow.evilo.plugin.catalog

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class CheckPluginCatalogTest {
    @Test fun localInputUsesHostChecksAndStrictUtf8() {
        val file = Files.createTempFile("catalog", ".json").toFile()
        try {
            file.writeText("""{"name":"Example","plugins":[]}""")
            assertEquals("Example", readLocalCatalog(file).name)
            file.writeText("""{"name":"Example","plugins":[{}]}""")
            assertFails { readLocalCatalog(file) }
            file.writeBytes(byteArrayOf(0xff.toByte()))
            assertFails { readLocalCatalog(file) }
        } finally {
            file.delete()
        }
    }
}
