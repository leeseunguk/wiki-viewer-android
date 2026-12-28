package me.sumj.wikiviewer.ui

import me.sumj.wikiviewer.data.RecentChange
import me.sumj.wikiviewer.data.RecentDocument
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

class RecentDocumentsScreenTest {
    @Test
    fun addedLineUsesSeoulLocalTimeWhenUtcCrossesMidnight() {
        val line = formatRecentChange(
            RecentDocument("note.md", "2026-11-25T15:30:00Z"),
            ZoneId.of("Asia/Seoul"),
        )
        assertEquals("추가: 2026-11-26 00:30", line)
    }

    @Test
    fun modifiedLineUsesUtcClockWhenZoneIsUtc() {
        val line = formatRecentChange(
            RecentDocument("note.md", "2026-11-25T10:07:00Z", RecentChange.MODIFIED),
            ZoneId.of("UTC"),
        )
        assertEquals("수정: 2026-11-25 10:07", line)
    }

    @Test
    fun addedLineUsesNewYorkStandardOffsetWhenTimestampIsWinter() {
        val line = formatRecentChange(
            RecentDocument("note.md", "2026-01-15T15:00:00Z"),
            ZoneId.of("America/New_York"),
        )
        assertEquals("추가: 2026-01-15 10:00", line)
    }

    @Test
    fun modifiedLineUsesNewYorkDaylightOffsetWhenTimestampIsSummer() {
        val line = formatRecentChange(
            RecentDocument("note.md", "2026-07-15T15:00:00Z", RecentChange.MODIFIED),
            ZoneId.of("America/New_York"),
        )
        assertEquals("수정: 2026-07-15 11:00", line)
    }
}
