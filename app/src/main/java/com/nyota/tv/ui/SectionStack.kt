package com.nyota.tv.ui

/**
 * Tracks the section navigation path so BACK returns one level to the parent/origin instead of
 * always jumping to Home.
 */
class SectionStack<T> {
    private val stack = ArrayDeque<T>()

    var current: T? = null
        private set

    fun open(next: T) {
        if (next == current) return
        current?.let { stack.addLast(it) }
        current = next
    }

    fun back(): T? {
        if (stack.isEmpty()) {
            current = null
            return null
        }
        current = stack.removeLast()
        return current
    }

    fun reset(root: T) {
        stack.clear()
        current = root
    }
}
