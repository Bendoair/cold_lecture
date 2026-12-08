package dev.coldlecture.platform

import com.sun.jna.Pointer
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.LPARAM
import com.sun.jna.platform.win32.WinDef.LRESULT
import com.sun.jna.platform.win32.WinDef.WPARAM
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.IntByReference
import java.lang.ref.Reference
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

private const val VK_TAB = 0x09
private const val VK_SHIFT = 0x10
private const val VK_CONTROL = 0x11
private const val VK_ESCAPE = 0x1B
private const val VK_LWIN = 0x5B
private const val VK_RWIN = 0x5C
private const val LLKHF_ALTDOWN = 0x20

/**
 * True for the key presses that switch away from the app: Win, Alt+Tab, Alt+Esc and Ctrl+Esc.
 * Ctrl+Shift+Esc (Task Manager) stays available as a way out if the app hangs.
 */
internal fun isAppSwitchKey(vkCode: Int, altDown: Boolean, ctrlDown: Boolean, shiftDown: Boolean): Boolean =
    when (vkCode) {
        VK_LWIN, VK_RWIN -> true
        VK_TAB -> altDown
        VK_ESCAPE -> altDown || (ctrlDown && !shiftDown)
        else -> false
    }

/**
 * Swallows app-switching shortcuts with a low-level keyboard hook, which Windows only delivers to a
 * thread that runs a message loop. Windows drops the hook itself when the process ends.
 *
 * [onBlocked] runs on the hook thread and must return quickly: Windows ignores slow hooks.
 */
internal class WindowsKeyBlocker(private val onBlocked: () -> Unit) {
    private var hookThread: Thread? = null
    private var hookThreadId = 0

    fun start() {
        if (hookThread != null) return
        val ready = CountDownLatch(1)
        hookThread = thread(name = "focus-key-blocker", isDaemon = true) {
            runHook(ready)
        }
        // stop() posts to the thread's message queue, so the queue has to exist first.
        ready.await()
    }

    fun stop() {
        val running = hookThread ?: return
        User32.INSTANCE.PostThreadMessage(hookThreadId, WinUser.WM_QUIT, WPARAM(0), LPARAM(0))
        running.join()
        hookThread = null
    }

    private fun runHook(ready: CountDownLatch) {
        val user32 = User32.INSTANCE
        val message = WinUser.MSG()
        var hook: WinUser.HHOOK? = null
        val callback = object : WinUser.LowLevelKeyboardProc {
            override fun callback(nCode: Int, wParam: WPARAM, lParam: WinUser.KBDLLHOOKSTRUCT): LRESULT {
                // Only presses are swallowed; releases pass through so no key gets stuck down.
                val pressed = wParam.toInt() == WinUser.WM_KEYDOWN || wParam.toInt() == WinUser.WM_SYSKEYDOWN
                val blocked = nCode >= 0 && pressed && isAppSwitchKey(
                    vkCode = lParam.vkCode,
                    altDown = lParam.flags and LLKHF_ALTDOWN != 0,
                    ctrlDown = isDown(VK_CONTROL),
                    shiftDown = isDown(VK_SHIFT),
                ) && isOwnAppInForeground()
                if (blocked) {
                    onBlocked()
                    return LRESULT(1)
                }
                return user32.CallNextHookEx(hook, nCode, wParam, LPARAM(Pointer.nativeValue(lParam.pointer)))
            }
        }
        try {
            hookThreadId = Kernel32.INSTANCE.GetCurrentThreadId()
            user32.PeekMessage(message, null, 0, 0, 0) // creates the message queue
            hook = user32.SetWindowsHookEx(
                WinUser.WH_KEYBOARD_LL,
                callback,
                Kernel32.INSTANCE.GetModuleHandle(null),
                0,
            )
            if (hook == null) {
                System.err.println(
                    "Focus lock: could not block app switching (error ${Kernel32.INSTANCE.GetLastError()})",
                )
            }
        } finally {
            ready.countDown()
        }
        try {
            while (user32.GetMessage(message, null, 0, 0) > 0) Unit
            hook?.let { user32.UnhookWindowsHookEx(it) }
        } finally {
            // JNA only holds the callback weakly, and a local that is no longer read can be collected
            // mid-loop, which silently turns the hook off. This keeps it alive until unhooked.
            Reference.reachabilityFence(callback)
        }
    }

    /** Once the student is in another app, the shortcuts must work so they can switch back. */
    private fun isOwnAppInForeground(): Boolean {
        // Null while activation is moving between windows; keep blocking then.
        val foreground = User32.INSTANCE.GetForegroundWindow() ?: return true
        val processId = IntByReference()
        User32.INSTANCE.GetWindowThreadProcessId(foreground, processId)
        return processId.value == Kernel32.INSTANCE.GetCurrentProcessId()
    }

    private fun isDown(vkCode: Int): Boolean = User32.INSTANCE.GetAsyncKeyState(vkCode).toInt() and 0x8000 != 0
}
