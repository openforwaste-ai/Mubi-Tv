package com.nuvio.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class StreamSourceHealthTest {

    @Before
    fun reset() {
        StreamSourceHealth.resetForTesting()
    }

    @Test
    fun `fastest responder is ordered first`() {
        StreamSourceHealth.record("Slow", latencyMs = 4_000L, success = true)
        StreamSourceHealth.record("Fast", latencyMs = 300L, success = true)

        val ordered = StreamSourceHealth.orderByHealth(listOf("Slow", "Fast")) { it }

        assertEquals(listOf("Fast", "Slow"), ordered)
    }

    @Test
    fun `source with three consecutive failures is deprioritised below unknown sources`() {
        repeat(3) {
            StreamSourceHealth.record("Empty", latencyMs = 100L, success = false)
        }
        StreamSourceHealth.record("Known", latencyMs = 2_000L, success = true)

        val ordered = StreamSourceHealth.orderByHealth(listOf("Empty", "Unknown", "Known")) { it }

        assertEquals(listOf("Unknown", "Known", "Empty"), ordered)
    }

    @Test
    fun `a success clears the consecutive failure count`() {
        repeat(3) {
            StreamSourceHealth.record("Flaky", latencyMs = 100L, success = false)
        }
        StreamSourceHealth.record("Flaky", latencyMs = 100L, success = true)

        assertEquals(0, StreamSourceHealth.consecutiveFailures("Flaky"))
        val ordered = StreamSourceHealth.orderByHealth(listOf("Other", "Flaky")) { it }
        assertEquals(listOf("Flaky", "Other"), ordered)
    }

    @Test
    fun `unknown sources keep their original order`() {
        val ordered = StreamSourceHealth.orderByHealth(listOf("A", "B", "C")) { it }

        assertEquals(listOf("A", "B", "C"), ordered)
    }
}
