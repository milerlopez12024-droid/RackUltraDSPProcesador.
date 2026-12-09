package com.proaudio.rackultra.audio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.proaudio.rackultra.dsp.DspAudioProcessor
import com.proaudio.rackultra.dsp.Float32DspChain

data class TrackItem(
    val uri: Uri,
    val title: String
)

/**
 * Reproductor Local Media3 / ExoPlayer con AudioProcessor Float32 inyectado
 * directamente en el AudioSink (cero duplicación de audio).
 */
@OptIn(UnstableApi::class)
class LocalPlayerManager(
    private val context: Context,
    dspChain: Float32DspChain,
    private val onStateChanged: (isPlaying: Boolean, currentTitle: String, currentIndex: Int, durationMs: Long) -> Unit
) {

    private val dspProcessor = DspAudioProcessor(dspChain)
    private val playlist = mutableListOf<TrackItem>()

    val player: ExoPlayer by lazy {
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false) // MediaTek Helio G99 safe PCM-16 output after Float32 DSP
                    .setAudioProcessors(arrayOf(dspProcessor))
                    .build()
            }
        }

        ExoPlayer.Builder(context, renderersFactory)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        notifyState()
                    }

                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        notifyState()
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        notifyState()
                    }
                })
            }
    }

    fun setPlaylist(uris: List<Uri>) {
        if (uris.isEmpty()) return
        playlist.clear()
        uris.forEach { uri ->
            playlist.add(TrackItem(uri, resolveName(uri)))
        }
        val mediaItems = playlist.map { MediaItem.fromUri(it.uri) }
        player.setMediaItems(mediaItems)
        player.prepare()
        player.play()
        notifyState()
    }

    fun getTracks(): List<TrackItem> = playlist.toList()

    fun playTrackAt(index: Int) {
        if (index in playlist.indices) {
            player.seekTo(index, 0L)
            player.play()
            notifyState()
        }
    }

    fun play() {
        player.play()
        notifyState()
    }

    fun pause() {
        player.pause()
        notifyState()
    }

    fun stop() {
        player.stop()
        player.seekTo(0L)
        notifyState()
    }

    fun next() {
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
        }
    }

    fun previous() {
        if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
        }
    }

    fun seekTo(positionMs: Long) {
        player.seekTo(positionMs)
    }

    fun getCurrentPositionMs(): Long = player.currentPosition.coerceAtLeast(0L)

    fun getDurationMs(): Long = player.duration.coerceAtLeast(0L)

    fun release() {
        player.release()
    }

    private fun notifyState() {
        val idx = player.currentMediaItemIndex
        val title = playlist.getOrNull(idx)?.title ?: "Sin pista cargada"
        onStateChanged(player.isPlaying, title, idx, player.duration.coerceAtLeast(0L))
    }

    private fun resolveName(uri: Uri): String {
        var name: String? = null
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = c.getString(idx)
                }
            }
        }
        return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Pista de audio"
    }
}
