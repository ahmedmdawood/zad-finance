package com.ahmed.zad

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The last crash, kept on the device only.
 *
 * ZAD has no internet permission and no crash service, so the only way a crash
 * ever reaches anyone is if the user copies or shares this report themselves.
 * Because of that it holds nothing but the technical facts: app version and
 * build number, device model, Android version, crash time, the exception and
 * the stack trace. Amounts, account names, categories and bank message text are
 * stripped before anything is written.
 */
internal object CrashLog {

    private const val FILE_NAME = "last_crash.txt"
    private const val MAX_CHARS = 12_000

    fun record(context: Context, error: Throwable) {
        runCatching {
            val version = versionText(context)
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val text = buildString {
                appendLine("زاد $version")
                appendLine("الجهاز: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("أندرويد: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("وقت العطل: $stamp")
                appendLine()
                appendLine("الاستثناء: ${error.javaClass.name}")
                error.message?.takeIf { it.isNotBlank() }?.let { appendLine(scrub(it)) }
                appendLine()
                append(frames(error))
            }.take(MAX_CHARS)
            File(context.filesDir, FILE_NAME).writeText(text)
        }
    }

    fun read(context: Context): String? = runCatching {
        File(context.filesDir, FILE_NAME).takeIf { it.isFile }?.readText()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }

    private fun versionText(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val name = info.versionName ?: "?"
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        "$name (بناء $code)"
    }.getOrDefault("?")

    /** Only class, method, file and line: no exception messages can leak user data. */
    private fun frames(error: Throwable): String {
        val out = StringBuilder()
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 6) {
            if (depth > 0) out.append("Caused by: ${current.javaClass.name}\n")
            for (frame in current.stackTrace.take(60)) {
                val file = frame.fileName ?: "?"
                out.append("    at ${frame.className}.${frame.methodName}($file:${frame.lineNumber})\n")
            }
            current = current.cause
            depth++
        }
        return out.toString()
    }

    /**
     * Masks anything that could be money, an account or category name, or bank
     * message text: runs of three or more digits become ***, and the value after
     * a data-looking key is dropped.
     */
    internal fun scrub(text: String): String = text
        .replace(Regex("(?i)\\b(note|name|account|category|person|merchant|amount|balance|message|body)\\s*=\\s*[^,;)\\]]*"), "$1=***")
        .replace(Regex("\\d{3,}"), "***")
}
