package app.themelab.launcher.data

import android.content.ComponentName
import androidx.compose.ui.graphics.ImageBitmap

data class AppInfo(
    val label: String,
    val component: ComponentName,
    val icon: ImageBitmap,
) {
    val key: String get() = component.flattenToString()
}

data class AppState(
    val all: List<AppInfo> = emptyList(),
    val dock: List<AppInfo> = emptyList(),
)
