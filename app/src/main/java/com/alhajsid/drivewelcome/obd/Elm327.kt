package com.alhajsid.drivewelcome.obd

/**
 * Pure ELM327 / OBD-II protocol logic — no Android dependencies, fully
 * unit-tested with replayed adapter strings.
 *
 * Written from scratch for DriveWelcome (the classic pires/obd-java-api is
 * archived/unmaintained). Handles the realities of cheap ELM327 clones:
 * echo, SEARCHING..., NO DATA, UNABLE TO CONNECT, STOPPED, "?", spaces or
 * no spaces, multi-ECU replies (same PID answered by two ECUs), and the
 * ">" prompt as the only reliable response delimiter.
 */
object Elm327 {

    enum class Error { NO_DATA, UNABLE_TO_CONNECT, STOPPED, UNKNOWN_COMMAND, BUS_ERROR, CAN_ERROR, BUFFER_FULL, OTHER }

    /** Result of parsing one raw response (everything up to and incl. ">"). */
    data class Response(
        val raw: String,
        /** Hex byte lines, e.g. [0x41, 0x0D, 0x3C] for "41 0D 3C". One entry per line. */
        val hexLines: List<List<Int>>,
        val error: Error? = null,
        /** Non-hex text lines (e.g. "ELM327 v1.5", "12.4V"). */
        val textLines: List<String> = emptyList(),
    ) {
        val isError get() = error != null
    }

    /**
     * Parse a raw adapter reply. [sentCommand] is stripped if echoed back.
     * The trailing ">" prompt and CR/LF are removed.
     */
    fun parse(rawInput: String, sentCommand: String? = null): Response {
        val raw = rawInput
        var body = rawInput.replace(">", " ").replace("\r", "\n")
        val lines = body.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        val hexLines = mutableListOf<List<Int>>()
        val textLines = mutableListOf<String>()
        var error: Error? = null
        val cmdNorm = sentCommand?.replace(" ", "")?.uppercase()
        for (line in lines) {
            val upper = line.uppercase()
            val compact = upper.replace(" ", "")
            if (cmdNorm != null && compact == cmdNorm) continue // echo
            when {
                upper.startsWith("SEARCHING") -> continue
                upper == "NO DATA" -> error = Error.NO_DATA
                upper.startsWith("UNABLE TO CONNECT") -> error = Error.UNABLE_TO_CONNECT
                upper == "STOPPED" -> error = Error.STOPPED
                upper == "?" -> error = Error.UNKNOWN_COMMAND
                upper.contains("BUS ERROR") || upper.contains("BUS INIT") && upper.contains("ERROR") ->
                    error = Error.BUS_ERROR
                upper.contains("CAN ERROR") -> error = Error.CAN_ERROR
                upper.contains("BUFFER FULL") -> error = Error.BUFFER_FULL
                upper == "OK" -> textLines.add(line)
                else -> {
                    val bytes = parseHexLine(compact)
                    if (bytes != null) hexLines.add(bytes) else textLines.add(line)
                }
            }
        }
        // "41 0D .." data wins over a stray error line from a second ECU.
        if (hexLines.isNotEmpty() && error == Error.NO_DATA) error = null
        return Response(raw, hexLines, error, textLines)
    }

    /** "410D3C" -> [0x41,0x0D,0x3C]; null if not clean hex bytes. */
    fun parseHexLine(compact: String): List<Int>? {
        if (compact.length < 2 || compact.length % 2 != 0) return null
        if (!compact.all { it in '0'..'9' || it in 'A'..'F' }) return null
        return compact.chunked(2).map { it.toInt(16) }
    }

    /**
     * Extract data bytes for Mode 01 [pid] from a response.
     * Reply format: 0x41, pid, A, B, ... Multi-ECU: first matching line wins.
     * Returns bytes after the pid byte, or null.
     */
    fun pidData(resp: Response, pid: Int): List<Int>? {
        for (line in resp.hexLines) {
            if (line.size >= 2 && line[0] == 0x41 && line[1] == pid) {
                return line.drop(2)
            }
        }
        return null
    }

