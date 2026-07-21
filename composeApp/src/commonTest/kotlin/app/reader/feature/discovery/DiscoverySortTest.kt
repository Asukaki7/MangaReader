package app.reader.feature.discovery

import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class DiscoverySortTest {
    @Test
    fun sourceOrderPreservesRankingReturnedBySource() {
        val ranked = listOf(book("3", "第三"), book("1", "第一"), book("2", "第二"))

        val result = sortDiscoveryBooks(ranked, DiscoverySort.SOURCE_ORDER)

        assertSame(ranked, result)
    }

    @Test
    fun titleSortIsStableAndUsesIdAsTieBreaker() {
        val books = listOf(book("2", "Beta"), book("3", "alpha"), book("1", "Alpha"))

        val result = sortDiscoveryBooks(books, DiscoverySort.TITLE)

        assertEquals(listOf("1", "3", "2"), result.map { it.id })
    }
}

private fun book(id: String, title: String) = SourceBook(
    sourceId = "test",
    id = id,
    title = title,
    kind = SourceKind.MANGA,
)
