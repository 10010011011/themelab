package app.themelab.launcher.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import app.themelab.launcher.island.IslandAccessibilityService
import app.themelab.launcher.island.IslandNotificationListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

data class ShellResult(val code: Int, val out: String)

/**
 * The optional link to Shizuku, which lets an app run commands with shell (adb) rights once the user has started
 * Shizuku and allowed the app. Nothing here is needed to use ThemeLab. Only the commands in [ShizukuCommands]
 * are sent; later system features (theme overlays, fonts) should add their own commands there.
 */
object ShizukuBridge {
    private const val REQUEST_CODE = 4107
    private const val DOWNLOAD_URL = "https://shizuku.rikka.app/download/"

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val stateFlow = MutableStateFlow(ShizukuState.NOT_INSTALLED)
    private var appContext: Context? = null
    private var started = false

    val state: StateFlow<ShizukuState> = stateFlow.asStateFlow()

    private val onBinder = Shizuku.OnBinderReceivedListener { refresh() }
    private val onDead = Shizuku.OnBinderDeadListener { refresh() }
    private val onPermission = Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }

    // Shizuku keeps its process launcher private since API 13; this is the call that every Shizuku app reaches it by.
    private val newProcess by lazy {
        Shizuku::class.java
            .getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
            .apply { isAccessible = true }
    }

    @Synchronized
    fun init(context: Context) {
        if (started) return
        started = true
        appContext = context.applicationContext
        Shizuku.addBinderReceivedListenerSticky(onBinder)
        Shizuku.addBinderDeadListener(onDead)
        Shizuku.addRequestPermissionResultListener(onPermission)
        refresh()
    }

    /** Reads the state again. Cheap; the settings screen calls it every second while it is open. */
    fun refresh() {
        val ctx = appContext ?: return
        val installed = runCatching { ctx.packageManager.getPackageInfo(ShizukuStatus.PACKAGE, 0) }.isSuccess
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        var preV11 = false
        var granted = false
        var denied = false
        if (running) {
            runCatching {
                preV11 = Shizuku.isPreV11()
                if (!preV11) {
                    granted = Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
                    denied = !granted && Shizuku.shouldShowRequestPermissionRationale()
                }
            }
        }
        stateFlow.value = ShizukuStatus.of(installed, running, preV11, granted, denied)
    }

    fun requestPermission() {
        if (stateFlow.value == ShizukuState.NEEDS_PERMISSION) runCatching { Shizuku.requestPermission(REQUEST_CODE) }
    }

    /** Opens the Shizuku app, or its download page when it is not installed. */
    fun openShizuku(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(ShizukuStatus.PACKAGE)
        val intent = (launch ?: Intent(Intent.ACTION_VIEW, Uri.parse(DOWNLOAD_URL))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Runs one command with shell rights and waits for it. Never on the main thread. */
    fun run(args: List<String>): ShellResult {
        if (stateFlow.value != ShizukuState.READY) return ShellResult(-1, "Shizuku is not ready")
        return try {
            val process = newProcess.invoke(null, args.toTypedArray(), null, null) as Process
            val out = process.inputStream.bufferedReader().use { it.readText() }
            val err = process.errorStream.bufferedReader().use { it.readText() }
            ShellResult(process.waitFor(), (out + err).trim())
        } catch (e: Exception) {
            ShellResult(-1, (e.cause ?: e).javaClass.simpleName)
        }
    }

    /** Runs one command in the background and reports on the main thread. */
    fun async(args: List<String>, done: (ShellResult) -> Unit = {}) {
        io.execute {
            val result = run(args)
            main.post { done(result) }
        }
    }

    /** Switches on the island's accessibility service and notification access, the two steps otherwise done by hand. */
    fun enableIsland(context: Context, done: (String) -> Unit) {
        val app = context.applicationContext
        io.execute {
            val lines = islandSteps(app)
            main.post { done(lines.joinToString("\n")) }
        }
    }

    /** Everything [enableIsland] does, plus the optional permissions: calendar, nearby devices, calls, usage access and widgets. */
    fun enableEverything(context: Context, permissions: List<String>, done: (String) -> Unit) {
        val app = context.applicationContext
        io.execute {
            val lines = ArrayList(islandSteps(app))
            val failed = permissions.filter { run(ShizukuCommands.grant(app.packageName, it)).code != 0 }
            lines += if (failed.isEmpty()) "Permissions: allowed" else "Not allowed: " + failed.joinToString { it.substringAfterLast('.') }
            lines += if (run(ShizukuCommands.allowUsage(app.packageName)).code == 0) "Usage access: switched on" else "Usage access failed"
            lines += if (run(ShizukuCommands.allowWidgets(app.packageName)).code == 0) "Widgets: allowed" else "Widgets: Android will ask when you add one"
            main.post { done(lines.joinToString("\n")) }
        }
    }

    private fun islandSteps(app: Context): List<String> {
        val service = ComponentName(app, IslandAccessibilityService::class.java).flattenToString()
        val listener = ComponentName(app, IslandNotificationListener::class.java).flattenToString()
        // Sideloaded apps on Android 13 and newer are not allowed to have these two until this is set. Older ones do not know it.
        run(ShizukuCommands.allowRestricted(app.packageName))
        val current = run(ShizukuCommands.getAccessibility()).out
        val put = run(ShizukuCommands.putAccessibility(ShizukuCommands.mergeService(current, service)))
        val on = run(ShizukuCommands.accessibilityOn())
        val allow = run(ShizukuCommands.allowListener(listener))
        val alive = run(ShizukuCommands.keepAlive(app.packageName))
        val headsUp = run(ShizukuCommands.grant(app.packageName, android.Manifest.permission.WRITE_SECURE_SETTINGS))
        return listOf(
            if (put.code == 0 && on.code == 0) "Accessibility service: switched on" else "Accessibility service failed: " + put.out.ifEmpty { on.out },
            if (allow.code == 0) "Notification access: switched on" else "Notification access failed: " + allow.out,
            if (alive.code == 0) "Battery saving: ThemeLab is exempt" else "Battery exemption failed: " + alive.out,
            if (headsUp.code == 0) "Duplicate pop-ups: allowed to hide" else "Duplicate pop-ups: needs permission",
        )
    }
}
