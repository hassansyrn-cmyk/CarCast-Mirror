package com.carcast.mirror.service

import org.webrtc.AudioTrack
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

object NativeReceiverRenderer {
    @Volatile private var renderer: SurfaceViewRenderer? = null
    @Volatile private var videoTrack: VideoTrack? = null
    @Volatile private var audioTrack: AudioTrack? = null
    @Volatile private var aspectFill: Boolean = false
    @Volatile private var audioMuted: Boolean = false
    private var egl: EglBase? = null

    /** Shared EGL context for both hardware MediaCodec decoding and SurfaceViewRenderer output. */
    @Synchronized fun sharedEglContext(): EglBase.Context {
        if (egl == null) egl = EglBase.create()
        return egl!!.eglBaseContext
    }

    @Synchronized fun attach(next: SurfaceViewRenderer) {
        if (renderer === next) return
        renderer?.let { old ->
            videoTrack?.removeSink(old)
            runCatching { old.release() }
        }
        val context = sharedEglContext()
        next.init(context, null)
        next.setEnableHardwareScaler(true)
        next.setMirror(false)
        next.setScalingType(if (aspectFill) RendererCommon.ScalingType.SCALE_ASPECT_FILL else RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        renderer = next
        videoTrack?.addSink(next)
    }

    @Synchronized fun setTrack(next: VideoTrack) {
        videoTrack?.let { old -> renderer?.let(old::removeSink) }
        videoTrack = next
        renderer?.let(next::addSink)
    }

    @Synchronized fun setAudioTrack(next: AudioTrack) {
        audioTrack = next
        runCatching { next.setEnabled(!audioMuted) }
    }

    @Synchronized fun setAspectFill(fill: Boolean) {
        aspectFill = fill
        renderer?.setScalingType(
            if (fill) RendererCommon.ScalingType.SCALE_ASPECT_FILL
            else RendererCommon.ScalingType.SCALE_ASPECT_FIT
        )
    }

    @Synchronized fun setAudioMuted(muted: Boolean) {
        audioMuted = muted
        runCatching { audioTrack?.setEnabled(!muted) }
    }

    @Synchronized fun clearTrack() {
        videoTrack?.let { old -> renderer?.let(old::removeSink) }
        videoTrack = null
        audioTrack = null
    }

    @Synchronized fun detach(view: SurfaceViewRenderer) {
        videoTrack?.removeSink(view)
        if (renderer === view) {
            renderer = null
        }
        runCatching { view.release() }
    }

    @Synchronized fun releaseAll() {
        clearTrack()
        renderer?.let { runCatching { it.release() } }
        renderer = null
        runCatching { egl?.release() }
        egl = null
        aspectFill = false
        audioMuted = false
    }
}
