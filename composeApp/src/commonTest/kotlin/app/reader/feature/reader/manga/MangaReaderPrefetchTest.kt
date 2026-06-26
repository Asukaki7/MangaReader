package app.reader.feature.reader.manga

import app.reader.domain.model.MangaReadingMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MangaReaderPrefetchTest {
    @Test
    fun horizontalModePrefetchesNextTwoPagesAndPreviousPage() {
        val indexes = remotePrefetchPageIndexes(
            currentPage = 3,
            totalPages = 8,
            readingMode = MangaReadingMode.HORIZONTAL,
        )

        assertEquals(listOf(4, 5, 2), indexes)
    }

    @Test
    fun verticalModePrefetchesAtMostThreePagesAhead() {
        val indexes = remotePrefetchPageIndexes(
            currentPage = 3,
            totalPages = 6,
            readingMode = MangaReadingMode.VERTICAL,
        )

        assertEquals(listOf(4, 5, 2), indexes)
    }

    @Test
    fun doublePageModePrefetchesNextSpread() {
        val indexes = remotePrefetchPageIndexes(
            currentPage = 2,
            totalPages = 8,
            readingMode = MangaReadingMode.DOUBLE_PAGE,
        )

        assertEquals(listOf(4, 5, 1), indexes)
    }

    @Test
    fun nearChapterEndWarmsNextChapter() {
        assertFalse(shouldWarmNextRemoteChapter(currentPage = 5, totalPages = 10))
        assertTrue(shouldWarmNextRemoteChapter(currentPage = 7, totalPages = 10))
        assertTrue(shouldWarmNextRemoteChapter(currentPage = 0, totalPages = 2))
    }
}
