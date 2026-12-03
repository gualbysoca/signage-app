package com.signage.player.core.config

/**
 * Agnostic logging + operational telemetry error sink contract.
 */
interface AppLogger {
    fun d(tag: String, message: String)
    fun i(tag: String, message: String)
    fun w(tag: String, code: String, message: String, throwable: Throwable? = null)
    fun e(tag: String, code: String, message: String, throwable: Throwable? = null)
}

fun interface DiagnosticErrorSink {
    fun record(code: String, message: String)
}