    // ---- Mode 01 PID formulas (SAE J1979) ----

    const val PID_ENGINE_LOAD = 0x04
    const val PID_COOLANT_TEMP = 0x05
    const val PID_RPM = 0x0C
    const val PID_SPEED = 0x0D
    const val PID_INTAKE_TEMP = 0x0F
    const val PID_MAF = 0x10
    const val PID_THROTTLE = 0x11
    const val PID_FUEL_LEVEL = 0x2F
    const val PID_MODULE_VOLTAGE = 0x42
    const val PID_OIL_TEMP = 0x5C
    const val PID_FUEL_RATE = 0x5E

    fun rpm(data: List<Int>): Double? =
        if (data.size >= 2) (256.0 * data[0] + data[1]) / 4.0 else null

    fun speedKmh(data: List<Int>): Double? =
        if (data.isNotEmpty()) data[0].toDouble() else null

    fun coolantC(data: List<Int>): Double? =
        if (data.isNotEmpty()) data[0] - 40.0 else null

    fun intakeC(data: List<Int>): Double? = coolantC(data)

    fun oilTempC(data: List<Int>): Double? = coolantC(data)

    /** Percent PIDs: load (04), throttle (11), fuel level (2F). */
    fun percent(data: List<Int>): Double? =
        if (data.isNotEmpty()) data[0] * 100.0 / 255.0 else null

    fun mafGramsPerSec(data: List<Int>): Double? =
        if (data.size >= 2) (256.0 * data[0] + data[1]) / 100.0 else null

    fun moduleVoltage(data: List<Int>): Double? =
        if (data.size >= 2) (256.0 * data[0] + data[1]) / 1000.0 else null

    /** Parse an ATRV reply like "12.4V" / "14.1v" / "12.35V". */
    fun parseAtrv(resp: Response): Double? {
        val candidates = resp.textLines + resp.raw.replace(">", " ").split("\r", "\n")
        for (c in candidates) {
            val m = Regex("""(\d+(?:\.\d+)?)\s*[Vv]""").find(c.trim())
            if (m != null) return m.groupValues[1].toDoubleOrNull()
        }
        return null
    }

    /**
     * Supported-PID bitmap: reply to 0100/0120/0140 is 41 00 BE 1F A8 13 —
     * 4 bytes, MSB first; bit set = PID (base + bitIndex + 1) supported.
     * [basePid] is 0x00, 0x20 or 0x40.
     */
    fun supportedPids(resp: Response, basePid: Int): Set<Int> {
        val data = pidData(resp, basePid) ?: return emptySet()
        if (data.size < 4) return emptySet()
        val out = mutableSetOf<Int>()
        for (i in 0 until 32) {
            val byte = data[i / 8]
            val bit = 7 - (i % 8)
            if (byte and (1 shl bit) != 0) out.add(basePid + i + 1)
        }
        return out
    }

    // ---- Mode 03 fault codes ----

    data class Dtc(val code: String, val description: String)

    /**
     * Decode Mode 03 reply: 43 xx xx xx xx ... each pair is one DTC.
     * First two bits pick the letter (P/C/B/U), next two bits the first
     * digit, then three hex digits. 00 00 padding is skipped. Multi-frame /
     * multi-ECU lines are merged and de-duplicated.
     */
    fun decodeDtcs(resp: Response): List<Dtc> {
        val codes = linkedSetOf<String>()
        for (line in resp.hexLines) {
            if (line.isEmpty() || line[0] != 0x43) continue
            var i = 1
            // Some ECUs include a count byte after 43 (CAN): if remaining
            // byte count is odd, the first byte is the DTC count.
            if ((line.size - 1) % 2 == 1) i = 2
            while (i + 1 < line.size + 1 && i + 1 <= line.lastIndex) {
                val a = line[i]; val b = line[i + 1]; i += 2
                if (a == 0 && b == 0) continue
                val letter = when ((a shr 6) and 0x3) {
                    0 -> 'P'; 1 -> 'C'; 2 -> 'B'; else -> 'U'
                }
                val d1 = (a shr 4) and 0x3
                val d2 = a and 0xF
                val d3 = (b shr 4) and 0xF
                val d4 = b and 0xF
                codes.add("$letter$d1${hexDigit(d2)}${hexDigit(d3)}${hexDigit(d4)}")
            }
        }
        return codes.map { Dtc(it, describeDtc(it)) }
    }

