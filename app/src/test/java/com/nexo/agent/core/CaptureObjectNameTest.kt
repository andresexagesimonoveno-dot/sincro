package com.nexo.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureObjectNameTest {
    @Test
    fun sameCommandIdAlwaysProducesSameObjectName() {
        val first = Reporter.captureObjectName("command-123")
        val second = Reporter.captureObjectName("command-123")
        assertEquals(first, second)
        assertTrue(first.startsWith("capture-"))
        assertTrue(first.endsWith(".png"))
    }

    @Test
    fun differentCommandIdsProduceDifferentObjectNames() {
        assertNotEquals(
            Reporter.captureObjectName("command-123"),
            Reporter.captureObjectName("command-456"),
        )
    }
}
