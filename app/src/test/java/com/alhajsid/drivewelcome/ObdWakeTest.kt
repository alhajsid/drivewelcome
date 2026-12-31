package com.alhajsid.drivewelcome

import com.alhajsid.drivewelcome.obd.ConnectionManager
import com.alhajsid.drivewelcome.obd.ObdData
import com.alhajsid.drivewelcome.obd.ObdState
import com.alhajsid.drivewelcome.obd.ObdTransport
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * OpenCluster wake-from-sleep behaviour (alhaj, v1.3.9): the head
 * unit sleeps instead of shutting down, so OBD must auto-reconnect
 * on wake with zero taps — stale socket probed, force-closed,
 * re-initialised; backoff cut short by a wake event; ECU-asleep
 * (NO DATA) must NOT thrash full reconnects.
 */
class ObdWakeTest {

    /** Scripted ELM327. [stale] makes ATRV answer blank (dead socket). */
    private class FakeTransport(
        @Volatile var stale: Boolean = false,
        @Volatile var ecuAsleep: Boolean = false,
        private val failConnect: Boolean = false,
    ) : ObdTransport {
        @Volatile var open = false
        val commands = CopyOnWriteArrayList<String>()
        override fun connect() {
            if (failConnect) throw IOException("connect failed (adapter asleep)")
            open = true
        }
        override fun command(cmd: String, timeoutMs: Int): String {
            commands.add(cmd)
            if (!open) throw IOException("socket closed")
            return when {
                cmd == "ATZ" -> "ELM327 v1.5\r>"
                cmd.startsWith("AT") && cmd != "ATRV" -> "OK\r>"
                cmd == "ATRV" -> if (stale) "" else "14.1V\r>"
                ecuAsleep -> "NO DATA\r>"
                cmd == "0100" -> "41 00 BE 3E B8 11\r>"
                cmd == "010D" -> "41 0D 3C\r>"
                cmd == "010C" -> "41 0C 1A F8\r>"
                else -> "NO DATA\r>"
            }
        }
        override fun close() { open = false }
        override val isOpen: Boolean get() = open
    }

    private fun waitFor(timeoutMs: Long = 5000, cond: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (cond()) return true
            Thread.sleep(20)
        }
        return cond()
    }

    @Test fun staleSocketAfterWakeReconnectsAutomatically() {
        val first = FakeTransport()
        val second = FakeTransport()
        val created = AtomicInteger(0)
        val states = CopyOnWriteArrayList<ObdState>()
        val running = AtomicBoolean(true)
        val manager = ConnectionManager(
            transportFactory = { if (created.incrementAndGet() == 1) first else second },
            adapterName = { "ELM327" },
            precheck = { null },
            isPaused = { false },
            isRunning = { running.get() },
            publish = { states.add(it.state) },
            sleeper = { Thread.sleep(minOf(it, 30)) },
        )
        val thread = Thread { manager.runLoop() }.apply { isDaemon = true; start() }
        try {
            assertTrue("reaches LIVE", waitFor { states.contains(ObdState.LIVE) })
            // Head unit slept: socket now half-open dead.
            first.stale = true
            manager.onWakeEvent() // SCREEN_ON / USER_PRESENT / ACL
            assertTrue("wake probe kills stale socket and reconnects",
                waitFor { created.get() >= 2 && !first.open && second.open })
            assertTrue("ATRV probe was used",
                first.commands.contains("ATRV"))
        } finally {
            running.set(false)
            manager.closeTransport()
            thread.interrupt()
        }
    }

    @Test fun wakeEventCutsBackoffShort() {
        val attempts = AtomicInteger(0)
        val running = AtomicBoolean(true)
        val manager = ConnectionManager(
            transportFactory = {
                attempts.incrementAndGet()
                FakeTransport(failConnect = true)
            },
            adapterName = { "ELM327" },
            precheck = { null },
            isPaused = { false },
            isRunning = { running.get() },
            publish = {},
            // Real sleeper: first backoff is 2000ms unless cut short.
            sleeper = { Thread.sleep(it) },
        )
        val thread = Thread { manager.runLoop() }.apply { isDaemon = true; start() }
        try {
            assertTrue("first attempt happens", waitFor { attempts.get() >= 1 })
            Thread.sleep(150) // inside the 2s backoff
            val t0 = System.currentTimeMillis()
            manager.onWakeEvent()
            assertTrue("retry fires promptly after wake, not after full backoff",
                waitFor(1200) { attempts.get() >= 2 })
            assertTrue("cut short (<1.2s)", System.currentTimeMillis() - t0 < 1200)
        } finally {
            running.set(false)
            thread.interrupt()
        }
    }

    @Test fun ecuAsleepWaitsForIgnitionWithoutReconnectThrash() {
        val transport = FakeTransport(ecuAsleep = true)
        val created = AtomicInteger(0)
        val states = CopyOnWriteArrayList<ObdState>()
        val running = AtomicBoolean(true)
        val manager = ConnectionManager(
            transportFactory = { created.incrementAndGet(); transport },
            adapterName = { "ELM327" },
            precheck = { null },
            isPaused = { false },
            isRunning = { running.get() },
            publish = { states.add(it.state) },
            sleeper = { Thread.sleep(minOf(it, 25)) },
        )
        val thread = Thread { manager.runLoop() }.apply { isDaemon = true; start() }
        try {
            assertTrue("WAITING_IGNITION published",
                waitFor { states.contains(ObdState.WAITING_IGNITION) })
            Thread.sleep(400)
            assertTrue("single connection, no reconnect thrash",
                created.get() == 1 && transport.open)
        } finally {
            running.set(false)
            manager.closeTransport()
            thread.interrupt()
        }
    }

    @Test fun backoffScheduleIsGentleAndCapped() {
        assertTrue(ConnectionManager.BACKOFFS.contentEquals(
            longArrayOf(2000, 5000, 15000, 30000)))
    }
}
