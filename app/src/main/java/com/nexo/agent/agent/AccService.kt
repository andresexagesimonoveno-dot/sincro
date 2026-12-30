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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* sin uso */ }
    override fun onInterrupt() {}

    /** Vuelca el árbol visible como texto plano con bounds e ids. */
    fun dump(): String {
        val root = rootInActiveWindow ?: return ""
        val sb = StringBuilder()
        walk(root, sb, 0, 400)
        return sb.toString()
    }

    private fun walk(n: AccessibilityNodeInfo, sb: StringBuilder, depth: Int, budget: Int) {
        if (depth > 12 || sb.length > 40_000 || !n.isVisibleToUser) return
        val b = android.graphics.Rect()
        n.getBoundsInScreen(b)
        val cls = n.className?.toString()?.substringAfterLast('.') ?: ""
        val txt = n.text?.toString() ?: n.contentDescription?.toString() ?: ""
        val id = n.viewIdResourceName?.substringAfterLast('/') ?: ""
        if (txt.isNotEmpty() || id.isNotEmpty()) {
            sb.append("  ".repeat(depth))
              .append(cls).append(" [").append(b.left).append(',').append(b.top)
              .append(',').append(b.right).append(',').append(b.bottom).append("]")
            if (id.isNotEmpty()) sb.append(" #").append(id)
            if (txt.isNotEmpty()) sb.append(" «").append(txt).append("»")
            sb.append('\n')
        }
        for (i in 0 until minOf(n.childCount, budget)) {
            n.getChild(i)?.let { walk(it, sb, depth + 1, budget) }
        }
    }

    /** Escribe en el campo con foco. Primero SET_TEXT; si falla, pega desde clipboard. */
    fun typeText(text: String): Boolean {
        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (focused.isEditable) {
            val args = android.os.Bundle()
            args.putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            if (focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return true
        }
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("n", text))
        return focused.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    fun tap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        return dispatchGesture(g, null, null)
    }
}