package com.charli.auraxrlauncher.service

import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coalesces bursts of window-list refresh requests onto a background executor so
 * blocking Accessibility IPC (e.g. AccessibilityWindowInfo.getRoot() against a
 * hung third-party window) can never stall the AccessibilityService main thread.
 */
class WindowRefreshCoalescer(
    private val executor: Executor,
    private val onRefresh: () -> Unit,
) {
    private val inFlight = AtomicBoolean(false)
    private val pending = AtomicBoolean(false)
    @Volatile
    private var closed = false

    fun requestRefresh() {
        if (closed) return
        pending.set(true)
        if (!inFlight.compareAndSet(false, true)) {
            return
        }
        executor.execute { drainLoop() }
    }

    fun close() {
        closed = true
        pending.set(false)
    }

    private fun drainLoop() {
        try {
            while (!closed && pending.getAndSet(false)) {
                onRefresh()
            }
        } finally {
            inFlight.set(false)
            // Guard against a request arriving right between the loop check and inFlight.set(false).
            if (!closed && pending.get() && inFlight.compareAndSet(false, true)) {
                executor.execute { drainLoop() }
            }
        }
    }
}
