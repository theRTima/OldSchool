package com.oldschool.player

import android.app.Application
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class OldSchoolApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RemoteCovers.attach(applicationContext)
        MpdCovers.attach(applicationContext)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                File(filesDir, "last_crash.txt").writeText("${System.currentTimeMillis()}\n$sw")
            } catch (e: Exception) {
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
