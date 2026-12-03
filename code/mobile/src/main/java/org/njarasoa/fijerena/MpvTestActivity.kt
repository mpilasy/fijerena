package org.njarasoa.fijerena

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import dev.jdtech.mpv.MPVLib
import org.njarasoa.fijerena.core.player.network.StreamConnection
import java.util.Locale

/**
 * Proof of concept: plays the last film URL with libmpv and shows its live download speed.
 * Not a feature. It answers one question: does mpv read this stream fast on mobile data?
 */
class MpvTestActivity : Activity() {
    private var mpv: MPVLib? = null
    private lateinit var info: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val ticker =
        object : Runnable {
            override fun run() {
                val m = mpv
                if (m != null) {
                    val speed = (m.getPropertyDouble("cache-speed") ?: 0.0) * 8 / 1_000_000
                    val cached = m.getPropertyDouble("demuxer-cache-duration") ?: 0.0
                    val pos = m.getPropertyDouble("time-pos") ?: 0.0
                    val paused = m.getPropertyBoolean("paused-for-cache") ?: false
                    info.text =
                        String.format(
                            Locale.US,
                            "mpv\nspeed %.1f Mbps\nbuffer %.0f s\nposition %.0f s\n%s",
                            speed,
                            cached,
                            pos,
                            if (paused) "BUFFERING" else "playing",
                        )
                }
                handler.postDelayed(this, 1000)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = StreamConnection.lastFilmUrl
        val root = FrameLayout(this)
        val surface = SurfaceView(this)
        root.addView(surface, ViewGroup.LayoutParams(-1, -1))
        info =
            TextView(this).apply {
                setTextColor(getColor(android.R.color.white))
                setBackgroundColor(getColor(android.R.color.black))
                textSize = 18f
                setPadding(24, 16, 24, 16)
                text = if (url == null) "Play a film in the app first, then open this again." else "starting…"
            }
        root.addView(info, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        setContentView(root)
        if (url == null) return
        val m = MPVLib.create(applicationContext)
        if (m == null) {
            info.text = "libmpv did not start"
            return
        }
        mpv = m
        m.setOptionString("vo", "gpu")
        m.setOptionString("gpu-context", "android")
        m.setOptionString("hwdec", "mediacodec-copy")
        m.setOptionString("cache", "yes")
        m.setOptionString("demuxer-max-bytes", "64MiB")
        m.init()
        m.observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        surface.holder.addCallback(
            object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    m.attachSurface(holder.surface)
                    m.setOptionString("force-window", "yes")
                    m.command(arrayOf("loadfile", url))
                }

                override fun surfaceChanged(
                    holder: SurfaceHolder,
                    format: Int,
                    width: Int,
                    height: Int,
                ) = Unit

                override fun surfaceDestroyed(holder: SurfaceHolder) {
                    m.detachSurface()
                }
            },
        )
        handler.post(ticker)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        mpv?.destroy()
        mpv = null
        super.onDestroy()
    }
}
