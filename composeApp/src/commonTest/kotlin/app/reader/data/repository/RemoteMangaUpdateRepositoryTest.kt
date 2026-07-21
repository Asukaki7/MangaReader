package app.reader.data.repository

import app.reader.data.source.RemoteMangaLatestChapter
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RemoteMangaUpdateRepositoryTest {
    private val remoteLatest = RemoteMangaLatestChapter(
        id = "default|chapter-2",
        title = "第二话",
    )

    @Test
    fun recordsNoteOnlyWhenRemoteChapterDiffersFromLocalSnapshot() {
        assertTrue(
            shouldRecordRemoteMangaUpdate(
                localLatestChapterId = "default|chapter-1",
                remoteLatest = remoteLatest,
                existing = null,
            ),
        )
        assertFalse(
            shouldRecordRemoteMangaUpdate(
                localLatestChapterId = "default|chapter-2",
                remoteLatest = remoteLatest,
                existing = null,
            ),
        )
    }

    @Test
    fun repeatedProbeOfSameRemoteChapterKeepsOriginalNoteTime() {
        val existing = RemoteMangaUpdateNote(
            bookId = "book-1",
            latestChapterId = remoteLatest.id,
            latestChapterTitle = remoteLatest.title,
            detectedAt = 100L,
        )

        assertFalse(
            shouldRecordRemoteMangaUpdate(
                localLatestChapterId = "default|chapter-1",
                remoteLatest = remoteLatest,
                existing = existing,
            ),
        )
    }

    @Test
    fun newerRemoteChapterReplacesExistingNote() {
        val existing = RemoteMangaUpdateNote(
            bookId = "book-1",
            latestChapterId = "default|chapter-2",
            latestChapterTitle = "第二话",
            detectedAt = 100L,
        )

        assertTrue(
            shouldRecordRemoteMangaUpdate(
                localLatestChapterId = "default|chapter-1",
                remoteLatest = RemoteMangaLatestChapter("default|chapter-3", "第三话"),
                existing = existing,
            ),
        )
    }

    @Test
    fun startupCheckRunsOnlyOncePerProcessAfterBooksBecomeAvailable() {
        val gate = StartupUpdateCheckGate()

        assertFalse(gate.tryAcquire(hasCandidates = false))
        assertTrue(gate.tryAcquire(hasCandidates = true))
        assertFalse(gate.tryAcquire(hasCandidates = true))
    }
}
