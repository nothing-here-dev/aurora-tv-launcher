package com.aurora.launcher

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.view.View
import android.widget.ImageView
import android.widget.VideoView

object WallpaperManagerHelper {
    private const val PREFS = "aurora_wallpaper_prefs"
    private const val KEY_MODE = "wallpaper_mode"
    private const val KEY_URI = "wallpaper_uri"

    fun saveStaticWallpaper(context: Context, uri: Uri) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODE, "static")
            .putString(KEY_URI, uri.toString())
            .apply()
    }

    fun saveLiveWallpaper(context: Context, uri: Uri) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODE, "live")
            .putString(KEY_URI, uri.toString())
            .apply()
    }

    fun applySavedWallpaper(context: Context, imageView: ImageView, videoView: VideoView) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val mode = prefs.getString(KEY_MODE, null) ?: return
        val uriString = prefs.getString(KEY_URI, null) ?: return
        val uri = Uri.parse(uriString)

        if (mode == "live") {
            imageView.visibility = View.GONE
            videoView.visibility = View.VISIBLE
            videoView.setVideoURI(uri)
            videoView.setOnPreparedListener { mp ->
                mp.isLooping = true
                mp.setVolume(0f, 0f)
                mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
                videoView.start()
            }
            videoView.setOnErrorListener { _, _, _ ->
                videoView.visibility = View.GONE
                imageView.visibility = View.VISIBLE
                true
            }
        } else {
            videoView.stopPlayback()
            videoView.visibility = View.GONE
            imageView.visibility = View.VISIBLE
            imageView.setImageURI(uri)
        }
    }
}
