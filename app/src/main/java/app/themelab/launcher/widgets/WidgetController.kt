package app.themelab.launcher.widgets

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import android.util.SizeF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import app.themelab.launcher.logic.WidgetSpec
import app.themelab.launcher.ui.NativeWidgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** One widget that can be added. Exactly one of [info] (an app's widget) and [nativeRef] (drawn by ThemeLab) is set. */
data class WidgetEntry(
    val label: String,
    val about: String,
    val pkg: String,
    val spec: WidgetSpec,
    val info: AppWidgetProviderInfo? = null,
    val nativeRef: String? = null,
)

data class WidgetGroup(val pkg: String, val label: String, val icon: ImageBitmap?, val entries: List<WidgetEntry>)

/** The view of one hosted widget. */
class LauncherWidgetView(context: Context) : AppWidgetHostView(context) {
    private var sent: SizeF? = null

    /** True while the finger is on a part of the widget that scrolls; the home screen then leaves vertical swipes to it. */
    var ownsVertical = false
        private set

    /** Tells the app how much room its widget has, so it can pick a layout. Sent only when it changed. */
    fun fit(widthDp: Float, heightDp: Float) {
        val size = SizeF(widthDp, heightDp)
        if (sent == size || widthDp < 1f || heightDp < 1f) return
        sent = size
        runCatching { updateAppWidgetSize(Bundle(), listOf(size)) }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> ownsVertical = scrollsAt(this, ev.x, ev.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> ownsVertical = false
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun scrollsAt(v: View, x: Float, y: Float): Boolean {
        if (v !== this && (v.canScrollVertically(1) || v.canScrollVertically(-1))) return true
        if (v !is ViewGroup) return false
        for (i in v.childCount - 1 downTo 0) {
            val c = v.getChildAt(i)
            val cx = x - c.left + v.scrollX
            val cy = y - c.top + v.scrollY
            if (c.visibility == View.VISIBLE && cx >= 0f && cy >= 0f && cx < c.width && cy < c.height && scrollsAt(c, cx, cy)) return true
        }
        return false
    }

    /** Shown when the app sends something that cannot be drawn. The home screen itself carries on. */
    @SuppressLint("SetTextI18n")
    override fun getErrorView(): View = TextView(context).apply {
        text = "This widget could not be loaded"
        setTextColor(Color.WHITE)
        setBackgroundColor(0x66000000)
        gravity = Gravity.CENTER
    }
}

/**
 * Hosts the widgets of other apps. Android's rules are followed step by step: allocate an id, bind it (the user is
 * asked the first time), let the app configure it, then place it. See [WidgetFlow] for the steps that need a screen.
 */
class WidgetController(context: Context) {
    private val app = context.applicationContext
    private val manager: AppWidgetManager = AppWidgetManager.getInstance(app)
    private val users = app.getSystemService(UserManager::class.java)
    private val versionFlow = MutableStateFlow(0)
    private val views = HashMap<Int, LauncherWidgetView>()
    private var viewContext: Context? = null

    /** Goes up when widgets were installed, updated or removed. */
    val version: StateFlow<Int> = versionFlow.asStateFlow()

    /** The id of a widget that is being set up. It is on no page yet, and a cleanup must not take it for a leftover. */
    var reserved: Int? = null

    /** Called when Android took a widget away, because its app is gone. */
    var onRemoved: (Int) -> Unit = {}

    private val host = object : AppWidgetHost(app, HOST_ID) {
        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView = LauncherWidgetView(context)

        override fun onProvidersChanged() {
            versionFlow.value++
        }

        override fun onProviderChanged(appWidgetId: Int, appWidget: AppWidgetProviderInfo) {
            super.onProviderChanged(appWidgetId, appWidget)
            versionFlow.value++
        }

        override fun onAppWidgetRemoved(appWidgetId: Int) {
            views.remove(appWidgetId)
            onRemoved(appWidgetId)
        }
    }

    /** Listening is only on while the home screen can be seen. Too many pending updates at once make Android throw. */
    fun startListening() {
        runCatching { host.startListening() }.onFailure { Log.w(TAG, "widget host did not start", it) }
    }

    fun stopListening() {
        runCatching { host.stopListening() }
    }

    fun allocate(): Int = host.allocateAppWidgetId()

    fun delete(id: Int) {
        if (id == 0) return
        views.remove(id)
        runCatching { host.deleteAppWidgetId(id) }
    }

    /** Ids that no item uses any more, left over from a crash or an interrupted setup, are given back. */
    fun deleteUnused(used: Set<Int>) {
        runCatching { host.appWidgetIds.filter { it !in used && it != reserved }.forEach { delete(it) } }
    }

    fun info(id: Int): AppWidgetProviderInfo? = if (id == 0) null else runCatching { manager.getAppWidgetInfo(id) }.getOrNull()

    fun find(provider: ComponentName, user: UserHandle): AppWidgetProviderInfo? =
        runCatching { manager.getInstalledProvidersForProfile(user) }.getOrDefault(emptyList()).firstOrNull { it.provider == provider }

    fun bind(id: Int, info: AppWidgetProviderInfo): Boolean =
        runCatching { manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)

    /** Whether the app has a settings screen for this widget that can be opened again later. */
    fun canReconfigure(id: Int): Boolean = info(id)?.let {
        it.configure != null && it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
    } ?: false

    /** Whether that settings screen must be shown before the widget can be placed. */
    fun mustConfigure(info: AppWidgetProviderInfo): Boolean {
        if (info.configure == null) return false
        val optional = AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL or AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
        return info.widgetFeatures and optional != optional
    }

    fun configure(activity: android.app.Activity, id: Int, requestCode: Int): Boolean = runCatching {
        val options = android.app.ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= 34) {
            options.pendingIntentBackgroundActivityStartMode = android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
        }
        host.startAppWidgetConfigureActivityForResult(activity, id, 0, requestCode, options.toBundle())
    }.isSuccess

    /** The live view of a widget. It is kept while its page is off screen, so turning pages never rebuilds it. */
    fun view(context: Context, id: Int): LauncherWidgetView? {
        val info = info(id) ?: return null
        if (viewContext !== context) {
            views.clear()
            viewContext = context
        }
        val v = views.getOrPut(id) {
            runCatching { host.createView(context, id, info) as LauncherWidgetView }.getOrNull() ?: return null
        }
        v.setPadding(0, 0, 0, 0)
        (v.parent as? ViewGroup)?.removeView(v)
        return v
    }

    fun live(id: Int): LauncherWidgetView? = views[id]

    /** True while the finger is on a list inside a widget. */
    val ownsVertical: Boolean get() = views.values.any { it.ownsVertical }

    fun specOf(i: AppWidgetProviderInfo): WidgetSpec = WidgetSpec(
        minW = i.minWidth, minH = i.minHeight, minResizeW = i.minResizeWidth, minResizeH = i.minResizeHeight,
        maxResizeW = i.maxResizeWidth, maxResizeH = i.maxResizeHeight, targetCols = i.targetCellWidth, targetRows = i.targetCellHeight,
        resizeX = i.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0,
        resizeY = i.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0,
    )

    private fun shows(i: AppWidgetProviderInfo): Boolean =
        i.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 &&
            i.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER == 0

    /** How many widgets each package offers, for the long-press menu. */
    suspend fun counts(): Map<String, Int> = withContext(Dispatchers.IO) {
        providers().groupingBy { it.provider.packageName }.eachCount()
    }

    private fun providers(): List<AppWidgetProviderInfo> = users.userProfiles.flatMap { user ->
        runCatching { manager.getInstalledProvidersForProfile(user) }.getOrDefault(emptyList())
    }.filter { shows(it) }

    /** Every widget on the phone, by app, ThemeLab's own first. */
    suspend fun catalog(): List<WidgetGroup> = withContext(Dispatchers.IO) {
        val pm = app.packageManager
        val own = WidgetGroup(
            app.packageName, "ThemeLab", null,
            NativeWidgets.all.map { WidgetEntry(it.label, it.about, app.packageName, it.spec, nativeRef = it.ref) },
        )
        val others = providers().groupBy { it.provider.packageName to it.profile }.map { (owner, list) ->
            val (pkg, profile) = owner
            val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
            val icon = runCatching { pm.getApplicationIcon(pkg).toBitmap(ICON_PX, ICON_PX).asImageBitmap() }.getOrNull()
            WidgetGroup(
                pkg, if (profile == Process.myUserHandle()) label else "$label (work)", icon,
                list.map { WidgetEntry(it.loadLabel(pm), runCatching { it.loadDescription(app) }.getOrNull()?.toString().orEmpty(), pkg, specOf(it), info = it) }
                    .sortedBy { it.label.lowercase() },
            )
        }.sortedBy { it.label.lowercase() }
        listOf(own) + others
    }

    /** The picture an app ships for its widget. */
    suspend fun preview(i: AppWidgetProviderInfo): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val d = i.loadPreviewImage(app, 0) ?: return@runCatching null
            val w = d.intrinsicWidth.coerceIn(1, PREVIEW_PX)
            val h = (d.intrinsicHeight.toLong() * w / d.intrinsicWidth.coerceAtLeast(1)).toInt().coerceIn(1, PREVIEW_PX * 2)
            d.toBitmap(w, h).asImageBitmap()
        }.getOrNull()
    }

    /**
     * A drawn preview, better than a picture because it follows the wallpaper colours: what the app generated
     * (Android 15 and newer), or the layout it ships for this purpose (Android 12 and newer). Null when it has neither.
     */
    fun livePreview(context: Context, i: AppWidgetProviderInfo): AppWidgetHostView? = runCatching {
        if (Build.VERSION.SDK_INT >= 35 && i.generatedPreviewCategories and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0) {
            // Android only hands these out once the user has allowed widgets; until then the other previews have to do.
            runCatching { manager.getWidgetPreview(i.provider, i.profile, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) }.getOrNull()?.let { drawn ->
                return@runCatching AppWidgetHostView(context).apply {
                    setAppWidget(-1, i)
                    updateAppWidget(drawn)
                }
            }
        }
        if (i.previewLayout == 0) return@runCatching null
        val copy = i.clone()
        copy.initialLayout = i.previewLayout
        AppWidgetHostView(context).apply {
            setAppWidget(-1, copy)
            updateAppWidget(null)
        }
    }.getOrNull()

    private companion object {
        const val TAG = "ThemeLabWidgets"

        /** Must never change: Android keeps the widget ids under it. */
        const val HOST_ID = 1024
        const val ICON_PX = 128
        const val PREVIEW_PX = 720
    }
}
