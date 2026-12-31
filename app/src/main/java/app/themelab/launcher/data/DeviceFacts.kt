package app.themelab.launcher.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import app.themelab.launcher.logic.FetchFormat

/** The rows of the system card, all read from this phone without any permission beyond the launcher's own. */
object DeviceFacts {
    /** Blocking; not for the main thread. */
    fun read(context: Context, theme: String): List<Pair<String, String>> {
        val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val disk = StatFs(Environment.getDataDirectory().path)
        val packages = runCatching { context.packageManager.getInstalledPackages(0).size }.getOrDefault(0)
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
        fun share(used: Long, total: Long) = "${FetchFormat.gigabytes(used)} / ${FetchFormat.gigabytes(total)}"
        return listOf(
            "os" to "Android ${Build.VERSION.RELEASE}",
            "host" to Build.MODEL,
            "kernel" to System.getProperty("os.version").orEmpty().substringBefore('-'),
            "uptime" to FetchFormat.uptime(SystemClock.elapsedRealtime()),
            "packages" to "$packages (apk)",
            "shell" to "themelab $version".trim(),
            "theme" to theme,
            "cpu" to "${Build.SOC_MODEL} (${Runtime.getRuntime().availableProcessors()})",
            "memory" to share(memory.totalMem - memory.availMem, memory.totalMem),
            "disk" to share(disk.totalBytes - disk.availableBytes, disk.totalBytes),
        )
    }
}
