package com.wakeup.pro

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.io.File
import kotlin.math.max
import kotlin.math.min

const val RINGTONE_DEVICE_DEFAULT = "DEVICE_DEFAULT"
const val RINGTONE_DEVICE_PICKED = "DEVICE_PICKED"
const val RINGTONE_APP = "APP"
const val RINGTONE_RECORDED = "RECORDED"

class AlarmAudioPlayer(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var segmentLoopRunnable: Runnable? = null

    fun play(config: AlarmConfig) {
        stop()
        val player = createPlayer(config) ?: return
        mediaPlayer = player

        if (config.ringtoneSource == RINGTONE_RECORDED && config.customClipDurationMs > 0L) {
            val startMs = config.customClipStartMs.coerceAtLeast(0L).toInt()
            val endMs = min(player.duration, (config.customClipStartMs + config.customClipDurationMs).toInt())
            player.isLooping = false
            if (startMs > 0) player.seekTo(startMs)
            player.start()
            startSegmentLoop(player, startMs, max(startMs + 250, endMs))
        } else {
            player.isLooping = true
            player.start()
        }
    }

    fun stop() {
        segmentLoopRunnable?.let { handler.removeCallbacks(it) }
        segmentLoopRunnable = null
        mediaPlayer?.stop()
        mediaPlayer?.release()
        mediaPlayer = null
    }

    private fun createPlayer(config: AlarmConfig): MediaPlayer? =
        when (config.ringtoneSource) {
            RINGTONE_APP -> MediaPlayer.create(context, appRingtoneRes(config.appRingtone))
            RINGTONE_RECORDED -> {
                val recordedUri = recordedClipUri(config.ringtoneUri)
                mediaPlayerFromUri(recordedUri) ?: MediaPlayer.create(context, R.raw.wake_gradual_rise)
            }
            else -> {
                val uri = config.ringtoneUri
                    .takeIf { config.ringtoneSource == RINGTONE_DEVICE_PICKED && it.isNotBlank() }
                    ?.let { Uri.parse(it) }
                    ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
                    ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
                mediaPlayerFromUri(uri) ?: MediaPlayer.create(context, R.raw.wake_gradual_rise)
            }
        }

    private fun mediaPlayerFromUri(uri: Uri?): MediaPlayer? {
        if (uri == null) return null
        return runCatching {
            MediaPlayer().apply {
                setAudioAttributes(alarmAudioAttributes())
                setDataSource(context, uri)
                prepare()
            }
        }.getOrNull()
    }

    private fun startSegmentLoop(player: MediaPlayer, startMs: Int, endMs: Int) {
        val loopRunnable = object : Runnable {
            override fun run() {
                val activePlayer = mediaPlayer ?: return
                val currentPosition = runCatching { activePlayer.currentPosition }.getOrDefault(startMs)
                if (currentPosition >= endMs - 80) {
                    runCatching {
                        activePlayer.seekTo(startMs)
                        if (!activePlayer.isPlaying) activePlayer.start()
                    }
                }
                handler.postDelayed(this, 120)
            }
        }
        segmentLoopRunnable = loopRunnable
        handler.postDelayed(loopRunnable, 120)
    }
}

fun alarmAudioAttributes(): AudioAttributes =
    AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

fun appRingtoneRes(id: String): Int = when (id) {
    "wake_morning_chime" -> R.raw.wake_morning_chime
    "wake_bright_pulse" -> R.raw.wake_bright_pulse
    "wake_gentle_ascend" -> R.raw.wake_gentle_ascend
    "wake_focus_bells" -> R.raw.wake_focus_bells
    else -> R.raw.wake_gradual_rise
}

fun recordedClipUri(path: String): Uri? =
    when {
        path.isBlank() -> null
        path.startsWith("content://") || path.startsWith("file://") -> Uri.parse(path)
        else -> Uri.fromFile(File(path))
    }

fun recordedClipDurationMs(context: Context, path: String): Long {
    val uri = recordedClipUri(path) ?: return 0L
    return runCatching {
        MediaMetadataRetriever().useRetriever { retriever ->
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        }
    }.getOrDefault(0L)
}

private inline fun <T> MediaMetadataRetriever.useRetriever(block: (MediaMetadataRetriever) -> T): T =
    try {
        block(this)
    } finally {
        release()
    }
