package app.altsquad.glyphgallery.openglyph

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Clean-room, zero-dependency open-source client for Nothing OS GlyphService IPC.
 * Replaces the proprietary `glyph-matrix-sdk-2.0.aar` for F-Droid compatibility.
 *
 * All wire details reflect the publicly observable Android Service & Binder interface:
 * - Service: `com.nothing.thirdparty/.GlyphService`
 * - Action: `com.nothing.thirdparty.bind_glyphservice`
 * - Permission: `com.nothing.ketchum.permission.ENABLE`
 * - Descriptor: `com.nothing.thirdparty.IGlyphService`
 */
object OpenGlyphConstants {
    const val SERVICE_PACKAGE = "com.nothing.thirdparty"
    const val SERVICE_CLASS = "com.nothing.thirdparty.GlyphService"
    const val SERVICE_ACTION = "com.nothing.thirdparty.bind_glyphservice"
    const val INTERFACE_DESCRIPTOR = "com.nothing.thirdparty.IGlyphService"

    // Matrix device model codes (Nothing OS Build.MODEL)
    const val MODEL_PHONE_3 = "A024"
    const val MODEL_PHONE_4A_PRO = "A069P"

    const val MATRIX_LENGTH_PHONE_3 = 25
    const val MATRIX_LENGTH_PHONE_4A_PRO = 13

    // Glyph Toy Messenger protocol constants
    const val MSG_GLYPH_TOY = 1
    const val MSG_GLYPH_TOY_DATA = "data"
    const val EVENT_AOD = "aod"
    const val EVENT_CHANGE = "change"
    const val EVENT_ACTION_DOWN = "action_down"
    const val EVENT_ACTION_UP = "action_up"

    // System Glyph Toys manager intents
    const val ACTION_TOYS_MANAGER_OS5 = "com.nothing.glyph.TOYS_MANAGER"
    const val ACT_AOD_TOY_SELECT = "com.nothing.thirdparty.matrix.toys.manager.AodToySelectActivity"
    const val ACT_TOYS_PREVIEW_OS5 = "com.nothing.thirdparty.matrix.toys.preview.ToysPreviewActivity"
    const val ACT_TOYS_MANAGER_LEGACY = "com.nothing.thirdparty.matrix.toys.manager.ToysManagerActivity"

    // IGlyphService Binder transaction codes
    const val TX_SET_FRAME_COLORS = 1
    const val TX_OPEN_SESSION = 2
    const val TX_CLOSE_SESSION = 3
    const val TX_REGISTER = 4
    const val TX_REGISTER_SDK = 5
    const val TX_REGISTER_MATRIX_SDK = 6
    const val TX_SET_MATRIX_COLORS = 7
    const val TX_SET_GLYPH_MATRIX_TIMEOUT = 8
    const val TX_SET_APP_MATRIX_COLORS = 9
    const val TX_CLOSE_APP_MATRIX = 10
}

class OpenGlyphClient {
    @Volatile
    private var binder: IBinder? = null

    @Volatile
    var isConnected: Boolean = false
        private set

    @Volatile
    var isRegistered: Boolean = false
        private set

    @Volatile
    private var boundContext: Context? = null

    @Volatile
    private var pendingDeviceCode: String = OpenGlyphConstants.MODEL_PHONE_4A_PRO

