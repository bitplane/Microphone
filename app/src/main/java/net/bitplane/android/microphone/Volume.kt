package net.bitplane.android.microphone

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Volume of the microphone. Android has no input volume for apps to use, so this is a gain
 * that the audio loop applies to the samples itself.
 */
object MicGain {
    const val MIN_DB = -20
    const val MAX_DB = 40
    const val STEP_DB = 2
    private const val PREF_KEY = "inputGainDb"

    private val _db = MutableStateFlow(0)
    private var loaded = false

    val db: StateFlow<Int> = _db.asStateFlow()

    /** The gain as a sample multiplier. */
    val factor: Float get() = 10f.pow(_db.value / 20f)

    fun load(context: Context) {
        if (loaded) return
        _db.value = AudioDevices.prefs(context).getInt(PREF_KEY, 0).coerceIn(MIN_DB, MAX_DB)
        loaded = true
    }

    fun set(context: Context, db: Int) {
        if (db == _db.value) return
        _db.value = db
        AudioDevices.prefs(context).edit { putInt(PREF_KEY, db) }
    }

    /**
     * Scales the first [count] samples, sliding from one factor to another so that a change
     * doesn't click. Peaks that don't fit are clipped.
     */
    fun apply(samples: ShortArray, count: Int, from: Float, to: Float) {
        if (from == 1f && to == 1f) return
        val step = (to - from) / count
        for (i in 0 until count) {
            samples[i] = (samples[i] * (from + step * (i + 1))).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
    }
}

/** The phone's own media volume, which is what the microphone plays at. */
data class MediaVolume(val level: Int, val min: Int, val max: Int, val adjustable: Boolean) {

    companion object {
        /** Sent by Android on every volume change, but missing from the SDK's constants. */
        const val ACTION_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        const val STREAM = AudioManager.STREAM_MUSIC

        fun read(audioManager: AudioManager): MediaVolume {
            val min = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                audioManager.getStreamMinVolume(STREAM)
            } else {
                0
            }
            return MediaVolume(
                level = audioManager.getStreamVolume(STREAM),
                min = min,
                max = audioManager.getStreamMaxVolume(STREAM),
                adjustable = !audioManager.isVolumeFixed,
            )
        }

        fun set(audioManager: AudioManager, level: Int) {
            try {
                audioManager.setStreamVolume(STREAM, level, 0)
            } catch (e: SecurityException) {
                // Do Not Disturb can forbid volume changes.
                Log.w("Microphone", "Not allowed to change the volume", e)
            }
        }
    }
}
