package app.themelab.launcher.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.data.AppState
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeRoot(state: AppState, homeTick: Int, onLaunch: (AppInfo) -> Unit) {
    var drawerOpen by remember { mutableStateOf(false) }
    // The home content fades out behind the drawer so it does not ghost through the scrim.
    val homeAlpha by animateFloatAsState(targetValue = if (drawerOpen) 0f else 1f, label = "homeAlpha")

    // Home button pressed: close the drawer.
    LaunchedEffect(homeTick) { drawerOpen = false }
    // A launcher has nothing to go back to, so back only closes the drawer.
    BackHandler(enabled = true) { drawerOpen = false }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().alpha(homeAlpha)) {
            HomePage(
                dock = state.dock,
                onLaunch = onLaunch,
                onOpenDrawer = { drawerOpen = true },
            )
        }
        AnimatedVisibility(
            visible = drawerOpen,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        ) {
            AppDrawer(
                apps = state.all,
                onLaunch = { app ->
                    drawerOpen = false
                    onLaunch(app)
                },
                onClose = { drawerOpen = false },
            )
        }
    }
}

@Composable
private fun HomePage(dock: List<AppInfo>, onLaunch: (AppInfo) -> Unit, onOpenDrawer: () -> Unit) {
    val openDrawer by rememberUpdatedState(onOpenDrawer)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val threshold = 56.dp.toPx()
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total < -threshold) openDrawer() },
                    onDragCancel = { total = 0f },
                    onVerticalDrag = { change, dragAmount ->
                        total += dragAmount
                        change.consume()
                    },
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        BigClock(Modifier.padding(start = 28.dp, end = 28.dp, top = 64.dp))
        Spacer(Modifier.weight(1f))
        Dock(dock, onLaunch)
    }
}

/** The time is the biggest thing on the home screen. */
@Composable
fun BigClock(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            val t = LocalDateTime.now()
            now = t
            delay(60_000L - (t.second * 1000L + t.nano / 1_000_000L))
        }
    }
    val locale = Locale.getDefault()
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
    val time = now.format(DateTimeFormatter.ofPattern(pattern, locale))
    val date = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale))
    val shadow = Shadow(color = Color.Black.copy(alpha = 0.35f), offset = Offset(0f, 3f), blurRadius = 12f)

    Column(modifier) {
        Text(
            time,
            style = TextStyle(
                fontSize = 96.sp,
                fontWeight = FontWeight.Light,
                color = Color.White,
                letterSpacing = (-3).sp,
                shadow = shadow,
            ),
        )
        Text(
            date.uppercase(locale),
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.85f),
                letterSpacing = 3.sp,
                shadow = shadow,
            ),
        )
    }
}

@Composable
private fun Dock(items: List<AppInfo>, onLaunch: (AppInfo) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(Color.Black.copy(alpha = 0.38f))
            .padding(horizontal = 12.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { app ->
            AppIcon(app, showLabel = false, onClick = { onLaunch(app) })
        }
    }
}