    private val listeners = CopyOnWriteArrayList<(Boolean) -> Unit>()

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            binder = service
            val ok = service != null && registerMatrix(pendingDeviceCode)
            isRegistered = ok
            isConnected = service != null
            notifyListeners(isConnected)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            binder = null
            isRegistered = false
            isConnected = false
            notifyListeners(false)
        }

        override fun onBindingDied(name: ComponentName?) {
            binder = null
            isRegistered = false
            isConnected = false
            notifyListeners(false)
        }
    }

    fun addConnectionListener(listener: (Boolean) -> Unit) {
        listeners.add(listener)
    }

    fun removeConnectionListener(listener: (Boolean) -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners(connected: Boolean) {
        listeners.forEach { runCatching { it(connected) } }
    }

    fun detectMatrixLength(): Int {
        val model = Build.MODEL.orEmpty().uppercase()
        return when {
            model.contains(OpenGlyphConstants.MODEL_PHONE_3) -> OpenGlyphConstants.MATRIX_LENGTH_PHONE_3
            model.contains(OpenGlyphConstants.MODEL_PHONE_4A_PRO) -> OpenGlyphConstants.MATRIX_LENGTH_PHONE_4A_PRO
            else -> 0
        }
    }

    fun isServiceAvailable(context: Context): Boolean {
        return runCatching {
            val intent = buildBindIntent()
            context.packageManager.resolveService(intent, 0) != null ||
                runCatching { context.packageManager.getPackageInfo(OpenGlyphConstants.SERVICE_PACKAGE, 0); true }.getOrDefault(false)
        }.getOrDefault(false)
    }

    private fun buildBindIntent(): Intent = Intent(OpenGlyphConstants.SERVICE_ACTION).apply {
        setPackage(OpenGlyphConstants.SERVICE_PACKAGE)
        component = ComponentName(OpenGlyphConstants.SERVICE_PACKAGE, OpenGlyphConstants.SERVICE_CLASS)
    }

    fun connect(context: Context, deviceCode: String): Boolean {
        pendingDeviceCode = deviceCode
        if (binder?.isBinderAlive == true) {
            if (!isRegistered) isRegistered = registerMatrix(deviceCode)
            notifyListeners(true)
            return true
        }
        val app = context.applicationContext
        boundContext = app
        return runCatching {
            app.bindService(buildBindIntent(), connection, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
    }

    fun disconnect() {
        runCatching { closeAppMatrix() }
        runCatching { boundContext?.unbindService(connection) }
        binder = null
        isRegistered = false
        isConnected = false
        boundContext = null
    }

    fun registerMatrix(deviceCode: String): Boolean {
        val b = binder ?: return false
        return transactBoolean(b, OpenGlyphConstants.TX_REGISTER_MATRIX_SDK) { data ->
            data.writeString(deviceCode)
        }
    }

    fun setMatrixColors(colors: IntArray): Boolean {
        val b = binder ?: return false
        return transactVoid(b, OpenGlyphConstants.TX_SET_MATRIX_COLORS) { data ->
            data.writeIntArray(colors)
        }
    }

    fun setAppMatrixColors(colors: IntArray): Boolean {
        val b = binder ?: return false
        return transactVoid(b, OpenGlyphConstants.TX_SET_APP_MATRIX_COLORS) { data ->
            data.writeIntArray(colors)
        }
    }

    fun setGlyphMatrixTimeout(ignoreTimeout: Boolean): Boolean {
        val b = binder ?: return false
        return transactVoid(b, OpenGlyphConstants.TX_SET_GLYPH_MATRIX_TIMEOUT) { data ->
            data.writeInt(if (ignoreTimeout) 1 else 0)
        }
    }

    fun closeAppMatrix(): Boolean {
        val b = binder ?: return false
        return transactVoid(b, OpenGlyphConstants.TX_CLOSE_APP_MATRIX) {}
    }

    private inline fun transactVoid(
        target: IBinder,
        txCode: Int,
        writeArgs: (Parcel) -> Unit
    ): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(OpenGlyphConstants.INTERFACE_DESCRIPTOR)
            writeArgs(data)
            val ok = target.transact(txCode, data, reply, 0)
            if (ok) reply.readException()
            ok
        } catch (_: Throwable) {
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private inline fun transactBoolean(
        target: IBinder,
        txCode: Int,
        writeArgs: (Parcel) -> Unit
    ): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(OpenGlyphConstants.INTERFACE_DESCRIPTOR)
            writeArgs(data)
            val ok = target.transact(txCode, data, reply, 0)
            if (!ok) return false
            reply.readException()
            reply.readInt() != 0
        } catch (_: Throwable) {
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }
}
