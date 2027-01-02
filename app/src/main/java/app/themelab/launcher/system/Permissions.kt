package app.themelab.launcher.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import app.themelab.launcher.HomeRole
import app.themelab.launcher.Lab
import app.themelab.launcher.data.TimerAlert
import app.themelab.launcher.data.WeatherSource
import app.themelab.launcher.island.IslandAccessibilityService
import app.themelab.launcher.island.IslandNotificationListener

/**
 * Everything ThemeLab may be allowed to do, in one list, each with what it is for. Nothing is asked for that has no
 * use here, every feature says what it is missing in place of failing silently, and the home screen itself needs none.
 */
enum class Perm(
    val title: String,
    /** What it switches on, in the user's words. */
    val why: String,
    /** The runtime permission behind it, or null when it is a switch in system settings. */
    val runtime: String? = null,
    /** The home screen and the island are clearly less without it. */
    val main: Boolean = false,
) {
    HOME("Home app", "Makes ThemeLab the screen behind the home button. Only the home app may show what apps offer on a long press, such as Search or New chat.", main = true),
    NOTIFICATIONS(
        "Notification access",
        "Music, timers, calls and messages on the island, dots on icons, and holding back notifications of paused apps. Notification data stays on this phone.",
        main = true,
    ),
    ACCESSIBILITY(
        "Accessibility service",
        "Draws the island, locks on double tap and checks the foreground app to enforce pauses. Optional Recents tap-to-home checks the system launcher's layout for blank areas. No screen text is collected.",
        main = true,
    ),
    BATTERY("Run in the background", "Keeps battery saving from stopping the island after a while.", main = true),
    TIMER_ALERTS(
        "Timer notifications",
        "Shows a notification with a Stop button when Own timer finishes while the screen is off.",
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.POST_NOTIFICATIONS else null,
    ),
    EXACT_ALARM(
        "Exact alarms",
        "Lets Own timer ring right on time even when the screen is off.",
    ),
    LOCATION("Approximate location", "Used only when fetching weather for your current area instead of manual coordinates.", Manifest.permission.ACCESS_COARSE_LOCATION),
    NEARBY("Nearby devices", "Shows the name and battery of headphones and watches when they connect.", Manifest.permission.BLUETOOTH_CONNECT),
    CALENDAR("Calendar", "Your next event under the clock, in the calendar widget, and on the island shortly before it starts.", Manifest.permission.READ_CALENDAR),
    CALLS(
        "Phone calls",
        "Lets the island answer and end calls when your phone app's notification has no buttons for it.",
        Manifest.permission.ANSWER_PHONE_CALLS,
    ),
    WEATHER(
        "Breezy Weather data",
        "Optional fallback weather data read directly from the Breezy Weather app on this phone.",
        WeatherSource.PERMISSION,
    ),
    USAGE("Usage access", "Shows how long you used an app today when you long-press it."),
    ;

    companion object {
        val runtimeNames: List<String> = entries.mapNotNull { it.runtime }
    }
}

object Permissions {

    fun has(context: Context, p: Perm): Boolean = when (p) {
        Perm.HOME -> HomeRole.isDefault(context)
        Perm.NOTIFICATIONS -> NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        Perm.ACCESSIBILITY -> isServiceOn(context)
        Perm.BATTERY -> context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
        Perm.TIMER_ALERTS -> TimerAlert.canNotify(context)
        Perm.EXACT_ALARM -> TimerAlert.canScheduleExact(context)
        Perm.USAGE -> Lab.screenTime.allowed()
        else -> p.runtime != null && context.checkSelfPermission(p.runtime) == PackageManager.PERMISSION_GRANTED
    }

    /** True when the accessibility service that hosts the island is switched on in system settings. */
    private fun isServiceOn(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(context, IslandAccessibilityService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    private fun own(context: Context) = Uri.fromParts("package", context.packageName, null)

    fun appDetails(context: Context): Intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, own(context))

    /** The system screen for a permission that is not asked for with a dialog, closest one first. */
    @SuppressLint("BatteryLife") // The island is a service the user switches on and expects to stay; it is asked for once, with the reason.
    fun screens(context: Context, p: Perm): List<Intent> = when (p) {
        Perm.HOME -> listOf(Intent(Settings.ACTION_HOME_SETTINGS), Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        Perm.NOTIFICATIONS -> listOf(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(context, IslandNotificationListener::class.java).flattenToString(),
            ),
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        )
        Perm.ACCESSIBILITY -> listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        Perm.BATTERY -> listOf(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, own(context)),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        )
        Perm.EXACT_ALARM -> listOf(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, own(context)), appDetails(context))
        Perm.USAGE -> listOf(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, own(context)), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        else -> listOf(appDetails(context))
    }

    /** Opens the first of the screens that this phone has. */
    fun open(context: Context, p: Perm): Boolean = (screens(context, p) + Intent(Settings.ACTION_SETTINGS)).any { intent ->
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}
