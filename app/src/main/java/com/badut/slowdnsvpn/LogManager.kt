package com.badut.slowdnsvpn

import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LogManager {

    private val listeners = mutableListOf<(String) -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    fun addListener(listener: (String) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (String) -> Unit) {
        listeners.remove(listener)
    }

    fun clearListeners() {
        listeners.clear()
    }

    fun log(level: String, message: String) {
        val time = timeFormat.format(Date())
        val line = "[$time] [$level] $message"
        mainHandler.post {
            listeners.forEach { it(line) }
        }
    }

    fun info(msg: String) = log("INFO", msg)
    fun success(msg: String) = log("SUCCESS", msg)
    fun error(msg: String) = log("ERROR", msg)
    fun warn(msg: String) = log("WARN", msg)
}
