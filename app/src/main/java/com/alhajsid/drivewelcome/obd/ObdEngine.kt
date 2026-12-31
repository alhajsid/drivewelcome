package com.alhajsid.drivewelcome.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.alhajsid.drivewelcome.Prefs
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sin

/** Byte transport to the adapter. Real impl = Bluetooth Classic SPP. */
interface ObdTransport {
    fun connect()
    /** Send one command (CR added by impl), read until ">" prompt. */
    fun command(cmd: String, timeoutMs: Int = 2500): String
    fun close()
    val isOpen: Boolean
}

/** Bluetooth Classic SPP (Serial Port Profile) transport — ELM327 standard. */
class SppTransport(
    private val context: Context,
    private val mac: String,
) : ObdTransport {
    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    override val isOpen: Boolean get() = socket?.isConnected == true

    @SuppressLint("MissingPermission") // caller checks BLUETOOTH_CONNECT
    override fun connect() {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter: BluetoothAdapter = manager.adapter
            ?: throw IOException("Bluetooth not available on this device")
        if (!adapter.isEnabled) throw IOException("Bluetooth is turned off")
        adapter.cancelDiscovery()
        val device = adapter.getRemoteDevice(mac)
        var lastError: Exception? = null
        // Secure SPP -> insecure SPP -> reflection channel 1 (some clones
        // only answer on a fixed RFCOMM channel). Each attempt is bounded:
        // BluetoothSocket.connect() can block for a long time on a stale
        // adapter, so it runs on a worker with a hard timeout that closes
        // the socket to unblock it. Single-flight: the connection manager
        // owns the only connect loop.
        val factories: List<() -> BluetoothSocket> = listOf(
            { device.createRfcommSocketToServiceRecord(SPP_UUID) },
            { device.createInsecureRfcommSocketToServiceRecord(SPP_UUID) },
            {
                @Suppress("DiscouragedPrivateApi")
                device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    .invoke(device, 1) as BluetoothSocket
            },
        )
        for (factory in factories) {
            var candidate: BluetoothSocket? = null
            try {
                candidate = factory()
                val s = candidate
                val failure = arrayOfNulls<Exception>(1)
                val worker = Thread {
                    try { s.connect() } catch (e: Exception) { failure[0] = e }
                }.apply { isDaemon = true; start() }
                worker.join(CONNECT_TIMEOUT_MS)
                if (worker.isAlive) {
                    try { s.close() } catch (_: Exception) {}
                    throw IOException("Connection timed out after ${CONNECT_TIMEOUT_MS}ms")
                }
                failure[0]?.let { throw it }
                socket = s
                input = s.inputStream
                output = s.outputStream
                return
            } catch (e: Exception) {
                lastError = e
                try { candidate?.close() } catch (_: Exception) {}
                socket = null
            }
        }
        throw IOException("Could not connect to adapter: ${lastError?.message}")
    }

    private fun sClose() {
        try { socket?.close() } catch (_: Exception) {}
        socket = null
    }

    override fun command(cmd: String, timeoutMs: Int): String {
        val out = output ?: throw IOException("Not connected")
        val inp = input ?: throw IOException("Not connected")
        out.write((cmd + "\r").toByteArray(Charsets.US_ASCII))
        out.flush()
        val sb = StringBuilder()
        val deadline = System.currentTimeMillis() + timeoutMs
        val buf = ByteArray(256)
        while (System.currentTimeMillis() < deadline) {
            val available = inp.available()
            if (available > 0) {
                val n = inp.read(buf, 0, minOf(available, buf.size))
                if (n < 0) throw IOException("Adapter closed the connection")
                sb.append(String(buf, 0, n, Charsets.US_ASCII))
                if (sb.contains('>')) break
            } else {
                Thread.sleep(8)
            }
        }
        // Empty reply = dead/stale socket (distinct from "NO DATA" = ECU asleep).
        if (sb.isEmpty()) throw IOException("Adapter did not respond to $cmd")
        return sb.toString()
    }

    override fun close() {
        try { input?.close() } catch (_: Exception) {}
        try { output?.close() } catch (_: Exception) {}
        sClose()
        input = null; output = null
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val CONNECT_TIMEOUT_MS = 12000L
    }
}

