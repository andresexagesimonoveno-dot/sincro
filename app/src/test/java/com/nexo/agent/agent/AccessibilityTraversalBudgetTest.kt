package com.nexo.agent.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityTraversalBudgetTest {
    @Test
    fun nodeLimitIsGlobalAcrossTheWholeTree() {
        val budget = AccessibilityTraversalBudget(maxNodes = 4, maxDepth = 3)
        assertTrue(budget.enter(0))
        assertTrue(budget.enter(1))
        assertTrue(budget.enter(2))
        assertTrue(budget.enter(1))
        assertFalse(budget.enter(1))
        assertEquals(4, budget.visitedNodes)
    }

    @Test
    fun depthAndTextAreBounded() {
        val budget = AccessibilityTraversalBudget(maxNodes = 10, maxDepth = 2, maxChars = 20, maxTextPerNode = 8)
        assertFalse(budget.enter(3))
        assertTrue(budget.enter(2))
        assertEquals("12345678", budget.boundedText("123456789012", 0))
        assertEquals("12345", budget.boundedText("123456789", 15))
    }
}
