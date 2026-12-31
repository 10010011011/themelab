package app.themelab.launcher.logic

/** How the system card writes its figures. Pure. */
object FetchFormat {
    fun uptime(millis: Long): String {
        val minutes = millis / 60_000
        val days = minutes / 1440
        val hours = minutes / 60 % 24
        return when {
            days > 0 -> "${days}d ${hours}h"
            hours > 0 -> "${hours}h ${minutes % 60}m"
            else -> "${minutes}m"
        }
    }

    /** Gigabytes of 1024, with one decimal below ten. */
    fun gigabytes(bytes: Long): String {
        val g = bytes / 1_073_741_824.0
        return if (g < 10) "%.1fG".format(java.util.Locale.US, g) else "${Math.round(g)}G"
    }
}
