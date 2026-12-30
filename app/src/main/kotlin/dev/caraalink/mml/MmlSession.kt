package dev.caraalink.mml

import android.content.Context
import android.hardware.usb.UsbAccessory
import android.util.Log
import android.view.MotionEvent
import dev.caraalink.connection.ConnectionPhase
import dev.caraalink.connection.ConnectionStateHolder
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.link.CarSession
import dev.caraalink.link.MirrorControlChannel
import dev.caraalink.usb.UsbAccessoryConnection
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * MM-Link (alpha): serves the CarDisplay over RFB to a JVC Kenwood Display Audio viewer.
 *
 * Two bearers, both clean-room:
 *  - TCP listen on [port] (Wi-Fi / loopback testing; also what MmlCommand `t=L;p=5900` describes)
 *  - USB accessory (manufacturer `com.jvckenwood`, model `mmlink`) once the head unit claims it
 *
 * Screen source is the same CarDisplay/CarSession AA path as CarbitLink, rendered into an
 * ImageReader (see CarSession.startMml) instead of the H.264 encoder.
 */
class MmlSession(
    private val context: Context,
    private val accessory: UsbAccessory?,
    private val port: Int,
    private val onEnded: (String) -> Unit,
) {
    private val logger = DiagnosticLogger(context, "mml")
    private var car: CarSession? = null
    private var reader: android.media.ImageReader? = null
    private var serverSocket: ServerSocket? = null
    private var usb: UsbAccessoryConnection? = null
    @Volatile private var client: Socket? = null
    @Volatile private var stopped = false
    private var thread: Thread? = null

    fun start(): Boolean {
        val acc = accessory
        val connection = if (acc != null) {
            UsbAccessoryConnection.open(context, acc) ?: run {
                logger.log("openAccessory() returned null for ${acc.manufacturer}/${acc.model}")
                return false
            }
        } else null
        usb = connection
        if (connection == null) {
            try {
                serverSocket = ServerSocket(port, 2, InetAddress.getByName("0.0.0.0")).apply { reuseAddress = true }
            } catch (e: Exception) {
                logger.log("bind TCP port $port failed: $e")
                return false
            }
        }
        val session = CarSession(context, accessory = accessory) { reason ->
            if (!stopped) onEnded(reason)
        }
        car = session
        reader = try {
            session.startMml(WIDTH, HEIGHT, FPS, dev.caraalink.settings.AppSettings.videoBitrateKbps(context))
        } catch (e: Exception) {
            logger.log("startMml failed: $e")
            stop()
            return false
        }
        thread = Thread({ serve() }, "MmlServer").also { it.isDaemon = true; it.start() }
        logger.log(
            "MM-Link alpha started ${WIDTH}x$HEIGHT via " +
                (if (connection != null) "USB accessory" else "TCP :$port"),
        )
        return true
    }

    fun stop() {
        if (stopped) return
        stopped = true
        runCatching { client?.close() }
        runCatching { serverSocket?.close() }
        thread?.interrupt()
        runCatching { usb?.close() }
        val c = car
        car = null
        runCatching { c?.stop() }
        reader = null
        logger.log("MM-Link stopped")
    }

    private fun serve() {
        val video = MmlVideo(reader ?: return)
        val connection = usb
        if (connection != null) {
            ConnectionStateHolder.update { it.copy(phase = ConnectionPhase.ATTACHED, carName = "MM-Link") }
            serveOne(connection.input, connection.output, video)
            if (!stopped) onEnded("USB viewer disconnected")
            return
        }
        while (!stopped) {
            val socket = try {
                serverSocket?.accept()
            } catch (e: Exception) {
                if (stopped) return
                logger.log("accept failed: $e")
                continue
            } ?: continue
            client = socket
            runCatching { socket.tcpNoDelay = true }
            logger.log("viewer connected from ${socket.inetAddress?.hostAddress}")
            ConnectionStateHolder.update { it.copy(phase = ConnectionPhase.STREAMING, carName = "MM-Link") }
            try {
                socket.use { s -> serveOne(s.getInputStream(), s.getOutputStream(), video) }
            } catch (e: Exception) {
                logger.log("viewer session: $e")
            } finally {
                client = null
            }
            if (stopped) return
            logger.log("viewer disconnected")
            ConnectionStateHolder.update { it.copy(phase = ConnectionPhase.ATTACHED) }
        }
    }

    private fun serveOne(input: InputStream, output: OutputStream, video: RfbVideo) {
        var down = false
        var announced = false
        val server = RfbServer(input, output, video, object : RfbListener {
            override fun onPointer(buttonMask: Int, x: Int, y: Int) {
                val left = buttonMask and 1 != 0
                val c = car ?: return
                when {
                    left && !down -> {
                        down = true
                        c.onTouch(MotionEvent.ACTION_DOWN, x, y)
                    }
                    left && down -> c.onTouch(MotionEvent.ACTION_MOVE, x, y)
                    !left && down -> {
                        down = false
                        c.onTouch(MotionEvent.ACTION_UP, x, y)
                    }
                }
            }

            override fun onKey(down: Boolean, keysym: Int) {
                if (!down) return
                val key = when (keysym) {
                    0xff50 -> MirrorControlChannel.KEY_HOME
                    0xff1b, 0xff08 -> MirrorControlChannel.KEY_BACK
                    else -> return
                }
                car?.onKey(key)
            }

            override fun onConnected(encoding: String) {
                if (!announced) {
                    announced = true
                    logger.log("RFB viewer active, encoding=$encoding")
                }
            }

            override fun log(line: String) = logger.log(line)
        })
        server.run()
    }

    companion object {
        const val WIDTH = 1024
        const val HEIGHT = 600
        const val FPS = 30
        private const val TAG = "MmlSession"
    }
}
