package com.canonly.app

import com.canonly.app.ui.components.coverUrlForWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoverImageUrlTest {
    private val large = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx20-abc.jpg"
    private val medium = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/medium/bx20-abc.jpg"

    @Test
    fun smallCoversUseTheSmallerFile() {
        assertEquals(medium, coverUrlForWidth(large, 128f))
        assertEquals(large, coverUrlForWidth(large, 438f))
    }

    @Test
    fun otherUrlsAndMissingCoversAreLeftAlone() {
        assertEquals("https://example.com/a.jpg", coverUrlForWidth("https://example.com/a.jpg", 100f))
        assertNull(coverUrlForWidth("  ", 100f))
        assertNull(coverUrlForWidth(null, 100f))
    }
}
