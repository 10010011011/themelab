package app.themelab.launcher

import android.app.Application
import android.content.Context
import app.themelab.launcher.data.Agenda
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.data.AppRepository
import app.themelab.launcher.data.CountdownStore
import app.themelab.launcher.data.HabitStore
import app.themelab.launcher.data.HomeStore
import app.themelab.launcher.data.NoteStore
import app.themelab.launcher.data.PauseManager
import app.themelab.launcher.data.SafeFile
import app.themelab.launcher.data.SandboxStore
import app.themelab.launcher.data.ScreenTime
import app.themelab.launcher.data.ShortcutRepository
import app.themelab.launcher.data.TaskStore
import app.themelab.launcher.data.WeatherSource
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.FocusTimer
import app.themelab.launcher.logic.LaunchBook
import app.themelab.launcher.system.ShizukuBridge
import app.themelab.launcher.system.Torch
import app.themelab.launcher.theme.IconStyle
import app.themelab.launcher.theme.ThemeRepository
import app.themelab.launcher.theme.ThemeSpec
import app.themelab.launcher.widgets.WidgetController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ThemeLabApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Lab.init(this, fresh = true)
    }
}

/**
 * The long-lived parts of the app. The home screen, the island service and the notification listener all run in one
 * process and share these, so a pause set on the home screen is known to the listener at once.
 */
object Lab {
    lateinit var focusTimer: FocusTimer private set
    lateinit var tasks: TaskStore private set
    lateinit var countdown: CountdownStore private set
    lateinit var habits: HabitStore private set
    lateinit var notes: NoteStore private set
    lateinit var sandboxes: SandboxStore private set
    lateinit var themes: ThemeRepository private set
    lateinit var store: HomeStore private set
    lateinit var apps: AppRepository private set
    lateinit var shortcuts: ShortcutRepository private set
    lateinit var widgets: WidgetController private set
    lateinit var pause: PauseManager private set
    lateinit var agenda: Agenda private set
    lateinit var screenTime: ScreenTime private set
    lateinit var launches: Launches private set

    /** True while the user is actively interacting inside a Web Sandbox widget so pager/drawer swipes yield. */
    @Volatile
    var sandboxTouch: Boolean = false

    private var ready = false

    @Synchronized
    fun init(context: Context, fresh: Boolean = false) {
        if (ready && !fresh) return
        ready = true
        val app = context.applicationContext ?: context
        IslandHub.init(app)
        WeatherSource.init(app)
        focusTimer = FocusTimer(app)
        tasks = TaskStore(app)
        countdown = CountdownStore(app)
        habits = HabitStore(app) { tasks.timed.value.resetMin }
        notes = NoteStore(app)
        sandboxes = SandboxStore(app)
        themes = ThemeRepository(app)
        store = HomeStore(app)
        apps = AppRepository(app) { IconStyle.of(store.state.config, theme()) }
        shortcuts = ShortcutRepository(app)
        widgets = WidgetController(app)
        pause = PauseManager(app)
        agenda = Agenda(app)
        screenTime = ScreenTime(app)
        launches = Launches(app)
        ShizukuBridge.init(app)
        Torch.init(app)
        pause.start()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            themes.load()
            apps.start()
        }
        agenda.refresh()
    }

    fun theme(): ThemeSpec = themes.byId(store.state.config.themeId)
}

/** Remembers which apps are opened from ThemeLab, for the suggestions on top of the drawer. */
class Launches(context: Context) {
    private val file = SafeFile(context, "launches.txt")
    private val flow = MutableStateFlow(file.read()?.let { LaunchBook.decode(it) } ?: LaunchBook())

    val book: StateFlow<LaunchBook> = flow.asStateFlow()

    fun note(app: AppInfo) {
        flow.value = flow.value.launched(app.key, System.currentTimeMillis())
        file.write(flow.value.encode())
    }

    fun forget() {
        flow.value = LaunchBook()
        file.write("")
    }
}
