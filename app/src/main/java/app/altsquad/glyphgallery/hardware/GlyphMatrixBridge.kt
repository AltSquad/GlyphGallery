package app.altsquad.glyphgallery.hardware

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphFrameData
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList

data class HardwareStatus(
    val manufacturer: String,
    val model: String,
    val sdkInt: Int,
    val isNothingDevice: Boolean,
    val detectedDevice: GlyphDevice?,
    val ketchumSdkPresent: Boolean,
    val isConnected: Boolean,
    val note: String
)

/**
 * Reflection bridge for Nothing `glyph-matrix-sdk-2.0.aar` (`com.nothing.ketchum.*`).
 * Compiles standalone without proprietary blobs; binds real hardware automatically when
 * the AAR is bundled (as done in GitHub Actions CI builds).
 */
object GlyphMatrixBridge {

    private const val MANAGER_CLASS = "com.nothing.ketchum.GlyphMatrixManager"
    private const val CALLBACK_CLASS = "com.nothing.ketchum.GlyphMatrixManager\$Callback"
    private const val GLYPH_CLASS = "com.nothing.ketchum.Glyph"
    private const val COMMON_CLASS = "com.nothing.ketchum.Common"
    private const val TOYS_PKG = "com.nothing.thirdparty"
    private const val TOYS_ACT = "com.nothing.thirdparty.matrix.toys.manager.ToysManagerActivity"

    @Volatile
    private var managerInstance: Any? = null

    @Volatile
    var isConnected: Boolean = false
        private set

    private val connectListeners = CopyOnWriteArrayList<(Boolean) -> Unit>()

    fun addConnectionListener(listener: (Boolean) -> Unit) {
        connectListeners.add(listener)
    }

    fun removeConnectionListener(listener: (Boolean) -> Unit) {
        connectListeners.remove(listener)
    }

    private fun notifyListeners(connected: Boolean) {
        isConnected = connected
        connectListeners.forEach { runCatching { it(connected) } }
    }

    fun isSdkPresent(): Boolean = runCatching {
        Class.forName(MANAGER_CLASS)
        true
    }.getOrDefault(false)

    /** Reads `Common.getDeviceMatrixLength()` when SDK is present (13 on Phone (4a) Pro, 25 on Phone (3)). */
    fun queryDeviceMatrixLength(): Int? = runCatching {
        val common = Class.forName(COMMON_CLASS)
        val method = common.getMethod("getDeviceMatrixLength")
        (method.invoke(null) as? Int)?.takeIf { it > 0 }
    }.getOrNull()

    fun detectDevice(): GlyphDevice? {
        val mfr = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        val isNothing = mfr.equals("Nothing", ignoreCase = true)
        val sdkLen = queryDeviceMatrixLength()
        return when {
            sdkLen == 13 -> GlyphDevice.PHONE_4A_PRO
            sdkLen == 25 -> GlyphDevice.PHONE_3
            model.equals("A069P", ignoreCase = true) -> GlyphDevice.PHONE_4A_PRO
            isNothing && Build.VERSION.SDK_INT >= 35 -> GlyphDevice.PHONE_3
            else -> null
        }
    }

    fun inspect(context: Context): HardwareStatus {
        val mfr = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        val isNothing = mfr.equals("Nothing", ignoreCase = true)
        val sdkPresent = isSdkPresent()
        val detected = detectDevice()

        val note = when {
            !sdkPresent && !isNothing -> "Симулятор (SDK не встроен)"
            !sdkPresent && isNothing -> "Nothing найден, но SDK не встроен в сборку"
            sdkPresent && !isNothing -> "SDK встроен · устройство не Nothing (симулятор)"
            isConnected -> "Подключено к ${detected?.shortName ?: "Glyph Matrix"}"
            else -> "SDK готов · ожидание подключения"
        }

        return HardwareStatus(
            manufacturer = mfr.ifBlank { "Неизвестно" },
            model = model.ifBlank { "Неизвестно" },
            sdkInt = Build.VERSION.SDK_INT,
            isNothingDevice = isNothing,
            detectedDevice = detected,
            ketchumSdkPresent = sdkPresent,
            isConnected = isConnected,
            note = note
        )
    }

    /** Resolves official `Glyph.DEVICE_23112` (Phone 3) or `Glyph.DEVICE_25111p` (Phone 4a Pro). */
    private fun resolveDeviceConstant(device: GlyphDevice): String {
        val fieldName = when (device) {
            GlyphDevice.PHONE_3 -> "DEVICE_23112"
            GlyphDevice.PHONE_4A_PRO -> "DEVICE_25111p"
        }
        return runCatching {
            val glyphClass = Class.forName(GLYPH_CLASS)
            glyphClass.getField(fieldName).get(null) as? String ?: device.sdkTarget
        }.getOrDefault(device.sdkTarget)
    }

