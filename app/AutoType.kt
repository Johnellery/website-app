package com.ellery.finder

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Types text into the box that has the cursor in Meta apps. Nothing is read or sent. */
class AutoType : AccessibilityService() {
    override fun onServiceConnected() { me = this }
    override fun onUnbind(i: android.content.Intent?): Boolean { me = null; return super.onUnbind(i) }
    // only the name of the app in front is looked at, to hide the bubble outside Meta apps
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = rootInActiveWindow?.packageName?.toString() ?: return
        if (pkg != packageName && pkg != "com.android.systemui") FloatService.me?.appInFront(pkg.startsWith("com.facebook."))
    }

    /** Taps the first search result that contains every word of the name. Meta apps only; it never sends anything. */
    fun openResult(name: String): Boolean {
        val words = name.lowercase().split(" ").filter { it.isNotBlank() }
        val root = rootInActiveWindow ?: return false
        if (words.isEmpty() || root.packageName?.startsWith("com.facebook.") != true) return false
        fun find(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (n == null || n.isEditable) return null
            val t = "${n.text ?: ""} ${n.contentDescription ?: ""}".lowercase()
            if (words.all { t.contains(it) }) {
                var c: AccessibilityNodeInfo? = n
                var up = 0
                while (c != null && !c.isClickable && up < 5) { c = c.parent; up++ }
                if (c != null && c.isClickable && !c.isEditable) return c
            }
            for (i in 0 until n.childCount) find(n.getChild(i))?.let { return it }
            return null
        }
        return find(root)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }
    override fun onInterrupt() {}
    private fun editable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isEditable && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) editable(n.getChild(i))?.let { return it }
        return null
    }
    private fun at(n: AccessibilityNodeInfo?, x: Int, y: Int): AccessibilityNodeInfo? {
        if (n == null) return null
        val r = Rect(); n.getBoundsInScreen(r)
        if (!r.contains(x, y)) return null
        for (i in n.childCount - 1 downTo 0) at(n.getChild(i), x, y)?.let { return it }
        return if (n.isEditable) n else null
    }
    /** Types into the text box under the finger at (x, y), e.g. where the name box was dropped. */
    fun typeAt(x: Int, y: Int, text: String): Boolean {
        val box = at(rootInActiveWindow, x, y) ?: return type(text)      // nothing under the finger: use the box with the cursor, or the first one
        return fill(box, text)
    }
    private fun fill(box: AccessibilityNodeInfo, text: String): Boolean {
        box.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        box.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val b = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }
    fun type(text: String): Boolean {
        val box = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable } ?: editable(rootInActiveWindow) ?: return false
        return fill(box, text)
    }
    companion object { var me: AutoType? = null }
}
