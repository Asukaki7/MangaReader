package app.reader.data.source

import app.reader.data.db.entity.ChapterEntity
import kotlin.test.Test
import kotlin.test.assertEquals

class SourceImporterTest {
    @Test
    fun mergeRemoteMangaSnapshotAppendsMissingChaptersAndKeepsExistingIds() {
        val existing = listOf(
            remoteChapter(
                id = "book:0:chapter-a",
                filePath = "chapter-a",
                title = "旧标题",
                index = 0,
                pageCount = 8,
            ),
        )
        val snapshot = listOf(
            SourceContent.RemoteMangaChapter(id = "chapter-a", title = "第一话", pageCountHint = 10),
            SourceContent.RemoteMangaChapter(id = "chapter-b", title = "第二话", pageCountHint = 12),
        )

        val merge = mergeRemoteMangaSnapshotChapters(
            bookId = "book",
            existing = existing,
            snapshot = snapshot,
        )

        assertEquals(1, merge.addedChapters)
        assertEquals(2, merge.chapters.size)
        assertEquals("book:0:chapter-a", merge.chapters[0].id)
        assertEquals("第一话", merge.chapters[0].title)
        assertEquals(10, merge.chapters[0].pageCount)
        assertEquals("chapter-b", merge.chapters[1].filePath)
        assertEquals(1, merge.chapters[1].index)
    }

    @Test
    fun mergeRemoteMangaSnapshotRetainsOldChaptersMissingFromCurrentSource() {
        val existing = listOf(
            remoteChapter(id = "book:0:old", filePath = "old", title = "旧番外", index = 0),
        )
        val snapshot = listOf(
            SourceContent.RemoteMangaChapter(id = "new", title = "新章节", pageCountHint = 9),
        )

        val merge = mergeRemoteMangaSnapshotChapters(
            bookId = "book",
            existing = existing,
            snapshot = snapshot,
        )

        assertEquals(1, merge.addedChapters)
        assertEquals(2, merge.chapters.size)
        assertEquals("new", merge.chapters[0].filePath)
        assertEquals(0, merge.chapters[0].index)
        assertEquals("old", merge.chapters[1].filePath)
        assertEquals(1, merge.chapters[1].index)
    }

    @Test
    fun mergeRemoteMangaSnapshotReturnsEmptyWhenSourceHasNoValidChapters() {
        val merge = mergeRemoteMangaSnapshotChapters(
            bookId = "book",
            existing = emptyList(),
            snapshot = listOf(
                SourceContent.RemoteMangaChapter(id = "", title = "无效章节", pageCountHint = 3),
                SourceContent.RemoteMangaChapter(id = "chapter-a", title = "", pageCountHint = 5),
            ),
        )

        assertEquals(0, merge.addedChapters)
        assertEquals(emptyList(), merge.chapters)
    }
}

private fun remoteChapter(
    id: String,
    filePath: String,
    title: String,
    index: Int,
    pageCount: Int = 0,
): ChapterEntity = ChapterEntity(
    id = id,
    bookId = "book",
    title = title,
    index = index,
    filePath = filePath,
    pageCount = pageCount,
)
