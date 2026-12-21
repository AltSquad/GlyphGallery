package app.altsquad.glyphgallery.hardware

import android.media.audiofx.Visualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.hypot

/**
 * Captures real system audio mix energy via Android Visualizer(0) when RECORD_AUDIO is granted.
 * Reports 0f when music is silent or session 0 is blocked by OEM policy.
 */
object GlyphAudioReactor {
    private var visualizer: Visualizer? = null
    private val _energy = MutableStateFlow(0f)
    val energy: StateFlow<Float> = _energy

    @Volatile
    var isRunning: Boolean = false
        private set

    fun start(): Boolean {
        if (isRunning) return true
        return runCatching {
            val viz = Visualizer(0).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(256)
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) = Unit
                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                        if (fft == null || fft.size < 4) return
                        var sum = 0.0
                        val bins = (fft.size / 2).coerceAtMost(32)
                        for (i in 1 until bins) {
                            val re = fft[2 * i].toDouble()
                            val im = fft[2 * i + 1].toDouble()
                            sum += hypot(re, im)
                        }
                        val norm = (sum / (bins * 28.0)).toFloat().coerceIn(0f, 1f)
                        _energy.value = norm
                    }
                }, Visualizer.getMaxCaptureRate() / 2, false, true)
                enabled = true
            }
            visualizer = viz
            isRunning = true
            true
        }.getOrElse {
            isRunning = false
            _energy.value = 0f
            false
        }
    }

    fun stop() {
        runCatching {
            visualizer?.enabled = false
            visualizer?.release()
        }
        visualizer = null
        isRunning = false
        _energy.value = 0f
    }
}
