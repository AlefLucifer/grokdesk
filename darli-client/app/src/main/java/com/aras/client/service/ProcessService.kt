package com.aras.client.service

import android.content.Context
import com.aras.client.AppConfig
import com.aras.client.util.LogUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class ProcessService {
    private var process: Process? = null

    /** Runs one process and keeps its waiter tied to that exact process instance. */
    @Synchronized
    fun runProcess(context: Context, cmd: MutableList<String>) {
        LogUtil.i(AppConfig.TAG, cmd.toString())
        stopProcess()

        val started = try {
            ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .directory(context.filesDir)
                .start()
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, e.toString(), e)
            return
        }
        process = started
        LogUtil.i(AppConfig.TAG, started.toString())

        CoroutineScope(Dispatchers.IO).launch {
            started.waitFor()
            synchronized(this@ProcessService) {
                // A newer process must not be cleared by this process's waiter.
                if (process === started) process = null
            }
            LogUtil.i(AppConfig.TAG, "runProcess exited")
        }
    }

    /** Stops only the process owned by this instance, never a replacement process. */
    @Synchronized
    fun stopProcess() {
        val current = process ?: return
        process = null
        try {
            LogUtil.i(AppConfig.TAG, "runProcess destroy")
            current.destroy()
            if (!current.waitFor(500, TimeUnit.MILLISECONDS)) {
                current.destroyForcibly()
            }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to destroy process", e)
        }
    }
}