enum class ObdState {
    NO_ADAPTER, DISCONNECTED, SEARCHING, WAITING_IGNITION, LIVE, DEMO,
    BLUETOOTH_OFF, NO_PERMISSION,
}

data class ObdData(
    val speedKmh: Double? = null,
    val rpm: Double? = null,
    val coolantC: Double? = null,
    val intakeC: Double? = null,
    val fuelPct: Double? = null,
    val voltage: Double? = null,
    val loadPct: Double? = null,
    val throttlePct: Double? = null,
    val oilTempC: Double? = null,
    val mafGramsPerSec: Double? = null,
    val avgKmPerL: Double? = null,
    val gear: String = "–",
    val supportedPids: Set<Int> = emptySet(),
    val state: ObdState = ObdState.NO_ADAPTER,
    val detail: String = "",
)

/**
 * Facade over [ConnectionManager] (real OBD) + demo simulation.
 *
 * Lifecycle: a visible screen calls [resume]; home onStop calls [pause]
 * (polling + demo stop immediately, zero background CPU, no foreground
 * service, no wakelock). Every resume and every external wake event
 * (SCREEN_ON / USER_PRESENT / Bluetooth ACL / BT-on — registered
 * app-wide by DriveWelcomeApp in Greeting.kt) is forwarded to the
 * connection manager as a
 * potential wake-from-sleep, which probe-validates the socket and
 * reconnects automatically if it went stale in sleep.
 */
object ObdEngine {
    private val main = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    @Volatile private var paused = true
    @Volatile private var thread: Thread? = null
    @Volatile private var appContext: Context? = null
    @Volatile private var manager: ConnectionManager? = null

    @Volatile var data: ObdData = ObdData()
        private set

    private val listeners = mutableSetOf<(ObdData) -> Unit>()

    fun addListener(l: (ObdData) -> Unit) { synchronized(listeners) { listeners.add(l) }; l(data) }
    fun removeListener(l: (ObdData) -> Unit) { synchronized(listeners) { listeners.remove(l) } }

    private fun publish(d: ObdData) {
        data = d
        val snapshot = synchronized(listeners) { listeners.toList() }
        main.post { snapshot.forEach { it(d) } }
    }

    /** A visible screen wants data. Also a wake-from-sleep trigger. */
    fun resume(context: Context) {
        appContext = context.applicationContext
        paused = false
        manager?.onWakeEvent()
        // Mode just switched (demo on/off): publish the correct state
        // immediately instead of leaving the previous mode's data on
        // screen (setup card under a DEMO banner, or stale demo values
        // looking live) until the worker thread wakes.
        val ctx = context.applicationContext
        if (Prefs(ctx).demoMode && data.state != ObdState.DEMO) {
            publish(demoSample(DEMO_START_OFFSET_SEC, primedDemoGear(ctx),
                FuelComputer().apply { restore(42.0, 2.6) }))
        } else if (!Prefs(ctx).demoMode && data.state == ObdState.DEMO) {
            publish(precheck(ctx) ?: ObdData(state = ObdState.SEARCHING,
                detail = "Connecting to adapter…"))
        }
        if (running.compareAndSet(false, true)) {
            thread = Thread({ loop() }, "drivewelcome-obd").apply { isDaemon = true; start() }
        }
    }

    /** Home hidden: stop polling/animation immediately. */
    fun pause() { paused = true }

    /** External wake trigger (SCREEN_ON, USER_PRESENT, ACL_*, BT on). */
    fun onWakeEvent() {
        manager?.onWakeEvent()
    }

    /** Full stop + close socket (adapter changed/forgotten, setup test). */
    fun stopFully() {
        paused = true
        running.set(false)
        manager?.closeTransport()
        manager = null
        thread?.interrupt()
        thread = null
    }

    fun resetTrip() {
        manager?.resetTripRequested = true
        appContext?.let { Prefs(it).resetTrip() }
    }

