package com.alhajsid.drivewelcome.obd

import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * DriveWelcome's OBD connection state machine — the headline feature.
 *
 * Why this exists (alhaj's #1 annoyance with his previous setup): his head
 * unit does not shut down when the car is switched off, it SLEEPS. On
 * restart it wakes from sleep with a stale, half-open Bluetooth socket and
 * the OBD adapter stays disconnected until the user fiddles. This manager
 * is built for exactly that:
 *
 *  1. Every home onStart/onResume (and every SCREEN_ON / USER_PRESENT /
 *     Bluetooth ACL event, forwarded via [onWakeEvent]) is treated as a
 *     potential wake-from-sleep. The socket is probed with a short-timeout
 *     ATRV; a stale socket fails the probe, gets force-closed, and the
 *     ELM327 session is fully re-initialised (ATZ sequence) — zero taps.
 *  2. While home is visible it retries forever, gently: backoff
 *     2s → 5s → 15s → 30s cap. A wake event cuts the backoff short.
 *  3. Data watchdog distinguishes two very different failures:
 *       - Adapter alive, ECU asleep (ignition off): commands answer
 *         "NO DATA" → WAITING_IGNITION, slow 0100 probe, NO thrashing
 *         full reconnects.
 *       - Dead socket (no response at all / IO error): full teardown and
 *         reconnect from scratch.
 *  4. Steady state connects directly to the remembered MAC — no
 *     discovery, no picker.
 *  5. Polling pauses completely while home is hidden ([isPaused]); the
 *     socket is kept but nothing is sent, and it is re-validated on wake.
 *
 * Pure logic + injected transport/sleeper/clock so the state machine is
 * unit-tested with a fake transport (stale socket, NO DATA, mid-poll
 * drop, recovery).
 */
class ConnectionManager(
    /** Creates a fresh transport for the saved adapter, or null if none saved. */
    private val transportFactory: () -> ObdTransport?,
    /** Human name of the saved adapter for status text. */
    private val adapterName: () -> String,
    /** Blocking pre-check: returns a state to publish instead of connecting
     *  (NO_ADAPTER / NO_PERMISSION / BLUETOOTH_OFF / DEMO handled outside),
     *  or null to proceed with a connection attempt. */
    private val precheck: () -> ObdData?,
    private val isPaused: () -> Boolean,
    private val isRunning: () -> Boolean,
    private val publish: (ObdData) -> Unit,
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    @Volatile private var transport: ObdTransport? = null
    @Volatile private var wakeCheckPending = false
    private val wakeGeneration = AtomicInteger(0)
    @Volatile private var lastValidResponseAt: Long = 0L

    /** Gear config provider (settings-editable). */
    var gearConfigProvider: () -> GearConfig = { GearConfig.MICRA }
    /** Fuel persistence: load (distanceKm, fuelL), save periodically. */
    var fuelLoad: () -> Pair<Double, Double> = { 0.0 to 0.0 }
    var fuelSave: (Double, Double) -> Unit = { _, _ -> }
    var fuelCalibration: () -> Double = { 1.0 }
    /** Set true to reset trip accumulation on next poll. */
    @Volatile var resetTripRequested = false

    private val gearDetector = GearDetector()
    private val fuelComputer = FuelComputer()
    private var fuelLoaded = false
    private var lastFuelSaveMs = 0L

    /** Pending Mode 03 read, serviced between polls. Set by ObdEngine. */
    @Volatile var dtcRequest: ((List<Elm327.Dtc>?, String?) -> Unit)? = null

    /**
     * Wake-from-sleep / external trigger (home resume, SCREEN_ON,
     * USER_PRESENT, ACL_CONNECTED/DISCONNECTED, Bluetooth turned on).
     * Forces a socket-liveness probe and cuts any backoff sleep short.
     */
    fun onWakeEvent() {
        wakeCheckPending = true
        wakeGeneration.incrementAndGet()
    }

    /** Force-close the current socket (adapter changed, setup test, stop). */
    fun closeTransport() {
        try { transport?.close() } catch (_: Exception) {}
        transport = null
    }

    fun runLoop() {
        var backoffIdx = 0
        while (isRunning()) {
            try {
                if (isPaused()) { sleeper(200); continue }
                precheck()?.let { blocked ->
                    publish(blocked)
                    sleeper(700)
                    continue
                }
                val t = transportFactory()
                if (t == null) {
                    publish(ObdData(state = ObdState.NO_ADAPTER, detail = "No OBD adapter set up yet"))
                    sleeper(700)
                    continue
                }
                transport = t
                publish(ObdData(state = ObdState.SEARCHING,
                    detail = "Connecting to ${adapterName()}…"))
                t.connect()
                initElm(t)
                lastValidResponseAt = clock()
                val supported = probeSupported(t)
                backoffIdx = 0
                if (supported == null) {
                    // Adapter answers AT commands, ECU silent = ignition off.
                    publish(ObdData(state = ObdState.WAITING_IGNITION,
                        detail = "Adapter connected — waiting for ignition"))
                    val sup = waitForIgnition(t)
                    pollLoop(t, sup)
                } else {
                    pollLoop(t, supported)
                }
            } catch (e: InterruptedException) {
                break
            } catch (e: Exception) {
                // Dead socket / connect failure / stale-after-sleep:
                // tear everything down and retry with gentle backoff,
                // indefinitely, while home is visible. Zero user taps.
                closeTransport()
                if (!isRunning()) break
                if (precheck() != null) continue // demo/no-adapter/etc. took over
                publish(ObdData(state = ObdState.DISCONNECTED,
                    detail = "Disconnected — retrying automatically"))
                val target = BACKOFFS[minOf(backoffIdx, BACKOFFS.lastIndex)]
                backoffIdx++
                sleepInterruptibly(target)
            }
        }
    }

    /** Backoff sleep cut short by pause, stop, or a wake event. */
    private fun sleepInterruptibly(totalMs: Long) {
        val gen = wakeGeneration.get()
        var waited = 0L
        while (waited < totalMs && isRunning() && !isPaused() && wakeGeneration.get() == gen) {
            sleeper(200); waited += 200
        }
    }

    /**
     * Validated ELM handshake. A connection is only believed when the
     * adapter actually answers: ATZ must return a banner/prompt and at
     * least one config command must be acknowledged. Anything else throws
     * and the outer loop tears down + retries — never a fake CONNECTED.
     */
    private fun initElm(t: ObdTransport) {
        val banner = t.command("ATZ", 5000) // reset is slow on clones
        if (banner.isBlank() || !banner.contains('>')) {
            throw IOException("Adapter did not answer ATZ like an ELM327")
        }
        var acknowledged = banner.uppercase().contains("ELM")
        for (cmd in Elm327.INIT_COMMANDS.drop(1)) {
            try {
                val resp = t.command(cmd, 2000)
                if (resp.contains("OK") || resp.contains('>')) acknowledged = true
            } catch (_: Exception) { /* clone quirk: keep going */ }
        }
        if (!acknowledged) throw IOException("ELM327 handshake not acknowledged")
    }

    /** Supported PID set, or null if the ECU is not answering (NO DATA). */
    private fun probeSupported(t: ObdTransport): Set<Int>? {
        val first = Elm327.parse(t.command("0100", 6000), "0100")
        if (first.hexLines.isEmpty()) return null
        lastValidResponseAt = clock()
        val supported = Elm327.supportedPids(first, 0x00).toMutableSet()
        if (0x20 in supported) {
            val r = Elm327.parse(t.command("0120", 3000), "0120")
            supported += Elm327.supportedPids(r, 0x20)
        }
        if (0x40 in supported) {
            val r = Elm327.parse(t.command("0140", 3000), "0140")
            supported += Elm327.supportedPids(r, 0x40)
        }
        return supported
    }

    /**
     * Ignition-off wait: adapter alive, ECU asleep. Slow 0100 probe only —
     * deliberately NOT a full reconnect loop (that thrashes clones and
     * drains nothing but patience). A dead socket here throws and the
     * outer loop does the full teardown/reconnect.
     */
    private fun waitForIgnition(t: ObdTransport): Set<Int> {
        while (isRunning()) {
            if (isPaused()) { sleeper(250); continue }
            if (wakeCheckPending) {
                wakeCheckPending = false
                probeSocketAlive(t) // throws if stale after sleep
            }
            val r = Elm327.parse(t.command("0100", 4000), "0100")
            if (r.hexLines.isNotEmpty()) {
                lastValidResponseAt = clock()
                return probeSupported(t) ?: emptySet()
            }
            // ECU asleep but adapter alive: show battery voltage (ATRV).
            try {
                val v = Elm327.parseAtrv(Elm327.parse(t.command("ATRV", 1500), "ATRV"))
                if (v != null) publish(ObdData(
                    state = ObdState.WAITING_IGNITION,
                    detail = "Adapter connected — waiting for ignition",
                    voltage = v,
                ))
            } catch (_: Exception) { /* probe next cycle will surface death */ }
            // NO DATA: ECU still asleep. Wait ~3s, gently.
            var waited = 0
            while (waited < 3000 && isRunning() && !isPaused()) { sleeper(200); waited += 200 }
        }
        throw InterruptedException()
    }

    /**
     * Stale-socket probe: after sleep a Bluetooth socket can look connected
     * while being half-open dead. ATRV is answered by the adapter itself
     * (no ECU needed), so it cleanly separates "adapter alive" from
     * "socket dead". Throws IOException if dead.
     */
    private fun probeSocketAlive(t: ObdTransport) {
        val resp = t.command("ATRV", 1500)
        if (resp.isBlank()) throw IOException("Stale socket: no response to ATRV probe")
        lastValidResponseAt = clock()
    }

    private fun pollLoop(t: ObdTransport, supported: Set<Int>) {
        var cur = ObdData(state = ObdState.LIVE, detail = "Live", supportedPids = supported)
        publish(cur)
        var lastTierB = 0L
        var lastTierC = 0L
        var consecutiveNoData = 0
        var wasPaused = false
        while (isRunning()) {
            if (isPaused()) {
                // Home hidden: send NOTHING. Keep socket for instant resume,
                // but it will be probe-validated the moment we wake.
                wasPaused = true
                sleeper(200)
                continue
            }
            if (wasPaused || wakeCheckPending) {
                // Potential wake-from-sleep: verify the socket is really
                // alive before trusting it. Dead -> throw -> full reconnect.
                wasPaused = false
                wakeCheckPending = false
                probeSocketAlive(t)
                publish(cur.copy(state = ObdState.LIVE, detail = "Live"))
            }
            // Watchdog: no valid PID response for a while while visible.
            // (NO DATA responses still count as adapter-alive below; a dead
            // socket throws out of command() and reconnects. This covers
            // the wedged-clone case that answers garbage forever.)
            if (clock() - lastValidResponseAt > WATCHDOG_MS && consecutiveNoData > 0) {
                throw IOException("Watchdog: no valid OBD response for ${WATCHDOG_MS}ms")
            }

            dtcRequest?.let { cb ->
                dtcRequest = null
                try {
                    val resp = Elm327.parse(t.command("03", 5000), "03")
                    lastValidResponseAt = clock()
                    cb(Elm327.decodeDtcs(resp), null)
                } catch (e: Exception) {
                    cb(null, "Could not read fault codes: ${e.message}")
                    throw e // socket may be dead; reconnect rather than limp
                }
            }

            // Tier A — speed + RPM as fast as the adapter allows (~5 Hz combined).
            var gotAny = false
            var adapterAnswered = false
            if (Elm327.PID_SPEED in supported || supported.isEmpty()) {
                val raw = t.command(Elm327.pidCommand(Elm327.PID_SPEED), 1500)
                adapterAnswered = raw.isNotBlank()
                val r = Elm327.parse(raw)
                Elm327.pidData(r, Elm327.PID_SPEED)?.let {
                    cur = cur.copy(speedKmh = Elm327.speedKmh(it)); gotAny = true
                }
            }
            if (isPaused()) continue
            if (Elm327.PID_RPM in supported || supported.isEmpty()) {
                val raw = t.command(Elm327.pidCommand(Elm327.PID_RPM), 1500)
                adapterAnswered = adapterAnswered || raw.isNotBlank()
                val r = Elm327.parse(raw)
                Elm327.pidData(r, Elm327.PID_RPM)?.let {
                    cur = cur.copy(rpm = Elm327.rpm(it)); gotAny = true
                }
            }

            val now = clock()
            // Tier B — ~1 Hz.
            if (now - lastTierB >= 1000) {
                lastTierB = now
                cur = pollPid(t, supported, Elm327.PID_COOLANT_TEMP, cur) { d, v -> d.copy(coolantC = v) }
                cur = pollPid(t, supported, Elm327.PID_INTAKE_TEMP, cur) { d, v -> d.copy(intakeC = v) }
                cur = pollPid(t, supported, Elm327.PID_ENGINE_LOAD, cur) { d, v -> d.copy(loadPct = v) }
                cur = pollPid(t, supported, Elm327.PID_THROTTLE, cur) { d, v -> d.copy(throttlePct = v) }
                cur = pollPid(t, supported, Elm327.PID_OIL_TEMP, cur) { d, v -> d.copy(oilTempC = v) }
                if (Elm327.PID_MAF in supported) {
                    val r = Elm327.parse(t.command(Elm327.pidCommand(Elm327.PID_MAF), 1500))
                    Elm327.pidData(r, Elm327.PID_MAF)?.let {
                        cur = cur.copy(mafGramsPerSec = Elm327.mafGramsPerSec(it))
                    }
                }
                var fuelRate: Double? = null
                if (Elm327.PID_FUEL_RATE in supported) {
                    val r = Elm327.parse(t.command(Elm327.pidCommand(Elm327.PID_FUEL_RATE), 1500))
                    fuelRate = Elm327.pidData(r, Elm327.PID_FUEL_RATE)?.let { FuelComputer.fuelRateLph(it) }
                }
                // Gear + trip fuel from the freshest samples.
                gearDetector.config = gearConfigProvider()
                val gear = gearDetector.update(cur.rpm, cur.speedKmh, clock())
                if (!fuelLoaded) {
                    val (d, f) = fuelLoad()
                    fuelComputer.restore(d, f)
                    fuelLoaded = true
                }
                if (resetTripRequested) {
                    resetTripRequested = false
                    fuelComputer.reset()
                    fuelSave(0.0, 0.0)
                }
                fuelComputer.calibration = fuelCalibration()
                val avg = fuelComputer.update(cur.speedKmh, cur.mafGramsPerSec, fuelRate, clock())
                if (clock() - lastFuelSaveMs > 10000) {
                    lastFuelSaveMs = clock()
                    fuelSave(fuelComputer.distanceKm, fuelComputer.fuelL)
                }
                cur = cur.copy(gear = gear, avgKmPerL = avg)
            }
            // Tier C — ~0.1 Hz. Voltage via ATRV when PID 42 unsupported
            // (common on a 2015 Micra-class PID set), so the tile always works.
            if (now - lastTierC >= 10000) {
                lastTierC = now
                cur = pollPid(t, supported, Elm327.PID_FUEL_LEVEL, cur) { d, v -> d.copy(fuelPct = v) }
                val v = if (Elm327.PID_MODULE_VOLTAGE in supported) {
                    val r = Elm327.parse(t.command(Elm327.pidCommand(Elm327.PID_MODULE_VOLTAGE), 1500))
                    Elm327.pidData(r, Elm327.PID_MODULE_VOLTAGE)?.let { Elm327.moduleVoltage(it) }
                } else {
                    Elm327.parseAtrv(Elm327.parse(t.command("ATRV", 1500), "ATRV"))
                }
                if (v != null) cur = cur.copy(voltage = v)
            }

            when {
                gotAny -> {
                    consecutiveNoData = 0
                    lastValidResponseAt = clock()
                    gearDetector.config = gearConfigProvider()
                    cur = cur.copy(gear = gearDetector.update(cur.rpm, cur.speedKmh, clock()))
                    publish(cur.copy(state = ObdState.LIVE, detail = "Live"))
                }
                adapterAnswered -> {
                    // Adapter alive, ECU stopped answering = ignition off.
                    // Degrade to waiting-for-ignition, do NOT full-reconnect.
                    if (++consecutiveNoData >= 8) {
                        publish(ObdData(state = ObdState.WAITING_IGNITION,
                            detail = "Adapter connected — waiting for ignition",
                            supportedPids = supported))
                        val sup = waitForIgnition(t)
                        cur = ObdData(state = ObdState.LIVE, detail = "Live", supportedPids = sup)
                        lastTierB = 0; lastTierC = 0; consecutiveNoData = 0
                        publish(cur)
                    }
                }
                else -> throw IOException("Adapter stopped responding")
            }
            sleeper(60) // don't hammer clones; needles smooth between samples
        }
        throw InterruptedException()
    }

    private fun pollPid(
        t: ObdTransport, supported: Set<Int>, pid: Int, cur: ObdData,
        apply: (ObdData, Double) -> ObdData,
    ): ObdData {
        if (supported.isNotEmpty() && pid !in supported) return cur
        if (isPaused()) return cur
        val r = Elm327.parse(t.command(Elm327.pidCommand(pid), 1500))
        val bytes = Elm327.pidData(r, pid) ?: return cur
        val value = when (pid) {
            Elm327.PID_COOLANT_TEMP, Elm327.PID_INTAKE_TEMP, Elm327.PID_OIL_TEMP -> Elm327.coolantC(bytes)
            else -> Elm327.percent(bytes)
        } ?: return cur
        return apply(cur, value)
    }

    companion object {
        val BACKOFFS = longArrayOf(2000, 5000, 15000, 30000)
        const val WATCHDOG_MS = 12000L
    }
}
