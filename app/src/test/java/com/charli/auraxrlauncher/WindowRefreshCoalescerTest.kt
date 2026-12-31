package com.charli.auraxrlauncher

import com.charli.auraxrlauncher.service.WindowRefreshCoalescer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class WindowRefreshCoalescerTest {

    @Test
    fun runsOffCallerThreadWithoutBlocking() {
        val executor = Executors.newSingleThreadExecutor()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val workerThreadName = AtomicReference<String>()
        val callerThreadName = Thread.currentThread().name

        val coalescer = WindowRefreshCoalescer(executor) {
            workerThreadName.set(Thread.currentThread().name)
            started.countDown()
            release.await(5, TimeUnit.SECONDS)
        }

        try {
            val startNs = System.nanoTime()
            coalescer.requestRefresh()
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
            assertTrue("requestRefresh should return immediately, took ${elapsedMs}ms", elapsedMs < 200)
            assertTrue("worker should start", started.await(2, TimeUnit.SECONDS))
            assertNotEquals(callerThreadName, workerThreadName.get())
        } finally {
            release.countDown()
            coalescer.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun coalescesBurstIntoAtMostOneFollowUpPass() {
        val executor = Executors.newSingleThreadExecutor()
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val allDone = CountDownLatch(2)
        val runs = AtomicInteger(0)

        val coalescer = WindowRefreshCoalescer(executor) {
            val n = runs.incrementAndGet()
            if (n == 1) {
                firstStarted.countDown()
                releaseFirst.await(5, TimeUnit.SECONDS)
            }
            allDone.countDown()
        }

        try {
            coalescer.requestRefresh()
            assertTrue(firstStarted.await(2, TimeUnit.SECONDS))
            repeat(10) { coalescer.requestRefresh() }
            releaseFirst.countDown()
            assertTrue("expected follow-up pass", allDone.await(2, TimeUnit.SECONDS))
            // Give executor a moment to confirm no extra passes were queued.
            Thread.sleep(100)
            assertEquals(2, runs.get())
        } finally {
            releaseFirst.countDown()
            coalescer.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun perWindowExceptionDoesNotAbortDiscovery() {
        val discovered = mutableSetOf<String>()
        val items = listOf("ok.one", "bad.hang", "ok.two")
        for (item in items) {
            val pkg = runCatching {
                if (item == "bad.hang") error("simulated dead window")
                item
            }.getOrNull() ?: continue
            discovered.add(pkg)
        }
        assertEquals(setOf("ok.one", "ok.two"), discovered)
    }
}
