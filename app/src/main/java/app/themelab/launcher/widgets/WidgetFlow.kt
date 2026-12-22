package app.themelab.launcher.widgets

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.UserManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import app.themelab.launcher.logic.Slot
import app.themelab.launcher.system.ShizukuBridge
import app.themelab.launcher.system.ShizukuCommands
import app.themelab.launcher.system.ShizukuState

/** A widget on its way to the home screen. [replaces] is the empty frame it fills, if there is one. */
data class PendingWidget(
    val id: Int,
    val provider: ComponentName,
    val spanX: Int,
    val spanY: Int,
    val slot: Slot?,
    val replaces: String?,
)

/**
 * The part of adding a widget that needs the screen: Android's question whether ThemeLab may add widgets, and the
 * app's own setup screen. What is under way is kept on disk, because Android may stop ThemeLab while the setup screen
 * of another app is open; without that the finished widget would be lost.
 */
class WidgetFlow(
    private val activity: ComponentActivity,
    private val widgets: WidgetController,
    private val onReady: (PendingWidget) -> Unit,
    private val say: (String) -> Unit,
) {
    private val prefs = activity.getSharedPreferences("widget-pending", Context.MODE_PRIVATE)
    private var pending: PendingWidget? = load().also { widgets.reserved = it?.id }

    private val askToBind = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val p = pending ?: return@registerForActivityResult
        if (result.resultCode == Activity.RESULT_OK) afterBind(p) else cancel("Android did not allow the widget")
    }

    fun add(info: AppWidgetProviderInfo, spanX: Int, spanY: Int, slot: Slot?, replaces: String? = null) {
        pending?.let { widgets.delete(it.id) }
        val p = PendingWidget(widgets.allocate(), info.provider, spanX, spanY, slot, replaces)
        save(p)
        if (widgets.bind(p.id, info)) {
            afterBind(p)
        } else if (ShizukuBridge.state.value == ShizukuState.READY) {
            // Shizuku can give the permission that the dialog would ask for.
            ShizukuBridge.async(ShizukuCommands.allowWidgets(activity.packageName)) {
                if (widgets.bind(p.id, info)) afterBind(p) else ask(p, info)
            }
        } else {
            ask(p, info)
        }
    }

    private fun ask(p: PendingWidget, info: AppWidgetProviderInfo) {
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, p.id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        runCatching { askToBind.launch(intent) }.onFailure { cancel("This phone does not let other launchers add widgets") }
    }

    private fun afterBind(p: PendingWidget) {
        val info = widgets.info(p.id)
        when {
            info == null -> cancel("The widget is not available any more")
            !widgets.mustConfigure(info) -> finish(p)
            !widgets.configure(activity, p.id, REQUEST_SETUP) -> cancel("The app's widget setup could not be opened")
        }
    }

    fun reconfigure(id: Int) {
        if (!widgets.configure(activity, id, REQUEST_SETTINGS)) say("The widget settings could not be opened")
    }

    /** True when the result belonged to a widget. */
    fun onActivityResult(requestCode: Int, resultCode: Int): Boolean {
        if (requestCode == REQUEST_SETTINGS) return true
        if (requestCode != REQUEST_SETUP) return false
        val p = pending ?: return true
        if (resultCode == Activity.RESULT_OK) finish(p) else cancel(null)
        return true
    }

    private fun finish(p: PendingWidget) {
        save(null)
        onReady(p)
    }

    private fun cancel(why: String?) {
        pending?.let { widgets.delete(it.id) }
        save(null)
        why?.let(say)
    }

    private fun save(p: PendingWidget?) {
        pending = p
        widgets.reserved = p?.id
        val e = prefs.edit().clear()
        if (p != null) {
            e.putInt("id", p.id).putString("provider", p.provider.flattenToString()).putInt("w", p.spanX).putInt("h", p.spanY)
                .putString("replaces", p.replaces)
            p.slot?.let { e.putInt("page", it.page).putInt("col", it.col).putInt("row", it.row) }
        }
        e.apply()
    }

    private fun load(): PendingWidget? {
        val provider = prefs.getString("provider", null)?.let { ComponentName.unflattenFromString(it) } ?: return null
        val slot = if (prefs.contains("page")) Slot(prefs.getInt("page", 0), prefs.getInt("col", 0), prefs.getInt("row", 0)) else null
        return PendingWidget(prefs.getInt("id", 0), provider, prefs.getInt("w", 2), prefs.getInt("h", 2), slot, prefs.getString("replaces", null))
    }

    companion object {
        private const val REQUEST_SETUP = 71
        private const val REQUEST_SETTINGS = 72

        fun profiles(context: Context) = context.getSystemService(UserManager::class.java).userProfiles.orEmpty()
    }
}
