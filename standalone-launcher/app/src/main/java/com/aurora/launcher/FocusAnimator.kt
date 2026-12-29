package com.aurora.launcher

import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.TextView

fun View.applyTvOSFocus(hasFocus: Boolean, scaleAmount: Float = 1.12f) {
    val scale = if (hasFocus) scaleAmount else 1.0f
    val elevation = if (hasFocus) 28f else 4f
    val alpha = if (hasFocus) 1.0f else 0.86f

    animate()
        .scaleX(scale)
        .scaleY(scale)
        .translationZ(elevation)
        .alpha(alpha)
        .setDuration(260)
        .setInterpolator(OvershootInterpolator(1.1f))
        .start()
}

fun TextView.smoothTitleChange(newTitle: String) {
    if (text.toString() == newTitle) return
    animate()
        .alpha(0f)
        .translationY(10f)
        .setDuration(110)
        .withEndAction {
            text = newTitle
            translationY = -10f
            animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180)
                .start()
        }
        .start()
}
