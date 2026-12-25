package com.corewatch.companion.island

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.corewatch.companion.CoreWatchApp
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The only way Android lets an app draw above the clock, the status icons and the lock screen, which the island needs to
 * look like one. It is used for nothing else: in `xml/island_service.xml` it asks for no events and no window content, so
 * Android doesn't tell it what is on the screen or what the user does.
 */
class IslandService : AccessibilityService() {
    override fun onServiceConnected() {
        running.value = this
        island.hostChanged()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        gone()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        gone()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    private val island get() = (application as CoreWatchApp).hub.island

    private fun gone() {
        if (running.value !== this) return
        running.value = null
        island.hostChanged()
    }

    companion object {
        /** The service while it is switched on in the phone's settings, else null. */
        val running = MutableStateFlow<IslandService?>(null)
    }
}
