package dev.crossbeat.probe.log

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Append-only JSONL event log (contracts/event-log.md).
 *
 * One file per session at files/sessions/<sessionId>.jsonl, or files/sessions/idle.jsonl
 * outside a session. Every line is flushed and fsync'd, and mirrored to logcat.
 */
object EventLog {
    const val TAG = "CrossbeatProbe"
    const val FORMAT_VERSION = 1
    const val IDLE_NAME = "idle"
    private const val RECENT_LIMIT = 30

    private lateinit var dir: File
    /** Settings.Global.BOOT_COUNT, -1 when the setting is missing. */
    var bootCount: Int = -1
        private set
    private var currentName: String = IDLE_NAME
    private var stream: FileOutputStream? = null
    private var seq: Long = 0

    private val _recent = MutableStateFlow<List<String>>(emptyList())

    /** Last events, newest first, for the watch screen. */
    val recent: StateFlow<List<String>> = _recent

    @Synchronized
    fun init(context: Context) {
        if (::dir.isInitialized) return
        dir = File(context.filesDir, "sessions").apply { mkdirs() }
        bootCount = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)
        } catch (e: Settings.SettingNotFoundException) {
            -1
        }
        open(Session.openSessionId(context) ?: IDLE_NAME)
    }

    /** Switches the destination file. Resumes `seq` when the file already exists (reboot). */
    @Synchronized
    fun open(name: String) {
        if (stream != null && name == currentName) return
        stream?.let { closeQuietly(it) }
        val file = fileFor(name)
        seq = lastSeq(file)
        val out = FileOutputStream(file, true)
        // A process killed mid-write leaves a line without "\n"; close it so the next
        // event starts on its own line and only the broken one is lost.
        if (file.length() > 0 && !endsWithNewline(file)) {
            out.write('\n'.code)
            out.flush()
        }
        stream = out
        currentName = name
    }

    fun fileFor(name: String): File = File(dir, "$name.jsonl")

    @Synchronized
    fun write(type: String, fields: Map<String, Any?> = emptyMap()) {
        val json = JSONObject()
        json.put("v", FORMAT_VERSION)
        json.put("seq", ++seq)
        json.put("ts", System.currentTimeMillis())
        json.put("up", SystemClock.elapsedRealtime())
        json.put("boot", bootCount)
        json.put("type", type)
        for ((key, value) in fields) {
            if (value != null) json.put(key, value)
        }
        val line = json.toString()
        val out = stream
        if (out != null) {
            try {
                out.write((line + "\n").toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            } catch (e: Exception) {
                Log.e(TAG, "write failed: ${e.message}")
            }
        }
        Log.i(TAG, line)
        _recent.value = (listOf(summary(json)) + _recent.value).take(RECENT_LIMIT)
    }

    private fun summary(json: JSONObject): String {
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT)
            .format(java.util.Date(json.getLong("ts")))
        val extras = json.keys().asSequence()
            .filterNot { it in setOf("v", "seq", "ts", "up", "boot", "type") }
            .joinToString(" ") { "$it=${json.opt(it)}" }
        return "$time ${json.getString("type")} $extras".trim()
    }

    /** Reads the last complete line to resume the counter; an incomplete tail is ignored. */
    private fun lastSeq(file: File): Long {
        if (!file.exists()) return 0
        var last = 0L
        file.forEachLine { line ->
            try {
                last = JSONObject(line).optLong("seq", last)
            } catch (_: Exception) {
                // Incomplete line from a killed process: ignored, as the reader does.
            }
        }
        return last
    }

    private fun endsWithNewline(file: File): Boolean =
        java.io.RandomAccessFile(file, "r").use { raf ->
            raf.seek(raf.length() - 1)
            raf.read() == '\n'.code
        }

    private fun closeQuietly(out: FileOutputStream) {
        try {
            out.close()
        } catch (_: Exception) {
        }
    }
}