    fun requestDtcs(cb: (List<Elm327.Dtc>?, String?) -> Unit) {
        val prefs = appContext?.let { Prefs(it) }
        when {
            prefs?.demoMode == true -> main.post {
                cb(
                    listOf(
                        Elm327.Dtc("P0171", Elm327.describeDtc("P0171")),
                        Elm327.Dtc("P0420", Elm327.describeDtc("P0420")),
                    ),
                    "DEMO",
                )
            }
            data.state != ObdState.LIVE && data.state != ObdState.WAITING_IGNITION ->
                main.post {
                    cb(null, "Not connected to the car. Connect the OBD adapter and " +
                        "turn the ignition on, then try again.")
                }
            else -> {
                val m = manager
                if (m == null) main.post { cb(null, "Not connected to the car.") }
                else m.dtcRequest = { codes, err -> main.post { cb(codes, err) } }
            }
        }
    }

    private fun loop() {
        while (running.get()) {
            try {
                val ctx = appContext ?: break
                if (paused) { Thread.sleep(200); continue }
                if (Prefs(ctx).demoMode) {
                    runDemo()
                    continue
                }
                val m = ConnectionManager(
                    transportFactory = {
                        val mac = Prefs(ctx).adapterMac
                        if (mac.isNullOrBlank()) null else SppTransport(ctx, mac)
                    },
                    adapterName = { Prefs(ctx).adapterName ?: "adapter" },
                    precheck = { precheck(ctx) },
                    isPaused = { paused },
                    isRunning = { running.get() && !Prefs(ctx).demoMode },
                    publish = { publish(it) },
                )
                m.gearConfigProvider = { Prefs(ctx).gearConfig() }
                m.fuelLoad = { Prefs(ctx).tripDistanceKm to Prefs(ctx).tripFuelL }
                m.fuelSave = { d, f ->
                    val p = Prefs(ctx); p.tripDistanceKm = d; p.tripFuelL = f
                }
                m.fuelCalibration = { Prefs(ctx).fuelCalib }
                manager = m
                m.runLoop()
                manager = null
            } catch (e: InterruptedException) {
                break
            } catch (e: Exception) {
                try { Thread.sleep(500) } catch (_: InterruptedException) { break }
            }
        }
        running.set(false)
    }

    /** Blocking states that must not trigger a connection attempt. */
    private fun precheck(ctx: Context): ObdData? {
        val prefs = Prefs(ctx)
        if (prefs.demoMode) return ObdData(state = ObdState.DEMO, detail = "DEMO")
        if (prefs.adapterMac.isNullOrBlank())
            return ObdData(state = ObdState.NO_ADAPTER, detail = "No OBD adapter set up yet")
        if (!BluetoothPermissions.hasConnect(ctx))
            return ObdData(state = ObdState.NO_PERMISSION, detail = "Bluetooth permission needed")
        val bt = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (bt == null || !bt.isEnabled)
            return ObdData(state = ObdState.BLUETOOTH_OFF, detail = "Bluetooth is turned off")
        return null
    }

    /**
     * Demo starts mid-drive (~62 km/h in 4th), not at a standstill:
     * the first thing a user sees should be plausible driving values,
     * not 0 km/h / idle / cold coolant.
     */
    private const val DEMO_START_OFFSET_SEC = 12.0

    /** One simulated sample at [s] seconds into the 40 s drive cycle. */
    private fun demoSample(s: Double, demoGear: GearDetector, demoFuel: FuelComputer): ObdData {
        val phase = (s % 40.0) / 40.0
        val speed = 95.0 * (0.5 - 0.5 * kotlin.math.cos(phase * 2 * Math.PI))
        // Demo rpm derived from gear ratios so gear detection is
        // internally consistent (62 km/h + ~2300 rpm = 4th, Micra).
        val cfg = appContext?.let { Prefs(it).gearConfig() } ?: GearConfig.MICRA
        val demoGearNum = when {
            speed < 18 -> 1; speed < 35 -> 2; speed < 55 -> 3
            speed < 82 -> 4; else -> minOf(5, cfg.ratios.size)
        }
        val rpm = if (speed < 2) 800.0
            else (cfg.rpmPerKmh(demoGearNum) * speed).coerceIn(800.0, 6200.0)
        return ObdData(
            speedKmh = speed,
            rpm = rpm.coerceIn(750.0, 6200.0),
            coolantC = 88.0 + 3 * sin(s / 9.0),
            intakeC = 34.0,
            fuelPct = 64.0,
            voltage = 14.1,
            loadPct = (28 + speed * 0.35).coerceIn(0.0, 92.0),
            throttlePct = (18 + speed * 0.3).coerceIn(0.0, 88.0),
            mafGramsPerSec = 4.0 + speed * 0.16,
            avgKmPerL = demoFuel.update(
                speed, 4.0 + speed * 0.16, null, System.currentTimeMillis()),
            gear = demoGear.update(rpm.coerceIn(750.0, 6200.0), speed,
                System.currentTimeMillis()),
            supportedPids = setOf(
                Elm327.PID_SPEED, Elm327.PID_RPM, Elm327.PID_COOLANT_TEMP,
                Elm327.PID_FUEL_LEVEL, Elm327.PID_ENGINE_LOAD, Elm327.PID_THROTTLE,
                Elm327.PID_MODULE_VOLTAGE, Elm327.PID_MAF,
            ),
            state = ObdState.DEMO,
            detail = "DEMO — simulated data, not your car",
        )
    }

