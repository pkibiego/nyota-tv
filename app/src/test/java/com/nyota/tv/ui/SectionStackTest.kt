package com.nyota.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SectionStackTest {

    @Test
    fun openAndBackFollowHierarchy() {
        val stack = SectionStack<String>()
        stack.reset("home")
        stack.open("settings")
        stack.open("quick")
        assertEquals("quick", stack.current)
        assertEquals("settings", stack.back())
        assertEquals("home", stack.back())
        assertNull(stack.back())
    }

    @Test
    fun reopeningCurrentIsNoOp() {
        val stack = SectionStack<String>()
        stack.reset("home")
        stack.open("settings")
        stack.open("settings")
        assertEquals("settings", stack.current)
        assertEquals("home", stack.back())
    }

    @Test
    fun resetClearsHistory() {
        val stack = SectionStack<String>()
        stack.reset("home")
        stack.open("settings")
        stack.open("protection")
        stack.reset("home")
        assertEquals("home", stack.current)
        assertNull(stack.back())
    }
}
