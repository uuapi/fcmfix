package com.uuapi.fcmfix.ui.data

import java.util.concurrent.TimeUnit

/**
 * Runs shell commands as root. The module already requires LSPosed (and therefore a rooted
 * device), so su is expected; when it is missing every call fails closed and the hosts feature
 * stays off.
 */
object RootShell {
    private const val TIMEOUT_SECONDS = 20L

    data class Result(val ok: Boolean, val output: String)

    fun run(script: String): Result {
        return try {
            val process = ProcessBuilder("su", "-c", script)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroy()
                return Result(false, "su 超时")
            }
            Result(process.exitValue() == 0, output.trim())
        } catch (e: Throwable) {
            Result(false, e.message ?: e.toString())
        }
    }

    fun available(): Boolean = run("id").output.contains("uid=0")

    /**
     * Restarts system_server so a freshly installed module build is loaded without a full reboot.
     * The framework, zygote and every app restart; the device is back in about half a minute.
     */
    fun restartSystemServer(): Result = run("kill -9 $(pidof system_server)")
}
