package dev.coldlecture.platform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import java.awt.Frame
import javax.swing.SwingUtilities

/**
 * Fullscreen + always-on-top window while locked. On Windows, app-switching shortcuts are also
 * blocked (see [WindowsKeyBlocker]); leaving by any other route is detected, not prevented.
 *
 * Compose Desktop can leave Skiko/native fullscreen active while [WindowState.placement] already
 * reads as [WindowPlacement.Floating], so state-only restores become no-ops. Release therefore
 * also writes placement on the live [ComposeWindow].
 */
class DesktopFocusPlatform(private val windowState: WindowState) : FocusPlatform {
    override val strength = LockStrength.Desktop

    var locked by mutableStateOf(false)
        private set

    /** Set from the Window composition so release can poke the real AWT/Skiko window. */
    var window: ComposeWindow? = null

    private var presenceListener: (PresenceEvent) -> Unit = {}
    private var exitAttemptListener: () -> Unit = {}
    private var placementBeforeLock = WindowPlacement.Floating
    private val keyBlocker =
        if (System.getProperty("os.name").startsWith("Windows")) {
            WindowsKeyBlocker(onBlocked = { SwingUtilities.invokeLater(::onSwitchBlocked) })
        } else {
            null
        }

    /** Also called while already locked, to restore fullscreen when resuming after it was closed. */
    override fun engage() {
        if (!locked) {
            val current = window?.placement ?: windowState.placement
            placementBeforeLock = when (current) {
                WindowPlacement.Fullscreen -> WindowPlacement.Floating
                else -> current
            }
        }
        // Re-entering native fullscreen while already in it is not needed on an ordinary resume.
        if ((window?.placement ?: windowState.placement) != WindowPlacement.Fullscreen) {
            applyPlacement(WindowPlacement.Fullscreen)
        }
        locked = true
        keyBlocker?.start()
    }

    /** A blocked shortcut never takes window focus away, so it has to open the unlock screen itself. */
    private fun onSwitchBlocked() {
        // Not focused means a dialog of ours (the file picker) is in front.
        if (locked && window?.isFocused == true) exitAttemptListener()
    }

    override fun release() {
        if (!locked) return
        locked = false
        keyBlocker?.stop()
        // Always leave fullscreen first so decorations return even if WindowState is already Floating.
        applyPlacement(WindowPlacement.Floating)
        val restore = placementBeforeLock
        if (restore == WindowPlacement.Maximized) {
            applyPlacement(WindowPlacement.Maximized)
        }
    }

    override fun setPresenceListener(listener: (PresenceEvent) -> Unit) {
        presenceListener = listener
    }

    override fun setExitAttemptListener(listener: () -> Unit) {
        exitAttemptListener = listener
    }

    fun onWindowFocusChanged(focused: Boolean) {
        if (locked) presenceListener(if (focused) PresenceEvent.Returned else PresenceEvent.Left)
    }

    /** Native/OS left fullscreen while we still think we are locked. */
    fun onPlacementChanged(placement: WindowPlacement) {
        if (locked && placement != WindowPlacement.Fullscreen) {
            presenceListener(PresenceEvent.FullscreenExited)
        }
    }

    /** Returns true when the close request was swallowed because a focus session is active. */
    fun interceptClose(): Boolean {
        if (!locked) return false
        exitAttemptListener()
        return true
    }

    private fun applyPlacement(placement: WindowPlacement) {
        windowState.placement = placement
        val frame = window
        if (frame != null) {
            // Direct apply bypasses Compose's appliedState equality check.
            frame.placement = placement
            if (placement == WindowPlacement.Floating) {
                // Some WMs keep MAXIMIZED_BOTH after exiting exclusive fullscreen.
                frame.extendedState = frame.extendedState and Frame.MAXIMIZED_BOTH.inv()
            }
        }
    }
}
