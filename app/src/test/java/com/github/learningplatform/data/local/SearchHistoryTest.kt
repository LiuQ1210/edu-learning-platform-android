package com.github.learningplatform.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryTest {

    @Test
    fun `new keyword is placed first`() {
        assertEquals(
            listOf("compose", "kotlin"),
            mergeSearchHistory(listOf("kotlin"), "compose")
        )
    }

    @Test
    fun `duplicate keyword moves to front ignoring case`() {
        assertEquals(
            listOf("Kotlin", "compose", "android"),
            mergeSearchHistory(
                current = listOf("compose", "kotlin", "android"),
                keyword = "  Kotlin  "
            )
        )
    }

    @Test
    fun `history is capped at max size and oldest is dropped`() {
        val current = (1..10).map { "word$it" }
        val merged = mergeSearchHistory(current, "new", maxSize = 10)
        assertEquals(10, merged.size)
        assertEquals("new", merged.first())
        // 最旧的 word10 被挤出
        assertEquals("word9", merged.last())
    }

    @Test
    fun `blank keyword keeps existing history`() {
        val current = listOf("kotlin", "compose")
        assertEquals(current, mergeSearchHistory(current, "   "))
    }

    @Test
    fun `non positive max size returns empty`() {
        assertEquals(emptyList<String>(), mergeSearchHistory(listOf("kotlin"), "compose", 0))
    }
}
