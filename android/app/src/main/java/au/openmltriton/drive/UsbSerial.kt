package au.openmltriton.drive

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.SystemClock
import au.openmltriton.core.Elm327
import au.openmltriton.core.ObdException
import au.openmltriton.core.SerialIo
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber

private class PortIo(private val port: UsbSerialPort) : SerialIo {
    private val buffer = ByteArray(512)
    override fun write(data: ByteArray) = port.write(data, 1000)
    override fun read(timeoutMs: Int): ByteArray {
        val n = port.read(buffer, timeoutMs)
        return buffer.copyOf(maxOf(n, 0))
    }
    override fun flush() {
        try { port.read(buffer, 20) } catch (_: Exception) { }
    }
    override fun close() {
        try { port.close() } catch (_: Exception) { }
    }
}

class UsbAdapter(private val context: Context) {
    private val manager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
    private var lastAsked = 0L

    /** Connect to the first USB serial OBD adapter. Throws with a message the driver can act on. */
    fun connect(): Elm327 {
        val usb = manager ?: throw ObdException("This head unit has no USB host support")
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usb)
        if (drivers.isEmpty()) throw ObdException("No OBD adapter found - check the USB cable")
        var problem = "The adapter did not answer - turn the ignition on"
        for (driver in drivers) {
            if (!usb.hasPermission(driver.device)) {
                if (SystemClock.elapsedRealtime() - lastAsked > 30_000 || lastAsked == 0L) {
                    lastAsked = SystemClock.elapsedRealtime()
                    val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    val intent = Intent("au.openmltriton.USB_PERMISSION").setPackage(context.packageName)
                    usb.requestPermission(driver.device, PendingIntent.getBroadcast(context, 0, intent, flags))
                }
                problem = "Allow USB access when asked"
                continue
            }
            for (baud in listOf(115200, 38400, 9600, 57600, 500000)) {
                val connection = usb.openDevice(driver.device) ?: break
                val port = driver.ports.first()
                try {
                    port.open(connection)
                    port.setParameters(baud, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
                    try { port.dtr = true; port.rts = true } catch (_: Exception) { }
                    val elm = Elm327(PortIo(port))
                    if (elm.start()) return elm
                    elm.close()
                } catch (e: Exception) {
                    problem = "USB error: ${e.message}"
                    try { port.close() } catch (_: Exception) { }
                    connection.close()
                }
            }
        }
        throw ObdException(problem)
    }
}
