package com.signage.player.core.config

import android.util.Log
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidAppLogger @Inject constructor() : AppLogger {

    private val errorSinkRef = AtomicReference<DiagnosticErrorSink?>(null)

    fun attachDiagnosticSink(sink: DiagnosticErrorSink) {
        errorSinkRef.set(sink)
    }

    override fun d(tag: String, message: String) {
        Log.d(tag, message)
    }

    override fun i(tag: String, message: String) {
        Log.i(tag, message)
    }

    override fun w(tag: String, code: String, message: String, throwable: Throwable?) {
        if (throwable != null) {
            Log.w(tag, "[$code] $message", throwable)
        } else {
            Log.w(tag, "[$code] $message")
        }
    }

    override fun e(tag: String, code: String, message: String, throwable: Throwable?) {
        if (throwable != null) {
            Log.e(tag, "[$code] $message", throwable)
        } else {
            Log.e(tag, "[$code] $message")
        }
        errorSinkRef.get()?.record(code, message.take(480))
    }
}

