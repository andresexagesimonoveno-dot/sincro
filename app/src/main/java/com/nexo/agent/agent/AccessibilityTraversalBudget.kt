package com.nexo.agent.agent

/** Shared per-tree budget: limits apply to the whole traversal, not each sibling list. */
internal class AccessibilityTraversalBudget(
    private val maxNodes: Int = 400,
    private val maxDepth: Int = 12,
    private val maxChars: Int = 40_000,
    private val maxTextPerNode: Int = 256,
) {
    var visitedNodes: Int = 0
        private set

    fun enter(depth: Int): Boolean {
        if (depth > maxDepth || visitedNodes >= maxNodes) return false
        visitedNodes++
        return true
    }

    fun boundedText(value: CharSequence?, alreadyWritten: Int): String {
        if (value.isNullOrEmpty()) return ""
        val remaining = maxChars - alreadyWritten
        if (remaining <= 0) return ""
        return value.toString().take(minOf(maxTextPerNode, remaining))
    }

    fun boundedAppend(value: String, alreadyWritten: Int): String {
        val remaining = (maxChars - alreadyWritten).coerceAtLeast(0)
        return value.take(remaining)
    }

    fun hasRoom(charsWritten: Int): Boolean = charsWritten < maxChars && visitedNodes < maxNodes
}
