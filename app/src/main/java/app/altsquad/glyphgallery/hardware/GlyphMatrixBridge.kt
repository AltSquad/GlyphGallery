package app.altsquad.glyphgallery.hardware

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphFrameData
import app.altsquad.glyphgallery.model.GlyphMatrixMask

data class HardwareStatus(
    val manufacturer: String,
    val model: String,
    val sdkInt: Int,
    val isNothingDevice: Boolean,
    val detectedDevice: GlyphDevice?,
    val ketchumSdkPresent: Boolean,
    val note: String
)

/**
 * Zero-blob hardware bridge.
 * Compiles cleanly without Nothing's proprietary AAR. If `glyph-matrix-sdk-2.0.aar`
 * is dropped into `app/libs/`, reflection binds `com.nothing.ketchum.GlyphMatrixManager`.
 */
object GlyphMatrixBridge {

    private const val MANAGER_CLASS = "com.nothing.ketchum.GlyphMatrixManager"
    private const val TOYS_PKG = "com.nothing.thirdparty"
    private const val TOYS_ACT = "com.nothing.thirdparty.matrix.toys.manager.ToysManagerActivity"

    fun inspect(context: Context): HardwareStatus {
        val mfr = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        val isNothing = mfr.equals("Nothing", ignoreCase = true)
        val sdkPresent = runCatching {
            Class.forName(MANAGER_CLASS)
            true
        }.getOrDefault(false)

        val detected = when {
            model.equals("A069P", ignoreCase = true) -> GlyphDevice.PHONE_4A_PRO
            isNothing && Build.VERSION.SDK_INT >= 35 -> GlyphDevice.PHONE_3
            else -> null
        }

        val note = when {
            !sdkPresent && !isNothing ->
                "Работает встроенный симулятор. Для вывода на железо нужен Nothing Phone (3) / (4a) Pro и опциональный AAR в app/libs/."
            !sdkPresent && isNothing ->
                "Устройство Nothing обнаружено. Добавьте glyph-matrix-sdk-2.0.aar в app/libs/ для прямого вывода на матрицу."
            sdkPresent && !isNothing ->
                "SDK подключён, но текущее устройство не Nothing — используется симулятор."
            else ->
                "Готово к прямому выводу через GlyphMatrixManager."
        }

        return HardwareStatus(
            manufacturer = mfr.ifBlank { "Неизвестно" },
            model = model.ifBlank { "Неизвестно" },
            sdkInt = Build.VERSION.SDK_INT,
            isNothingDevice = isNothing,
            detectedDevice = detected,
            ketchumSdkPresent = sdkPresent,
            note = note
        )
    }

    /** Opens Nothing OS system Glyph Toys manager when available. */
    fun openSystemToysManager(context: Context): Boolean {
        return runCatching {
            val intent = Intent().apply {
                component = ComponentName(TOYS_PKG, TOYS_ACT)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Converts compact 489/137-LED frame into flat square array (`25*25` or `13*13`)
     * ready for `GlyphMatrixManager.setAppMatrixFrame(int[])`.
     */
    fun toHardwareArray(device: GlyphDevice, frame: GlyphFrameData): IntArray =
        GlyphMatrixMask.toSquareGrid(device, frame)
}
