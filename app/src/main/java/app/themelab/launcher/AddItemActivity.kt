package app.themelab.launcher

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.PinItemRequest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeLayout
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.ShortcutRef
import app.themelab.launcher.logic.WidgetSizing
import app.themelab.launcher.ui.LabButton
import app.themelab.launcher.ui.LabDialog
import app.themelab.launcher.ui.ThemeLabTheme

/**
 * Another app asks to put something on the home screen: "Add to home screen" in a browser, a contact, a widget.
 * Android sends such requests to the home app, and without this screen they would simply do nothing.
 */
class AddItemActivity : ComponentActivity() {
    private lateinit var request: PinItemRequest
    private var widgetId = 0

    private val askToBind = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) acceptWidget() else dropWidget()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Lab.init(this)
        val found = getSystemService(LauncherApps::class.java).getPinItemRequest(intent)
        if (found == null || !found.isValid) return finish()
        request = found
        val info = found.shortcutInfo
        val widget = found.getAppWidgetProviderInfo(this)
        val name = (info?.shortLabel ?: widget?.loadLabel(packageManager) ?: return finish()).toString()
        val picture = runCatching {
            if (info != null) getSystemService(LauncherApps::class.java).getShortcutIconDrawable(info, resources.displayMetrics.densityDpi)
            else widget?.loadPreviewImage(this, 0) ?: widget?.loadIcon(this, 0)
        }.getOrNull()?.toBitmap()?.asImageBitmap()

        setContent {
            ThemeLabTheme(Lab.theme()) {
                LabDialog(
                    "Add to home screen?", name, onDismiss = ::finish,
                    content = {
                        if (picture != null) {
                            Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                                Image(picture, null, Modifier.size(if (info != null) 64.dp else 140.dp))
                            }
                        }
                    },
                ) {
                    LabButton("Cancel", onClick = ::finish)
                    LabButton("Add", filled = true) { if (info != null) addShortcut(info) else widget?.let { addWidget(it) } }
                }
            }
        }
    }

    private fun put(item: HomeItem) {
        Lab.store.update { s -> s.copy(items = HomeLayout.addItem(s.items, s.config.grid, item)) }
        finish()
    }

    private fun addShortcut(info: android.content.pm.ShortcutInfo) {
        if (!runCatching { request.accept() }.getOrDefault(false)) return finish()
        val ref = ShortcutRef(info.`package`, info.id, Lab.shortcuts.serial(info.userHandle)).encode()
        put(HomeItem("s:$ref", ItemKind.SHORTCUT, ref, 0, 0, 0))
    }

    private fun addWidget(info: AppWidgetProviderInfo) {
        widgetId = Lab.widgets.allocate()
        Lab.widgets.reserved = widgetId
        if (Lab.widgets.bind(widgetId, info)) return acceptWidget()
        val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        runCatching { askToBind.launch(ask) }.onFailure { dropWidget() }
    }

    private fun acceptWidget() {
        val info = Lab.widgets.info(widgetId) ?: return dropWidget()
        val answer = Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId) }
        if (!runCatching { request.accept(answer) }.getOrDefault(false)) return dropWidget()
        val grid = Lab.store.state.config.grid
        val screen = resources.displayMetrics
        val (w, h) = WidgetSizing.initial(Lab.widgets.specOf(info), screen.widthPixels / grid.cols.toFloat(), screen.heightPixels * 0.75f / grid.rows, grid)
        put(HomeItem("w:$widgetId", ItemKind.APPWIDGET, info.provider.flattenToString(), 0, 0, 0, w, h, widgetId = widgetId))
    }

    private fun dropWidget() {
        Lab.widgets.delete(widgetId)
        finish()
    }

    override fun onDestroy() {
        if (Lab.widgets.reserved == widgetId) Lab.widgets.reserved = null
        super.onDestroy()
    }
}