    /** Connects to Nothing system Glyph proxy service and registers target device. */
    @Synchronized
    fun connect(context: Context, fallbackDevice: GlyphDevice = GlyphDevice.PHONE_4A_PRO, onConnected: (() -> Unit)? = null): Boolean {
        if (!isSdkPresent()) return false
        val targetDevice = detectDevice() ?: fallbackDevice
        val appContext = context.applicationContext

        return runCatching {
            val mgrClass = Class.forName(MANAGER_CLASS)
            val cbClass = Class.forName(CALLBACK_CLASS)

            val mgr = managerInstance ?: mgrClass.getMethod("getInstance", Context::class.java)
                .invoke(null, appContext)
                ?: return false
            managerInstance = mgr

            if (isConnected) {
                onConnected?.invoke()
                return true
            }

            val proxy = Proxy.newProxyInstance(
                cbClass.classLoader,
                arrayOf(cbClass)
            ) { _, method, _ ->
                when (method.name) {
                    "onServiceConnected" -> {
                        runCatching {
                            val devConst = resolveDeviceConstant(targetDevice)
                            mgrClass.getMethod("register", String::class.java).invoke(mgr, devConst)
                        }
                        notifyListeners(true)
                        onConnected?.invoke()
                    }
                    "onServiceDisconnected" -> {
                        notifyListeners(false)
                    }
                }
                null
            }

            mgrClass.getMethod("init", cbClass).invoke(mgr, proxy)
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun disconnect() {
        val mgr = managerInstance ?: return
        runCatching {
            mgr.javaClass.getMethod("turnOff").invoke(mgr)
        }
        runCatching {
            mgr.javaClass.getMethod("unInit").invoke(mgr)
        }
        notifyListeners(false)
    }

    fun turnOff(): Boolean {
        val mgr = managerInstance ?: return false
        return runCatching {
            mgr.javaClass.getMethod("turnOff").invoke(mgr)
            true
        }.getOrDefault(false)
    }

    /** Sends frame directly from foreground app (`setAppMatrixFrame(int[])`, requires OS 20250801+). */
    fun pushAppFrame(device: GlyphDevice, frame: GlyphFrameData): Boolean {
        val mgr = managerInstance ?: return false
        val arr = toHardwareArray(device, frame)
        return runCatching {
            mgr.javaClass.getMethod("setAppMatrixFrame", IntArray::class.java).invoke(mgr, arr)
            true
        }.getOrElse {
            // Fallback for older service builds
            runCatching {
                mgr.javaClass.getMethod("setMatrixFrame", IntArray::class.java).invoke(mgr, arr)
                true
            }.getOrDefault(false)
        }
    }

    /** Sends frame from Glyph Toy service (`setMatrixFrame(int[])`). */
    fun pushToyFrame(device: GlyphDevice, frame: GlyphFrameData): Boolean {
        val mgr = managerInstance ?: return false
        val arr = toHardwareArray(device, frame)
        return runCatching {
            mgr.javaClass.getMethod("setMatrixFrame", IntArray::class.java).invoke(mgr, arr)
            true
        }.getOrDefault(false)
    }

    fun openSystemToysManager(context: Context): Boolean {
        val candidates = listOf(
            Intent().apply { component = ComponentName(TOYS_PKG, TOYS_ACT) },
            Intent().apply { component = ComponentName("com.nothing.thirdparty", "com.nothing.thirdparty.matrix.toys.ToysManagerActivity") },
            Intent().apply { component = ComponentName("com.nothing.settings", "com.nothing.settings.glyph.GlyphToyManagerActivity") },
            Intent().apply { component = ComponentName("com.android.settings", "com.nothing.settings.glyphs.GlyphToysActivity") },
            Intent().apply { component = ComponentName("com.android.settings", "com.android.settings.Settings\$GlyphSettingsActivity") },
            Intent("com.nothing.glyph.TOY_MANAGER"),
            Intent("com.nothing.settings.GLYPH_INTERFACE"),
            Intent("android.settings.GLYPH_SETTINGS")
        )
        for (base in candidates) {
            val ok = runCatching {
                val intent = base.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
            if (ok) return true
        }
        // Final fallback: direct launch attempt ignoring resolveActivity (for Nothing OS 5 package visibility)
        for (base in candidates.take(4)) {
            val ok = runCatching {
                base.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(base)
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    fun toHardwareArray(device: GlyphDevice, frame: GlyphFrameData): IntArray =
        GlyphMatrixMask.toSquareGrid(device, frame)

    /** Connects to GlyphMatrixManager and waits briefly for `onServiceConnected` before returning. */
    suspend fun connectAndWait(
        context: Context,
        fallbackDevice: GlyphDevice = GlyphDevice.PHONE_4A_PRO,
        timeoutMs: Long = 1500L
    ): Boolean {
        if (!isSdkPresent()) return false
        if (isConnected && managerInstance != null) return true
        val done = kotlinx.coroutines.CompletableDeferred<Boolean>()
        val listener: (Boolean) -> Unit = { ok -> if (ok) done.complete(true) }
        addConnectionListener(listener)
        val started = connect(context, fallbackDevice) { done.complete(true) }
        if (!started) {
            removeConnectionListener(listener)
            return false
        }
        val ok = kotlinx.coroutines.withTimeoutOrNull(timeoutMs) { done.await() } ?: isConnected
        removeConnectionListener(listener)
        return ok
    }
}
