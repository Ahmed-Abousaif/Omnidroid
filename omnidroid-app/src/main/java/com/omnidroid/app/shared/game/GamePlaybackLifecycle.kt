package com.omnidroid.app.shared.game

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry

/** Keeps the emulator paused while the activity returns and opens its pause menu. */
class GamePlaybackLifecycle(
    private val host: Lifecycle,
    menuRequired: Boolean = false,
    menuOpen: Boolean = false,
) : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle = registry

    var menuRequired: Boolean = menuRequired
        private set
    var menuOpen: Boolean = menuOpen
        private set

    var settingsEditorOpen = false
        private set

    var quitPromptOpen = false
        private set

    /** Runs right before playback pauses, while the last picture is still on screen. */
    internal var onBeforePause: (() -> Unit)? = null

    init {
        host.addObserver(LifecycleEventObserver { _, _ -> updateState() })
        updateState()
    }

    fun onBackground(resumeOnReturn: Boolean = false) {
        if (!resumeOnReturn && !menuOpen && !settingsEditorOpen && !quitPromptOpen) menuRequired = true
        updateState()
    }

    fun onMenuOpened() {
        menuOpen = true
        menuRequired = false
        updateState()
    }

    fun onMenuClosed() {
        menuOpen = false
        updateState()
    }

    fun onSettingsEditorOpened() {
        settingsEditorOpen = true
        updateState()
    }

    fun onSettingsEditorClosed() {
        menuRequired = true
        settingsEditorOpen = false
        updateState()
    }

    fun onQuitPromptOpened() {
        quitPromptOpen = true
        updateState()
    }

    fun onQuitPromptClosed() {
        quitPromptOpen = false
        updateState()
    }

    private fun updateState() {
        val next =
            if (menuRequired || menuOpen || settingsEditorOpen || quitPromptOpen) {
                minOf(host.currentState, Lifecycle.State.STARTED)
            } else {
                host.currentState
            }
        if (registry.currentState == Lifecycle.State.RESUMED && next != Lifecycle.State.RESUMED) {
            onBeforePause?.invoke()
        }
        registry.currentState = next
    }
}
