package app.reader.feature.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LibraryCoverTest {
    @Test
    fun remoteCoverKeepsOriginalUrl() {
        assertEquals(
            LibraryCover.Remote("https://example.test/cover.jpg"),
            " https://example.test/cover.jpg ".toLibraryCover(),
        )
    }

    @Test
    fun localCoverKeepsRelativePathForFileVaultRead() {
        assertEquals(
            LibraryCover.Local("book-id/cover.png"),
            "book-id/cover.png".toLibraryCover(),
        )
    }

    @Test
    fun blankCoverFallsBackToPlaceholder() {
        assertNull("  ".toLibraryCover())
    }
}
