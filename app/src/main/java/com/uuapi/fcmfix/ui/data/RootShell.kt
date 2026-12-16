package com.uuapi.fcmfix.ui.data

import java.util.concurrent.TimeUnit
import com.uuapi.fcmfix.util.L10n

/**
 * Runs shell commands as root. The module already requires LSPosed (and therefore a rooted
 * device), so su is expected; when it is missing every call fails closed and the hosts feature
 * stays off.
 */
object RootShell {
    private const val TIMEOUT_SECONDS = 20L

    data class Result(val ok: Boolean, val output: String)

    /**
     * Reads stdout on its own thread and only then waits with a timeout. Reading the stream
     * inline (readText) blocks until EOF, which made the timeout useless: a su that sat on an
     * authorisation dialog or on a hung command kept the caller waiting forever.
     */
    fun run(script: String): Result {
        return try {
            val process = ProcessBuilder("su", "-c", script)
                .redirectErrorStream(true)
                .start()
            val output = StringBuilder()
            val reader = Thread({
                try {
                    process.inputStream.bufferedReader().use { output.append(it.readText()) }
                } catch (_: Throwable) {
                }
            }, "FCMFix-su-reader").apply {
                isDaemon = true
                start()
            }
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                reader.join(1000)
                return Result(false, L10n.f("su 超时（%s 秒未返回）", TIMEOUT_SECONDS))
            }
            reader.join(2000)
            Result(process.exitValue() == 0, output.toString().trim())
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
