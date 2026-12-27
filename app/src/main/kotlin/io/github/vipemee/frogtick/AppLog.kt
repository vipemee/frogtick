package io.github.vipemee.frogtick

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The diagnostic journal, kept in the app's private storage and leaving the phone only when the user
 * saves or sends it. It never receives names of items or lists, passwords, keys or account names.
 */
object AppLog {
    private var context: Context? = null
    private val last = HashMap<String, String>()

    fun init(context: Context) {
        this.context = context
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            error("crash", e)
            previous?.uncaughtException(thread, e)
        }
    }

    private fun file() = context?.let { File(it.filesDir, "log.txt") }

    @Synchronized
    fun write(tag: String, message: String) {
        Log.w(tag, message)
        val file = file() ?: return
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        runCatching {
            file.appendText("$time $tag: $message\n")
            val max = Setting.LOG_MAX_KB.get(context!!) * 1024L
            if (file.length() > max) file.writeText(file.readText().let { it.substring(it.length / 2).substringAfter('\n') })
        }
    }

    /** For states read again and again: written only when [message] differs from the last one like it. */
    @Synchronized
    fun state(message: String) {
        if (last.put(message.substringBefore(':'), message) != message) write("state", message)
    }

    fun error(where: String, e: Throwable) {
        val frames = e.stackTrace.filter { "vipemee" in it.className }.take(5)
            .joinToString("") { "\n    at ${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
        write(where, "${e.javaClass.simpleName}: ${e.message}$frames")
    }

    @Synchronized
    fun text(): String {
        val header = "FrogTick ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}\n"
        return header + (file()?.takeIf { it.exists() }?.readText().orEmpty())
    }

    @Synchronized
    fun clear() {
        last.clear()
        file()?.delete()
    }

    /** One file per phone model, so that two phones do not overwrite each other. */
    fun fileName() = "frogtick-log-" + Build.MODEL.replace(Regex("[^A-Za-z0-9]+"), "-") + ".txt"
}
