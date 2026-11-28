package au.openmltriton.core

open class ObdException(message: String) : Exception(message)
class NoData(message: String = "no data") : ObdException(message)

/** Anything that can answer an OBD request (real adapter or simulator). */
interface ObdLink {
    val name: String
    fun request(payload: ByteArray): List<ByteArray>
    /** Adapter supply voltage, if the adapter can measure it. */
    fun voltage(): Double? = null
    fun close() {}
}

enum class Pid(val code: Int, val label: String, val unit: String, val bytes: Int) {
    LOAD(0x04, "Engine load", "%", 1),
    COOLANT(0x05, "Coolant", "°C", 1),
    STFT(0x06, "Short fuel trim", "%", 1),
    LTFT(0x07, "Long fuel trim", "%", 1),
    MAP(0x0B, "Manifold pressure", "kPa", 1),
    RPM(0x0C, "Engine speed", "rpm", 2),
    SPEED(0x0D, "Vehicle speed", "km/h", 1),
    TIMING(0x0E, "Timing advance", "°", 1),
    IAT(0x0F, "Intake air", "°C", 1),
    MAF(0x10, "Air flow", "g/s", 2),
    THROTTLE(0x11, "Throttle", "%", 1),
    O2(0x14, "O2 sensor", "V", 2),
    FUEL_LEVEL(0x2F, "Fuel level", "%", 1),
    VOLTAGE(0x42, "ECU voltage", "V", 2);

    fun decode(d: ByteArray): Double {
        if (d.size < bytes) throw NoData("short reply for $label")
        val a = d[0].toInt() and 0xFF
        val ab = if (d.size > 1) a * 256 + (d[1].toInt() and 0xFF) else a
        return when (this) {
            LOAD, THROTTLE, FUEL_LEVEL -> a * 100.0 / 255
            COOLANT, IAT -> a - 40.0
            STFT, LTFT -> (a - 128) * 100.0 / 128
            MAP, SPEED -> a.toDouble()
            RPM -> ab / 4.0
            TIMING -> a / 2.0 - 64
            MAF -> ab / 100.0
            O2 -> a * 0.005
            VOLTAGE -> ab / 1000.0
        }
    }

    companion object {
        fun of(code: Int) = values().firstOrNull { it.code == code }
    }
}

private val HEX = Regex("^[0-9A-F]+$")
private val FRAME = Regex("^[0-9A-F]:.*")
private val ELM_ERRORS = setOf("?", "CANERROR", "BUSERROR", "UNABLETOCONNECT", "BUSBUSY", "FBERROR", "DATAERROR")

