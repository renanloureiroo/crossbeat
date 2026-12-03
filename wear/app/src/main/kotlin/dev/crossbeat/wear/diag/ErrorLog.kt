package dev.crossbeat.wear.diag

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * Local error log for diagnosing problems on the real watch without adb (no server, no
 * telemetry: the file never leaves the watch; the Diagnóstico screen shows it).
 *
 * - [coroutineHandler] goes into every long-lived scope so an unexpected failure in a background
 *   task is recorded instead of killing the process.
 * - [install] records uncaught exceptions before the platform handler ends the process.
 */
object ErrorLog {
    private const val TAG = "Crossbeat"
    private const val FILE = "error-log.txt"
    private const val MAX_BYTES = 24_000

    @Volatile private var file: File? = null

    val coroutineHandler = CoroutineExceptionHandler { context, throwable ->
        record("coroutine ${context[kotlinx.coroutines.CoroutineName]?.name ?: ""}".trim(), throwable)
    }

    fun install(context: Context) {
        file = File(context.applicationContext.filesDir, FILE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            record("crash on thread ${thread.name}", throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun record(where: String, throwable: Throwable) {
        Log.e(TAG, "error in $where", throwable)
        val f = file ?: return
        runCatching {
            val trace = StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }.toString()
            val stamp = SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(Date())
            val entry = "[$stamp] $where (${Build.MODEL}, API ${Build.VERSION.SDK_INT})\n$trace\n"
            val old = if (f.exists()) f.readText() else ""
            f.writeText((entry + old).take(MAX_BYTES))
        }
    }

    fun read(): String = runCatching { file?.takeIf { it.exists() }?.readText() }.getOrNull().orEmpty()

    fun clear() {
        runCatching { file?.delete() }
    }
}
