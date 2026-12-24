package ai.arena.darli

import android.app.Application
import android.content.Intent
import android.os.Process

/** Global crash handler — shows the stack on a separate-process screen instead of dying silently. */
class DarliApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            val sw = java.io.StringWriter()
            e.printStackTrace(java.io.PrintWriter(sw))
            val trace = "thread=${t.name}\n$sw\n\n${android.os.Build.FINGERPRINT}\nDarli Ai 0.1.1"
            try { java.io.File(filesDir, "last_crash.txt").writeText(trace) } catch (_: Throwable) {}
            try {
                val i = Intent(this, CrashActivity::class.java)
                i.putExtra("trace", trace)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                startActivity(i)
                Process.killProcess(Process.myPid())
            } catch (_: Throwable) {
                prev?.uncaughtException(t, e)
            }
        }
    }
}
