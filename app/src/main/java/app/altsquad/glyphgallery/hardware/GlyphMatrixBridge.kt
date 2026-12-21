package app.altsquad.glyphgallery.hardware

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphFrameData
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import app.altsquad.glyphgallery.openglyph.OpenGlyphClient
import app.altsquad.glyphgallery.openglyph.OpenGlyphConstants
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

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
 * Hardware bridge backed entirely by the open-source [OpenGlyphClient] Binder transport.
 * Zero dependency on the proprietary `glyph-matrix-sdk-2.0.aar` — ready for F-Droid Main.
 */
object GlyphMatrixBridge {
    private val client = OpenGlyphClient()

    val isConnected: Boolean
        get() = client.isConnected

    fun addConnectionListener(listener: (Boolean) -> Unit) = client.addConnectionListener(listener)

    fun removeConnectionListener(listener: (Boolean) -> Unit) = client.removeConnectionListener(listener)

    fun isSdkPresent(): Boolean = true

    fun detectDevice(): GlyphDevice? {
        return when (client.detectMatrixLength()) {
            OpenGlyphConstants.MATRIX_LENGTH_PHONE_3 -> GlyphDevice.PHONE_3
            OpenGlyphConstants.MATRIX_LENGTH_PHONE_4A_PRO -> GlyphDevice.PHONE_4A_PRO
            else -> {
                val m = Build.MODEL.orEmpty().uppercase()
                val prod = Build.PRODUCT.orEmpty().uppercase()
                val dev = Build.DEVICE.orEmpty().uppercase()
                val hw = Build.HARDWARE.orEmpty().uppercase()
                val all = "$m $prod $dev $hw"
                when {
                    all.contains("A069P") || all.contains("25111P") || all.contains("FROGGERPRO") || all.contains("4A PRO") ->
                        GlyphDevice.PHONE_4A_PRO
                    all.contains("A024") || all.contains("23112") || all.contains("METROID") || all.contains("PHONE (3)") ->
                        GlyphDevice.PHONE_3
                    else -> null
                }
            }
        }
    }

    fun inspect(context: Context): HardwareStatus {
        val mfg = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        val isNothing = mfg.equals("nothing", ignoreCase = true)
        val detected = detectDevice()
        val svcPresent = client.isServiceAvailable(context)
        val note = when {
            detected != null && isConnected -> "OpenGlyphClient подключён к ${detected.displayName}"
            detected != null && svcPresent -> "OpenGlyphClient готов (сервис найден, ждёт подключения)"
            isNothing -> "Устройство Nothing ($model), но матричный сервис не обнаружен"
            else -> "Обычный Android-устройство — работает экранный симулятор"
        }
        return HardwareStatus(
            manufacturer = mfg,
            model = model,
            sdkInt = Build.VERSION.SDK_INT,
            isNothingDevice = isNothing,
            detectedDevice = detected,
            ketchumSdkPresent = svcPresent,
            isConnected = isConnected,
            note = note
        )
    }

    fun connect(
        context: Context,
        fallbackDevice: GlyphDevice = GlyphDevice.PHONE_4A_PRO,
        onConnected: (() -> Unit)? = null
    ): Boolean {
        val device = detectDevice() ?: fallbackDevice
        val code = if (device == GlyphDevice.PHONE_3) OpenGlyphConstants.MODEL_PHONE_3 else OpenGlyphConstants.MODEL_PHONE_4A_PRO
        if (onConnected != null) {
            val cb = object : (Boolean) -> Unit {
                override fun invoke(ok: Boolean) {
                    if (ok) {
                        client.removeConnectionListener(this)
                        onConnected()
                    }
                }
            }
            client.addConnectionListener(cb)
        }
        return client.connect(context, code)
    }

    suspend fun connectAndWait(
        context: Context,
        fallbackDevice: GlyphDevice = GlyphDevice.PHONE_4A_PRO,
        timeoutMs: Long = 1500L
    ): Boolean {
        if (isConnected) return true
        val done = CompletableDeferred<Boolean>()
        val listener: (Boolean) -> Unit = { ok -> if (ok) done.complete(true) }
        addConnectionListener(listener)
        val started = connect(context, fallbackDevice) { done.complete(true) }
        if (!started) {
            removeConnectionListener(listener)
            return false
        }
        val ok = withTimeoutOrNull(timeoutMs) { done.await() } ?: isConnected
        removeConnectionListener(listener)
        return ok
    }

    fun pushAppFrame(device: GlyphDevice, frame: GlyphFrameData): Boolean {
        val arr = toHardwareArray(device, frame)
        return client.setAppMatrixColors(arr) || client.setMatrixColors(arr)
    }

    fun pushToyFrame(device: GlyphDevice, frame: GlyphFrameData): Boolean {
        val arr = toHardwareArray(device, frame)
        return client.setMatrixColors(arr)
    }

    fun turnOff() {
        client.closeAppMatrix()
    }

    fun disconnect() {
        client.disconnect()
    }

    fun toHardwareArray(device: GlyphDevice, frame: GlyphFrameData): IntArray =
        GlyphMatrixMask.toSquareGrid(device, frame)

    fun openSystemToysManager(context: Context): Boolean {
        val aodIntent = Intent().apply {
            component = ComponentName(OpenGlyphConstants.SERVICE_PACKAGE, OpenGlyphConstants.ACT_AOD_TOY_SELECT)
        }
        val previewIntent = Intent().apply {
            component = ComponentName(OpenGlyphConstants.SERVICE_PACKAGE, OpenGlyphConstants.ACT_TOYS_PREVIEW_OS5)
        }
        val managerOs5Intent = Intent(OpenGlyphConstants.ACTION_TOYS_MANAGER_OS5).apply {
            setPackage(OpenGlyphConstants.SERVICE_PACKAGE)
        }
        val legacyIntent = Intent().apply {
            component = ComponentName(OpenGlyphConstants.SERVICE_PACKAGE, OpenGlyphConstants.ACT_TOYS_MANAGER_LEGACY)
        }
        val isAodOnlyDevice = detectDevice() == GlyphDevice.PHONE_4A_PRO
        val candidates = if (isAodOnlyDevice) {
            listOf(
                aodIntent,
                Intent("com.nothing.settings.GLYPH_INTERFACE"),
                managerOs5Intent,
                previewIntent,
                legacyIntent
            )
        } else {
            listOf(
                managerOs5Intent,
                previewIntent,
                aodIntent,
                Intent(OpenGlyphConstants.ACTION_TOYS_MANAGER_OS5),
                legacyIntent,
                Intent("com.nothing.glyph.TOY_MANAGER"),
                Intent("com.nothing.settings.GLYPH_INTERFACE")
            )
        }
        for (base in candidates) {
            val ok = runCatching {
                val intent = base.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    true
                } else false
            }.getOrDefault(false)
            if (ok) return true
        }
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
}