fun hexBytes(s: String): ByteArray {
    if (s.length % 2 != 0 || (s.isNotEmpty() && !HEX.matches(s))) throw ObdException("unparseable reply: $s")
    return ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

/** Turn ELM327 text (headers off) into response payloads, including CAN multi-frame replies. */
fun parseElmReply(raw: String): List<ByteArray> {
    val out = mutableListOf<ByteArray>()
    var multi: MutableList<Byte>? = null
    var length = Int.MAX_VALUE
    for (line in raw.split('\r', '\n')) {
        val s = line.replace(" ", "").trim().uppercase()
        if (s.isEmpty() || s.startsWith("SEARCHING") || s.startsWith("BUSINIT") || s.startsWith("STOPPED")) continue
        if (s == "NODATA") throw NoData()
        if (s in ELM_ERRORS) throw ObdException(s)
        if (FRAME.matches(s)) {
            val m = multi ?: mutableListOf<Byte>().also { multi = it }
            m.addAll(hexBytes(s.substring(2)).toList())
        } else if (s.length == 3 && HEX.matches(s) && multi == null) { // byte count before CAN frames
            multi = mutableListOf()
            length = s.toInt(16)
        } else {
            out.add(hexBytes(s))
        }
    }
    multi?.let { if (it.isNotEmpty()) out.add(it.take(length).toByteArray()) }
    if (out.isEmpty()) throw NoData("empty reply")
    return out
}

object Obd {
    private fun all(link: ObdLink, request: ByteArray, expect: Int): List<ByteArray> {
        val good = link.request(request).filter { it.isNotEmpty() && (it[0].toInt() and 0xFF) == expect }
        if (good.isEmpty()) throw NoData("no positive response")
        return good
    }

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    fun supported(link: ObdLink): Set<Int> {
        val found = sortedSetOf<Int>()
        var base = 0
        while (base <= 0xC0) {
            var mask = 0L
            for (r in all(link, bytes(1, base), 0x41)) {
                var m = 0L
                for (i in 0 until 4) m = (m shl 8) or (r.getOrNull(2 + i)?.toLong()?.and(0xFF) ?: 0L)
                mask = mask or m
            }
            for (i in 0 until 32) if (mask and (1L shl (31 - i)) != 0L) found.add(base + i + 1)
            if (mask and 1L == 0L) break
            base += 0x20
        }
        return found.filter { it % 0x20 != 0 }.toSet()
    }

    fun read(link: ObdLink, pid: Pid): Double {
        val r = all(link, bytes(1, pid.code), 0x41).first()
        return pid.decode(r.copyOfRange(minOf(2, r.size), r.size))
    }

    fun decodeDtc(code: Int): String =
        "PCBU"[(code shr 14) and 3].toString() + ((code shr 12) and 3) +
            "%X%X%X".format((code shr 8) and 0xF, (code shr 4) and 0xF, code and 0xF)

    fun readCodes(link: ObdLink, pending: Boolean = false): List<String> {
        val service = if (pending) 0x07 else 0x03
        val codes = LinkedHashSet<String>()
        for (r in all(link, bytes(service), service + 0x40)) {
            var body = r.copyOfRange(1, r.size)
            if (body.size % 2 != 0) body = body.copyOfRange(1, body.size) // CAN adds a count byte
            var i = 0
            while (i + 1 < body.size) {
                val v = (body[i].toInt() and 0xFF) * 256 + (body[i + 1].toInt() and 0xFF)
                if (v != 0) codes.add(decodeDtc(v))
                i += 2
            }
        }
        return codes.toList()
    }

    fun clearCodes(link: ObdLink) {
        all(link, bytes(4), 0x44)
    }

    /** VIN (pid 2) or calibration id (pid 4). */
    fun info(link: ObdLink, pid: Int): String? = try {
        val parts = all(link, bytes(9, pid), 0x49).sortedBy { it.getOrNull(2)?.toInt() ?: 0 }
        val text = parts.flatMap { it.drop(3) }.filter { it.toInt() != 0 }.toByteArray()
        String(text, Charsets.US_ASCII).trim().ifEmpty { null }
    } catch (e: ObdException) {
        null
    }
}

/** Raw serial port as the ELM327 protocol needs it. */
interface SerialIo {
    fun write(data: ByteArray)
    /** Returns whatever arrived within the timeout (possibly empty). */
    fun read(timeoutMs: Int): ByteArray
    fun flush() {}
    fun close()
}

class Elm327(private val io: SerialIo, private val timeoutMs: Long = 10_000) : ObdLink {
    override var name = "ELM327"
        private set
    val log = ArrayDeque<String>()

    private fun note(line: String) = synchronized(log) {
        log.addLast(line)
        while (log.size > 600) log.removeFirst()
    }

    @Synchronized
    fun command(cmd: String, timeout: Long = timeoutMs): String {
        io.flush()
        io.write((cmd + "\r").toByteArray())
        val buf = StringBuilder()
        val end = System.currentTimeMillis() + timeout
        while (System.currentTimeMillis() < end) {
            val chunk = io.read(100)
            if (chunk.isNotEmpty()) {
                buf.append(String(chunk, Charsets.ISO_8859_1))
                if (buf.trimEnd().endsWith(">")) {
                    val out = buf.toString().replace(">", "").trim()
                    note("> $cmd | < ${out.replace("\r", "\\r")}")
                    return out
                }
            }
        }
        note("> $cmd | TIMEOUT")
        throw ObdException("adapter timed out on $cmd")
    }

    /** Reset and configure. Returns false if nothing like an ELM327 answered (wrong baud). */
    fun start(): Boolean {
        val id = try { command("ATZ", 2_500) } catch (e: ObdException) { return false }
        val up = id.uppercase()
        if (listOf("ELM", "STN", "OBDLINK").none { it in up }) return false
        name = id.lines().lastOrNull { it.isNotBlank() }?.trim() ?: "ELM327"
        for (c in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATCAF1", "ATSP0")) command(c)
        return true
    }

    override fun request(payload: ByteArray): List<ByteArray> =
        parseElmReply(command(payload.joinToString("") { "%02X".format(it.toInt() and 0xFF) }))

    override fun voltage(): Double? =
        Regex("([0-9]+\\.[0-9]+)V").find(command("ATRV"))?.groupValues?.get(1)?.toDouble()

    override fun close() = io.close()
}
