package io.github.cng605568art.dgrloader

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Saves the stack trace (plus the app's recent logcat lines) when the app crashes, and shows it
 * on the next start with a Copy button, using plain Android views so the report still appears
 * even if the crash is inside the Compose UI.
 */
object CrashReporter {
    private const val FILE_NAME = "last-crash.txt"

    private fun reportFile(context: Context) = File(File(context.filesDir, "crash").apply { mkdirs() }, FILE_NAME)

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { reportFile(appContext).writeText(buildReport(appContext, thread, error)) }
            if (previous != null) previous.uncaughtException(thread, error) else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    fun pendingReport(context: Context): String? =
        reportFile(context).takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }

    fun clear(context: Context) {
        reportFile(context).delete()
    }

    /** Full-screen report built from framework views (no Compose). Returns true if shown. */
    fun showIfPending(activity: Activity, onContinue: () -> Unit): Boolean {
        val report = pendingReport(activity) ?: return false
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val title = TextView(activity).apply {
            text = "DGR Mobile Loader crashed last time"
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
        }
        val hint = TextView(activity).apply {
            text = "Tap Copy report and paste it to whoever is fixing the app. It contains no game files or personal data, only the error and device model."
            setTextColor(Color.rgb(0x9A, 0xA3, 0xB8))
            textSize = 13f
            setPadding(0, dp(6), 0, dp(10))
        }
        val body = TextView(activity).apply {
            text = report
            setTextColor(Color.rgb(0xCF, 0xD6, 0xE6))
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(activity).apply {
            setBackgroundColor(Color.rgb(0x05, 0x06, 0x0A))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            addView(body)
        }
        val copy = Button(activity).apply {
            text = "Copy report"
            setOnClickListener {
                val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("DGR crash report", report))
                Toast.makeText(activity, "Crash report copied", Toast.LENGTH_SHORT).show()
            }
        }
        val proceed = Button(activity).apply {
            text = "Continue"
            setOnClickListener {
                clear(activity)
                onContinue()
            }
        }
        val buttons = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            addView(copy)
            addView(proceed)
        }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(0x0A, 0x0C, 0x12))
            setPadding(dp(16), dp(40), dp(16), dp(24))
            addView(title)
            addView(hint)
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(buttons)
        }
        activity.setContentView(root)
        return true
    }

    private fun buildReport(context: Context, thread: Thread, error: Throwable): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()
        return buildString {
            appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            appendLine("App: ${context.packageName} $version")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.HARDWARE}), Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(trace)
            appendLine()
            appendLine("---- recent log ----")
            append(recentLogcat())
        }
    }

    /** Apps may read their own log lines; useful context around the crash. */
    private fun recentLogcat(): String = runCatching {
        val process = ProcessBuilder("logcat", "-d", "-t", "200", "-v", "brief")
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor(2, TimeUnit.SECONDS)
        output.takeLast(20_000)
    }.getOrDefault("(logcat unavailable)")
}
