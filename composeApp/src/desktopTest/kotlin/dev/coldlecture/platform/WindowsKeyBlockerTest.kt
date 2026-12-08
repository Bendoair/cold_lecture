package dev.coldlecture.platform

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowsKeyBlockerTest {
    private fun blocks(vkCode: Int, alt: Boolean = false, ctrl: Boolean = false, shift: Boolean = false) =
        isAppSwitchKey(vkCode, alt, ctrl, shift)

    @Test
    fun blocksAppSwitching() {
        assertTrue(blocks(0x09, alt = true), "Alt+Tab")
        assertTrue(blocks(0x09, alt = true, shift = true), "Alt+Shift+Tab")
        assertTrue(blocks(0x1B, alt = true), "Alt+Esc")
        assertTrue(blocks(0x1B, ctrl = true), "Ctrl+Esc")
        assertTrue(blocks(0x5B), "left Win")
        assertTrue(blocks(0x5C), "right Win")
    }

    @Test
    fun leavesOtherKeysAlone() {
        assertFalse(blocks(0x09), "Tab")
        assertFalse(blocks(0x09, ctrl = true), "Ctrl+Tab")
        assertFalse(blocks(0x1B), "Esc")
        assertFalse(blocks(0x1B, ctrl = true, shift = true), "Task Manager")
        assertFalse(blocks(0x41, alt = true), "Alt+A")
    }
}
