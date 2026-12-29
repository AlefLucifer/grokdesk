package com.aras.client.root

import android.content.Context
import com.aras.client.AppConfig
import com.aras.client.util.LogUtil
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Minimal root command runner backed by the `su` binary.
 *
 * Scripts are written to the app's private root runtime dir and executed with
 * `su -c sh <file>` so shell quoting stays simple. stderr is merged into stdout to
 * avoid pipe-buffer deadlocks.
 */
object RootShell {

    data class Result(val code: Int, val output: String) {
        val success: Boolean get() = code == 0
    }

    /** Write [script] to `<filesDir>/root/<name>` and run it as root. */
    fun runScript(context: Context, name: String, script: String): Result {
        val dir = File(context.filesDir, AppConfig.ROOT_RUNTIME_DIR).apply { mkdirs() }
        val file = File(dir, name).apply {
            writeText(script)
            setExecutable(true, false)
        }
        val safePath = file.absolutePath.replace("'", "'\\''")
        return exec("sh '$safePath'")
    }

    private fun exec(command: String, timeoutSeconds: Long = 30): Result {
        var running: Process? = null
        return try {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            running = process
            val output = AtomicReference("")
            // Drain stdout/stderr while waitFor runs. Reading to EOF before the
            // timeout wait can deadlock forever when su or a child keeps the pipe open.
            val reader = Thread({
                val text = process.inputStream.bufferedReader().use { it.readText() }
                output.set(text)
            }, "darli-root-output").apply { isDaemon = true }
            reader.start()
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroy()
                if (!process.waitFor(1, TimeUnit.SECONDS)) process.destroyForcibly()
                reader.join(1_000)
                LogUtil.e(AppConfig.TAG, "RootShell: timed out: $command")
                return Result(-1, output.get())
            }
            reader.join(1_000)
            val result = Result(process.exitValue(), output.get())
            if (!result.success) {
                LogUtil.w(AppConfig.TAG, "RootShell: '$command' exited ${result.code}: ${result.output.trim()}")
            }
            result
        } catch (e: InterruptedException) {
            running?.destroyForcibly()
            Thread.currentThread().interrupt()
            LogUtil.e(AppConfig.TAG, "RootShell: interrupted while running '$command'", e)
            Result(-1, e.message ?: e.javaClass.simpleName)
        } catch (e: Exception) {
            running?.destroyForcibly()
            LogUtil.e(AppConfig.TAG, "RootShell: failed to run '$command'", e)
            Result(-1, e.message ?: e.javaClass.simpleName)
        }
    }
}
