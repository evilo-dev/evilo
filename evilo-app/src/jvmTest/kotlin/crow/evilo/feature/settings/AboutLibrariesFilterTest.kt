package crow.evilo.feature.settings

import com.mikepenz.aboutlibraries.Libs
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AboutLibrariesFilterTest {
    @Test
    fun matchesOpenSourceLibraryFiltersByNameUniqueIdVersionAndLicense() {
        val json = """
            {
              "libraries": [
                {
                  "uniqueId": "io.ktor:ktor-client-core",
                  "artifactVersion": "3.4.2",
                  "name": "Ktor Client Core",
                  "developers": [],
                  "licenses": ["Apache-2.0"]
                }
              ],
              "licenses": {
                "Apache-2.0": {
                  "name": "Apache License 2.0",
                  "hash": "Apache-2.0"
                }
              }
            }
        """.trimIndent()
        val library = Libs.Builder().withJson(json).build().libraries.single()

        assertTrue(matchesOpenSourceLibrary(library, ""))
        assertTrue(matchesOpenSourceLibrary(library, "   "))
        assertTrue(matchesOpenSourceLibrary(library, "ktor"))
        assertTrue(matchesOpenSourceLibrary(library, "io.ktor"))
        assertTrue(matchesOpenSourceLibrary(library, "3.4.2"))
        assertTrue(matchesOpenSourceLibrary(library, "apache"))
        assertFalse(matchesOpenSourceLibrary(library, "MIT"))
    }
}
