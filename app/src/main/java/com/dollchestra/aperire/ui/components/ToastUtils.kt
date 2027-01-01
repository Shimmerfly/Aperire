package com.dollchestra.aperire.ui.components

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.annotation.StringRes

private val mainToastHandler = Handler(Looper.getMainLooper())

internal fun Context.showToast(
    message: CharSequence,
    duration: Int = Toast.LENGTH_SHORT,
) {
    if (Looper.myLooper() == Looper.getMainLooper()) {
        Toast.makeText(this, message, duration).show()
    } else {
        val appContext = applicationContext
        mainToastHandler.post {
            Toast.makeText(appContext, message, duration).show()
        }
    }
}

internal fun Context.showToast(
    @StringRes messageRes: Int,
    duration: Int = Toast.LENGTH_SHORT,
) {
    showToast(getString(messageRes), duration)
}

internal fun Context.showToast(
    @StringRes messageRes: Int,
    vararg formatArgs: Any,
    duration: Int = Toast.LENGTH_SHORT,
) {
    showToast(getString(messageRes, *formatArgs), duration)
}