    private fun hexDigit(v: Int): Char = if (v < 10) '0' + v else 'A' + (v - 10)

    /** Plain descriptions for common codes; honest generic fallback otherwise. */
    fun describeDtc(code: String): String = COMMON_DTCS[code] ?: genericDescription(code)

    private fun genericDescription(code: String): String {
        val system = when (code.firstOrNull()) {
            'P' -> "Powertrain (engine / transmission)"
            'C' -> "Chassis (brakes / steering / suspension)"
            'B' -> "Body (airbags / comfort / lighting)"
            'U' -> "Network / communication between modules"
            else -> "Unknown system"
        }
        val generic = code.getOrNull(1) == '0' || code.getOrNull(1) == '2'
        return "$system fault${if (generic) " (generic OBD-II code)" else " (manufacturer-specific code)"}. " +
            "Ask a mechanic to diagnose it — DriveWelcome only reads codes, it does not clear them."
    }

    private val COMMON_DTCS = mapOf(
        "P0100" to "Mass air flow (MAF) sensor circuit fault",
        "P0101" to "Mass air flow (MAF) sensor range / performance problem",
        "P0102" to "Mass air flow (MAF) sensor signal too low",
        "P0113" to "Intake air temperature sensor signal too high",
        "P0115" to "Engine coolant temperature sensor circuit fault",
        "P0117" to "Engine coolant temperature sensor signal too low",
        "P0118" to "Engine coolant temperature sensor signal too high",
        "P0120" to "Throttle position sensor circuit fault",
        "P0128" to "Coolant thermostat stuck open / engine not warming up",
        "P0130" to "Oxygen sensor circuit fault (bank 1, sensor 1)",
        "P0131" to "Oxygen sensor voltage too low (bank 1, sensor 1)",
        "P0135" to "Oxygen sensor heater fault (bank 1, sensor 1)",
        "P0171" to "Fuel system too lean (bank 1) — often a vacuum leak or dirty MAF",
        "P0172" to "Fuel system too rich (bank 1)",
        "P0174" to "Fuel system too lean (bank 2)",
        "P0300" to "Random / multiple cylinder misfire detected",
        "P0301" to "Cylinder 1 misfire detected",
        "P0302" to "Cylinder 2 misfire detected",
        "P0303" to "Cylinder 3 misfire detected",
        "P0304" to "Cylinder 4 misfire detected",
        "P0325" to "Knock sensor circuit fault",
        "P0335" to "Crankshaft position sensor circuit fault",
        "P0340" to "Camshaft position sensor circuit fault",
        "P0401" to "Exhaust gas recirculation (EGR) flow insufficient",
        "P0420" to "Catalytic converter efficiency below threshold (bank 1)",
        "P0430" to "Catalytic converter efficiency below threshold (bank 2)",
        "P0440" to "Evaporative emissions (EVAP) system fault",
        "P0442" to "Small EVAP leak detected — check the fuel cap first",
        "P0455" to "Large EVAP leak detected — check the fuel cap first",
        "P0500" to "Vehicle speed sensor fault",
        "P0505" to "Idle air control system fault",
        "P0562" to "System voltage too low — check battery and alternator",
        "P0563" to "System voltage too high — check alternator",
        "P0600" to "Serial communication link fault between modules",
        "P0700" to "Transmission control system fault (check transmission codes)",
        "P0715" to "Transmission input speed sensor fault",
        "U0100" to "Lost communication with engine control module (ECM)",
        "U0121" to "Lost communication with ABS control module",
    )

    /** Init sequence sent after every SPP connect. ATSP0 = auto protocol. */
    val INIT_COMMANDS = listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATAT1", "ATSP0")

    fun pidCommand(pid: Int): String = "01%02X".format(pid)
}
