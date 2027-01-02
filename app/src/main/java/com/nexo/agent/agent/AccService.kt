package com.nexo.agent.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AccService : AccessibilityService() {

    companion object {
        @Volatile var instance: AccService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    /** Visible tree text, with one shared node/depth/character budget for the entire traversal. */
    fun dump(): String {
        val root = rootInActiveWindow ?: return ""
        val output = StringBuilder()
        val budget = AccessibilityTraversalBudget()
        try {
            walk(root, output, 0, budget)
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
        return output.toString()
    }

    private fun walk(
        node: AccessibilityNodeInfo,
        output: StringBuilder,
        depth: Int,
        budget: AccessibilityTraversalBudget,
    ) {
        if (!budget.enter(depth)) return
        if (!node.isVisibleToUser) return

        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)
        val className = node.className?.toString()?.substringAfterLast('.')?.take(96).orEmpty()
        val viewId = node.viewIdResourceName?.substringAfterLast('/')?.take(128).orEmpty()
        val text = if (node.isPassword) "" else budget.boundedText(
            node.text ?: node.contentDescription,
            output.length,
        )

        val line = buildString {
            append("  ".repeat(depth))
            append(className)
            append(" [").append(bounds.left).append(',').append(bounds.top)
                .append(',').append(bounds.right).append(',').append(bounds.bottom).append(']')
            if (viewId.isNotEmpty()) append(" #").append(viewId)
            if (text.isNotEmpty()) append(" «").append(text).append('»')
            append('\n')
        }
        output.append(budget.boundedAppend(line, output.length))
        if (!budget.hasRoom(output.length)) return

        val children = node.childCount
        for (index in 0 until children) {
            if (!budget.hasRoom(output.length)) break
            val child = runCatching { node.getChild(index) }.getOrNull() ?: continue
            try {
                walk(child, output, depth + 1, budget)
            } finally {
                @Suppress("DEPRECATION")
                child.recycle()
            }
        }
    }

    /** Uses the accessibility text action only; never copies remote text to the system clipboard. */
    fun typeText(text: String): Boolean {
        if (text.length > 4_000) return false
        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return try {
            if (!focused.isEditable || focused.isPassword) return false
            val args = android.os.Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } finally {
            @Suppress("DEPRECATION")
            focused.recycle()
        }
    }

    fun tap(x: Float, y: Float): Boolean {
        if (!x.isFinite() || !y.isFinite() || x < 0f || y < 0f) return false
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        return dispatchGesture(gesture, null, null)
    }
}
