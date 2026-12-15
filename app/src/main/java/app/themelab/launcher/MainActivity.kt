package app.themelab.launcher

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.data.AppRepository
import app.themelab.launcher.data.HomeStore
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.ui.HomeRoot
import app.themelab.launcher.ui.Onboarding
import app.themelab.launcher.ui.ThemeLabTheme

class MainActivity : ComponentActivity() {

    private lateinit var repo: AppRepository
    private lateinit var store: HomeStore
    private val isDefault = mutableStateOf(false)
    private val homeTick = mutableIntStateOf(0)

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            isDefault.value = HomeRole.isDefault(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        IslandHub.init(this)
        repo = AppRepository(this)
        repo.start()
        store = HomeStore(this)
        isDefault.value = HomeRole.isDefault(this)

        setContent {
            ThemeLabTheme {
                val state by repo.state.collectAsStateWithLifecycle()
                if (isDefault.value) {
                    HomeRoot(
                        appState = state,
                        store = store,
                        homeTick = homeTick.intValue,
                        onLaunch = ::launchApp,
                        onAppInfo = ::openAppInfo,
                        onWallpaper = ::openWallpaper,
                        onOpenAccessibility = ::openAccessibilitySettings,
                        onOpenOwnAppInfo = ::openOwnAppInfo,
                    )
                } else {
                    Onboarding(
                        onSetDefault = ::requestHome,
                        onOpenSettings = ::openHomeSettings,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isDefault.value = HomeRole.isDefault(this)
    }

    /** Home button pressed while we are the home app: close overlays and return to the first page. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        isDefault.value = HomeRole.isDefault(this)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homeTick.intValue++
    }

    override fun onDestroy() {
        repo.stop()
        super.onDestroy()
    }

    private fun launchApp(app: AppInfo) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // App was removed or is not launchable any more.
        }
    }

    private fun openAppInfo(app: AppInfo) {
        openDetails(app.component.packageName)
    }

    private fun openOwnAppInfo() {
        openDetails(packageName)
    }

    private fun openDetails(pkg: String) {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)),
            )
        } catch (e: Exception) {
            // No settings screen available.
        }
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (e: Exception) {
            // No accessibility settings available.
        }
    }

    private fun openWallpaper() {
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper"))
        } catch (e: Exception) {
            // No wallpaper picker available.
        }
    }

    private fun requestHome() {
        val intent = HomeRole.requestIntent(this)
        if (intent == null) {
            openHomeSettings()
            return
        }
        try {
            roleLauncher.launch(intent)
        } catch (e: Exception) {
            openHomeSettings()
        }
    }

    private fun openHomeSettings() {
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }
}
