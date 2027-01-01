package com.nuvio.tv.ui.screens.tmdb

import com.nuvio.tv.data.remote.api.TmdbDiscoverResult
import org.junit.Assert.assertEquals
import org.junit.Test

class MergeByLanguageTest {

    private val tamil = listOf(
        TmdbDiscoverResult(id = 1, popularity = 9.0, releaseDate = "2020-01-01"),
        TmdbDiscoverResult(id = 2, popularity = 1.0, releaseDate = "2026-01-01")
    )
    private val telugu = listOf(TmdbDiscoverResult(id = 3, popularity = 5.0, releaseDate = "2023-01-01"))

    @Test
    fun `pages of several languages follow the chosen sort`() {
        val pages = listOf(tamil, telugu)

        assertEquals(listOf(1, 3, 2), mergeByLanguage(pages, TmdbFilterSort.HOTTEST).map { it.id })
        assertEquals(listOf(2, 3, 1), mergeByLanguage(pages, TmdbFilterSort.LATEST).map { it.id })
    }
}