    /** Gear detector pre-fed a stable 4th-gear sample so demo shows a
     *  gear immediately instead of "–" for the 400 ms debounce. */
    private fun primedDemoGear(ctx: Context?): GearDetector {
        val cfg = ctx?.let { Prefs(it).gearConfig() } ?: GearConfig.MICRA
        val gear = minOf(4, cfg.ratios.size)
        return GearDetector(cfg).apply {
            update(cfg.rpmPerKmh(gear) * 62.0, 62.0,
                System.currentTimeMillis() - 1000)
        }
    }

    /** Simulated drive cycle. State is always DEMO — UI must label it. */
    private fun runDemo() {
        val start = System.currentTimeMillis()
        val demoGear = primedDemoGear(appContext)
        val demoFuel = FuelComputer()
        // Seed a plausible trip so AVG shows immediately in demo.
        demoFuel.restore(42.0, 2.6)
        while (running.get() && !paused) {
            val ctx = appContext ?: return
            if (!Prefs(ctx).demoMode) return
            val s = DEMO_START_OFFSET_SEC +
                (System.currentTimeMillis() - start) / 1000.0
            publish(demoSample(s, demoGear, demoFuel))
            Thread.sleep(180)
        }
    }

    data class TestResult(val ok: Boolean, val message: String, val ecuAnswered: Boolean)

    /** One-off adapter test for setup screen. Call on a background thread. */
    fun testAdapter(context: Context, mac: String): TestResult {
        stopFully()
        val t = SppTransport(context.applicationContext, mac)
        return try {
            t.connect()
            val banner = t.command("ATZ", 5000)
            val looksElm = banner.uppercase().contains("ELM") || banner.contains(">")
            for (cmd in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATSP0")) {
                try { t.command(cmd, 2000) } catch (_: Exception) {}
            }
            val probe = Elm327.parse(t.command("0100", 6000), "0100")
            val ecu = probe.hexLines.isNotEmpty()
            TestResult(
                ok = looksElm,
                ecuAnswered = ecu,
                message = when {
                    ecu -> "Connected. Adapter answered and your car responded — ready to use."
                    looksElm -> "Adapter answered, but the car did not respond. " +
                        "Turn the ignition on and test again (you can still save it now)."
                    else -> "Connected over Bluetooth, but it did not answer like an ELM327 adapter."
                },
            )
        } catch (e: Exception) {
            TestResult(false, "Could not connect: ${e.message}. Make sure the adapter is " +
                "plugged into the car's OBD port, paired, and no other app (Torque etc.) is using it.", false)
        } finally {
            t.close()
        }
    }
}

object BluetoothPermissions {
    fun hasConnect(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 31) return true
        return context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun hasScan(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 31) {
            return context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        return context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun neededForConnect(): Array<String> =
        if (android.os.Build.VERSION.SDK_INT >= 31)
            arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT)
        else emptyArray()

    fun neededForScan(): Array<String> =
        if (android.os.Build.VERSION.SDK_INT >= 31)
            arrayOf(
                android.Manifest.permission.BLUETOOTH_SCAN,
                android.Manifest.permission.BLUETOOTH_CONNECT,
            )
        else arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
}
