package app.themelab.launcher

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.data.AppShortcut
import app.themelab.launcher.data.Backup
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.logic.GestureAction
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeLayout
import app.themelab.launcher.logic.Pages
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.LeftPage
import app.themelab.launcher.logic.ShortcutRef
import app.themelab.launcher.logic.Slot
import app.themelab.launcher.system.DiscoverFeed
import app.themelab.launcher.system.Perm
import app.themelab.launcher.system.Permissions
import app.themelab.launcher.system.ShizukuBridge
import app.themelab.launcher.system.ShizukuCommands
import app.themelab.launcher.system.ShizukuState
import app.themelab.launcher.system.SystemActions
import app.themelab.launcher.system.Torch
import app.themelab.launcher.ui.FeedOverlay
import app.themelab.launcher.ui.HomeActions
import app.themelab.launcher.ui.HomeRoot
import app.themelab.launcher.ui.Onboarding
import app.themelab.launcher.ui.ThemeLabTheme
import app.themelab.launcher.ui.WidgetIds
import app.themelab.launcher.widgets.PendingWidget
import app.themelab.launcher.widgets.WidgetEntry
import app.themelab.launcher.widgets.WidgetFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private val isDefault = mutableStateOf(false)
    private val homeTick = mutableIntStateOf(0)
    private val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    private val added = MutableSharedFlow<String>(extraBufferCapacity = 4)
    private lateinit var widgetFlow: WidgetFlow
    private var askedAt = 0L
    private lateinit var discover: DiscoverFeed

    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault.value = HomeRole.isDefault(this)
    }

    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Lab.agenda.refresh()
        if (granted) app.themelab.launcher.data.WeatherSource.invalidate()
        // Refused twice, Android answers by itself without asking again. Then the switch in App info is the only way.
        if (!granted && SystemClock.elapsedRealtime() - askedAt < NO_DIALOG_MS) {
            start(Permissions.appDetails(this))
            say("Android does not ask again. Turn it on under Permissions.")
        }
    }

    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri -> uri?.let { writeBackup(it) } }
    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { readBackup(it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        Lab.init(this)
        discover = DiscoverFeed(this)
        widgetFlow = WidgetFlow(this, Lab.widgets, onReady = ::placeWidget, say = ::say)
        Lab.widgets.onRemoved = { id -> Lab.store.update { s -> Pages.tidy(s.copy(items = s.items.filter { it.widgetId != id })) } }
        WidgetIds.release(Lab.widgets, Lab.store.state)
        isDefault.value = HomeRole.isDefault(this)
        val actions = PhoneActions()

        setContent {
            val themes by Lab.themes.themes.collectAsState()
            val id = Lab.store.state.config.themeId
            val theme = remember(themes, id) { Lab.themes.byId(id) }
            val font = remember(theme) { Lab.themes.font(theme) }
            ThemeLabTheme(theme, font, Lab.store.state.config) {
                val state by Lab.apps.state.collectAsStateWithLifecycle()
                if (isDefault.value) {
                    HomeRoot(state, Lab.store, homeTick.intValue, actions)
                } else {
                    Onboarding(onSetDefault = ::requestHome, onOpenSettings = ::openHomeSettings)
                }
            }
        }
        welcome()
        // Shizuku may start long after the home screen did.
        lifecycleScope.launch { ShizukuBridge.state.collect { if (it == ShizukuState.READY) compileOnce() } }
    }

    private var compiling = false

    /** An installed APK runs partly interpreted for days. With Shizuku it is compiled right away, once per version. */
    private fun compileOnce() {
        val prefs = getSharedPreferences("home", Context.MODE_PRIVATE)
        if (compiling || prefs.getInt("compiled", 0) == BuildConfig.VERSION_CODE) return
        compiling = true
        val command = ShizukuCommands.compile(packageName)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { ShizukuBridge.run(command) }
            if (result.code == 0) prefs.edit().putInt("compiled", BuildConfig.VERSION_CODE).apply()
            compiling = false
        }
    }

    override fun onStart() {
        super.onStart()
        Lab.widgets.startListening()
        discover.onStart()
    }

    override fun onPause() {
        discover.onPause()
        super.onPause()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        discover.attach()
    }

    override fun onDetachedFromWindow() {
        discover.detach(isChangingConfigurations)
        super.onDetachedFromWindow()
    }

    override fun onDestroy() {
        discover.disconnect()
        super.onDestroy()
    }

    override fun onStop() {
        discover.onStop()
        Lab.widgets.stopListening()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        isDefault.value = HomeRole.isDefault(this)
        Lab.pause.tick()
        Lab.focusTimer.sync()
        Lab.tasks.syncIsland()
        Lab.countdown.syncIsland()
        Lab.agenda.refresh()
        ShizukuBridge.refresh()
        discover.onResume()
    }

    /** Home button pressed while we are the home app: close overlays, then return to the first page. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        isDefault.value = HomeRole.isDefault(this)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homeTick.intValue++
    }

    @Deprecated("Widget setup screens answer through this and not through the newer API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        widgetFlow.onActivityResult(requestCode, resultCode)
    }

    private fun say(text: String) {
        messages.tryEmit(text)
    }

    /** One line of help, once in the life of the installation. */
    private fun welcome() {
        val prefs = getSharedPreferences("home", Context.MODE_PRIVATE)
        if (!isDefault.value || prefs.getBoolean("welcomed", false)) return
        prefs.edit().putBoolean("welcomed", true).apply()
        window.decorView.postDelayed({ say("Swipe up for all apps. Long-press for widgets and settings.") }, 900)
    }

    private fun start(intent: Intent): Boolean = runCatching { startActivity(intent) }.isSuccess

    /** A widget is allowed and set up: it takes the place it was dropped on, or the first one with room. */
    private fun placeWidget(p: PendingWidget) {
        val id = p.replaces ?: "w:${p.id}"
        Lab.store.update { s ->
            if (s.items.any { it.id == p.replaces }) {
                return@update s.copy(items = s.items.map { if (it.id == p.replaces) it.copy(widgetId = p.id) else it })
            }
            val grid = s.config.grid
            val item = HomeItem(id, ItemKind.APPWIDGET, p.provider.flattenToString(), 0, 0, 0, p.spanX, p.spanY, widgetId = p.id)
            val placed = p.slot?.let { HomeLayout.place(s.items, grid, item, it.page, it.col, it.row) }
            Pages.tidy(s.copy(items = placed ?: HomeLayout.addItem(s.items, grid, item, p.slot?.page ?: 0)))
        }
        added.tryEmit(id)
    }

    private fun requestHome() {
        val intent = HomeRole.requestIntent(this)
        if (intent == null || runCatching { roleLauncher.launch(intent) }.isFailure) openHomeSettings()
    }

    private fun openHomeSettings() {
        if (!start(Intent(Settings.ACTION_HOME_SETTINGS))) start(Intent(Settings.ACTION_SETTINGS))
    }

    private fun writeBackup(uri: Uri) {
        lifecycleScope.launch {
            val text = Backup.pack(Lab.store.export(), IslandHub.export())
            val ok = withContext(Dispatchers.IO) { runCatching { contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.encodeToByteArray()) } != null }.getOrDefault(false) }
            say(if (ok) "Backup saved" else "The backup could not be saved")
        }
    }

    private fun readBackup(uri: Uri) {
        lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull() }
            val content = text?.let { Backup.unpack(it) }
            if (content == null) return@launch say("That is not a ThemeLab backup")
            content.home?.let { home ->
                val live = Backup.withLiveWidgets(home) { id, provider -> Lab.widgets.info(id)?.provider?.flattenToString() == provider }
                Lab.store.updateWithUndo { live }
                WidgetIds.release(Lab.widgets, Lab.store.state)
                Lab.apps.refresh()
            }
            content.island?.let { IslandHub.import(it) }
            say("Backup brought back")
        }
    }

    /** What the home screen asks for, done with this activity. */
    private inner class PhoneActions : HomeActions() {
        private val launcherApps = getSystemService(LauncherApps::class.java)
        private var toldAboutLock = false

        override val messages get() = this@MainActivity.messages
        override val added get() = this@MainActivity.added

        private fun bounds(r: Rect?) = r?.let { android.graphics.Rect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt()) }

        /** The app grows out of its icon. */
        private fun options(r: Rect?): Bundle? = r?.takeIf { it.width > 0f }?.let {
            ActivityOptions.makeClipRevealAnimation(window.decorView, it.left.roundToInt(), it.top.roundToInt(), it.width.roundToInt(), it.height.roundToInt()).toBundle()
        }

        override fun launch(app: AppInfo, from: Rect?) {
            runCatching { launcherApps.startMainActivity(app.component, app.user, bounds(from), options(from)) }
                .onSuccess { Lab.launches.note(app) }
                .onFailure { say("${app.label} cannot be opened right now") }
        }

        override fun appInfo(app: AppInfo) {
            runCatching { launcherApps.startAppDetailsActivity(app.component, app.user, null, null) }.onFailure { appInfo(app.pkg) }
        }

        override fun appInfo(pkg: String) {
            start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)))
        }

        override fun uninstall(app: AppInfo) {
            if (!SystemActions.uninstall(this@MainActivity, app.pkg, app.user)) say("Android could not start the uninstall")
        }

        override fun wallpaper() {
            fun systemPicker() {
                if (!start(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper"))) say("No wallpaper picker found")
            }
            if (Lab.store.state.config.wallpaper.isEmpty()) return systemPicker()
            android.app.AlertDialog.Builder(this@MainActivity)
                .setTitle("Use the Android wallpaper?")
                .setMessage("This will replace the launcher image on your home screen. Photos and GIFs can be chosen in Theme and icons.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Use Android") { _, _ ->
                    Lab.store.updateWithUndo { home -> home.copy(config = home.config.copy(wallpaper = "")) }
                    systemPicker()
                }.show()
        }

        override suspend fun shortcuts(app: AppInfo): List<AppShortcut> = Lab.shortcuts.of(app)

        override fun startShortcut(s: AppShortcut, from: Rect?) {
            if (!Lab.shortcuts.start(s, bounds(from), options(from))) say("${s.label} cannot be opened right now")
        }

        override fun startPinned(ref: String, from: Rect?) {
            val shortcut = ShortcutRef.decode(ref)
            if (shortcut == null || !Lab.shortcuts.start(shortcut, bounds(from), options(from))) say("The app no longer offers this shortcut")
        }

        override fun refOf(s: AppShortcut): String = Lab.shortcuts.refOf(s).encode()

        override fun addWidget(e: WidgetEntry, spanX: Int, spanY: Int, slot: Slot?, replaces: String?) {
            e.info?.let { widgetFlow.add(it, spanX, spanY, slot, replaces) }
        }

        /** An empty frame, from a backup or a theme, gets its widget. */
        override fun setUpWidget(item: HomeItem) {
            val provider = android.content.ComponentName.unflattenFromString(item.ref)
            val info = provider?.let { Lab.widgets.find(it, Process.myUserHandle()) }
            if (info == null) say("The app of this widget is not installed") else widgetFlow.add(info, item.spanX, item.spanY, null, item.id)
        }

        override fun reconfigure(id: Int) = widgetFlow.reconfigure(id)

        override suspend fun minutesToday(pkg: String): Int? = Lab.screenTime.minutesToday(pkg)

        override fun gesture(g: GestureAction): String? {
            val context = this@MainActivity
            return when (g) {
                GestureAction.NOTIFICATIONS -> "Turn on the accessibility service to open notifications with a swipe".takeIf { !SystemActions.openNotifications(context) }
                GestureAction.QUICK_SETTINGS -> "Turn on the accessibility service to open quick settings with a swipe".takeIf { !SystemActions.openQuickSettings(context) }
                GestureAction.FLASHLIGHT -> "The flashlight is not available right now".takeIf { !Torch.toggle() }
                GestureAction.LOCK -> {
                    // Said once, not at every stray double tap.
                    val tell = !SystemActions.lockScreen() && !toldAboutLock
                    if (tell) toldAboutLock = true
                    "Turn on the accessibility service to lock with a double tap".takeIf { tell }
                }
                GestureAction.NONE, GestureAction.SEARCH -> null
            }
        }

        override fun open(intent: Intent) {
            start(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }

        override fun ask(p: Perm) {
            when {
                p == Perm.HOME -> requestHome()
                p.runtime != null -> {
                    askedAt = SystemClock.elapsedRealtime()
                    askPermission.launch(p.runtime)
                }
                else -> Permissions.open(this@MainActivity, p)
            }
        }

        override val feed: FeedOverlay?
            get() = discover.takeIf { Lab.store.state.config.leftPage == LeftPage.DISCOVER }?.also { it.connect() }

        override fun openGoogle() {
            val google = packageManager.getLaunchIntentForPackage(DiscoverFeed.GOOGLE)
            if (google == null || !start(google)) say("The Google app is not installed")
        }

        override fun backup() {
            runCatching { saveBackup.launch("themelab-backup.txt") }.onFailure { say("This phone has no file picker") }
        }

        override fun restore() {
            runCatching { openBackup.launch(arrayOf("text/*", "application/octet-stream")) }.onFailure { say("This phone has no file picker") }
        }
    }

    private companion object {
        /** An answer this quick cannot have come from a person. */
        const val NO_DIALOG_MS = 350L
    }
}
