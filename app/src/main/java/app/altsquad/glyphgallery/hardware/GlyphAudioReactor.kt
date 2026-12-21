package app.altsquad.glyphgallery.hardware

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow

enum class AudioCaptureMode(val label: String) {
    IDLE("Остановлен"),
    LIVE_FFT("LIVE FFT"),
    NO_PERMISSION("Нет разрешения RECORD_AUDIO"),
    UNAVAILABLE("Демо-режим (сессия 0 заблокирована)")
}

/**
 * Captures real multi-band FFT spectrum and PCM waveform from Android Visualizer(0)
 * when RECORD_AUDIO is granted. Drives actual shape deformation in BeatTab.
 */
object GlyphAudioReactor {
    const val BAND_COUNT = 16
    const val WAVEFORM_COUNT = 32

    private var visualizer: Visualizer? = null

    private val _energy = MutableStateFlow(0f)
    val energy: StateFlow<Float> = _energy

    private val _bass = MutableStateFlow(0f)
    val bass: StateFlow<Float> = _bass

    private val _bands = MutableStateFlow(FloatArray(BAND_COUNT))
    val bands: StateFlow<FloatArray> = _bands

    private val _waveform = MutableStateFlow(FloatArray(WAVEFORM_COUNT))
    val waveform: StateFlow<FloatArray> = _waveform

    private val _mode = MutableStateFlow(AudioCaptureMode.IDLE)
    val mode: StateFlow<AudioCaptureMode> = _mode

    private val smoothBands = FloatArray(BAND_COUNT)
    private val bandPeaks = FloatArray(BAND_COUNT) { 18f }
    private var smoothEnergy = 0f
    private var smoothBass = 0f

    @Volatile
    var isRunning: Boolean = false
        private set

    fun hasAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun start(context: Context? = null): Boolean {
        if (context != null && !hasAudioPermission(context)) {
            _mode.value = AudioCaptureMode.NO_PERMISSION
            isRunning = false
            return false
        }
        if (isRunning && visualizer != null) return true
        stop()
        return runCatching {
            val maxCap = Visualizer.getCaptureSizeRange().getOrNull(1)?.coerceAtMost(512) ?: 256
            val viz = Visualizer(0).apply {
                captureSize = maxCap
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, raw: ByteArray?, samplingRate: Int) {
                        if (raw == null || raw.isEmpty()) return
                        val out = FloatArray(WAVEFORM_COUNT)
                        val step = (raw.size.toFloat() / WAVEFORM_COUNT.toFloat()).coerceAtLeast(1f)
                        for (i in 0 until WAVEFORM_COUNT) {
                            val idx = (i * step).toInt().coerceIn(0, raw.lastIndex)
                            // unsigned byte 0..255 centered at 128 -> -1..1
                            val sample = ((raw[idx].toInt() and 0xFF) - 128) / 128f
                            out[i] = sample.coerceIn(-1f, 1f)
                        }
                        _waveform.value = out
                    }

                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                        if (fft == null || fft.size < 8) return
                        val numBins = fft.size / 2
                        val mags = FloatArray(numBins)
                        var maxMag = 0f
                        for (i in 1 until numBins) {
                            val re = fft[2 * i].toDouble()
                            val im = fft[2 * i + 1].toDouble()
                            val m = hypot(re, im).toFloat()
                            mags[i] = m
                            if (m > maxMag) maxMag = m
                        }

                        // Logarithmic grouping into BAND_COUNT perceptual frequency bands
                        val newBands = FloatArray(BAND_COUNT)
                        val minBin = 1.0
                        val maxBin = (numBins - 1).coerceAtLeast(2).toDouble()
                        val logRatio = ln(maxBin / minBin)
                        for (b in 0 until BAND_COUNT) {
                            val lo = (minBin * Math.E.pow(logRatio * b / BAND_COUNT)).toInt().coerceIn(1, numBins - 1)
                            val hi = (minBin * Math.E.pow(logRatio * (b + 1) / BAND_COUNT)).toInt().coerceIn(lo, numBins - 1)
                            var sum = 0f
                            var cnt = 0
                            for (k in lo..hi) {
                                sum += mags[k]
                                cnt++
                            }
                            val avg = if (cnt > 0) sum / cnt else 0f
                            // Adaptive per-band auto-gain + perceptual tilt so bass does not skew left
                            val weight = 1f + (b.toFloat() / BAND_COUNT) * 2.2f
                            val weighted = avg * weight
                            val peak = (bandPeaks[b] * 0.992f).coerceAtLeast(14f)
                            bandPeaks[b] = if (weighted > peak) weighted else peak
                            val rawNorm = (weighted / bandPeaks[b]).coerceIn(0f, 1f)
                            // Fast attack, smooth decay
                            val prev = smoothBands[b]
                            smoothBands[b] = if (rawNorm > prev) prev * 0.25f + rawNorm * 0.75f else prev * 0.72f + rawNorm * 0.28f
                            newBands[b] = smoothBands[b]
                        }

                        val bassRaw = (newBands[0] + newBands[1] + newBands[2]) / 3f
                        smoothBass = if (bassRaw > smoothBass) smoothBass * 0.2f + bassRaw * 0.8f else smoothBass * 0.76f + bassRaw * 0.24f

                        var energySum = 0f
                        for (x in newBands) energySum += x
                        val energyRaw = (energySum / BAND_COUNT).coerceIn(0f, 1f)
                        smoothEnergy = if (energyRaw > smoothEnergy) smoothEnergy * 0.25f + energyRaw * 0.75f else smoothEnergy * 0.78f + energyRaw * 0.22f

                        _bands.value = newBands
                        _bass.value = smoothBass
                        _energy.value = smoothEnergy
                    }
                }, Visualizer.getMaxCaptureRate() / 2, true, true)
                enabled = true
            }
            visualizer = viz
            isRunning = true
            _mode.value = AudioCaptureMode.LIVE_FFT
            true
        }.getOrElse {
            isRunning = false
            _mode.value = AudioCaptureMode.UNAVAILABLE
            _energy.value = 0f
            _bass.value = 0f
            _bands.value = FloatArray(BAND_COUNT)
            _waveform.value = FloatArray(WAVEFORM_COUNT)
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
        _mode.value = AudioCaptureMode.IDLE
        _energy.value = 0f
        _bass.value = 0f
        smoothBands.fill(0f)
        bandPeaks.fill(18f)
        smoothEnergy = 0f
        smoothBass = 0f
        _bands.value = FloatArray(BAND_COUNT)
        _waveform.value = FloatArray(WAVEFORM_COUNT)
    }
}
