package app.themelab.launcher.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class NativeWidgetSpec(val ref: String, val label: String, val spanX: Int, val spanY: Int)

/** Widgets drawn by the launcher itself. A theme can pre-place them, so nothing is added by hand. */
object NativeWidgets {
    val all = listOf(NativeWidgetSpec("clock", "Clock widget", 4, 2))

    fun label(ref: String): String = all.firstOrNull { it.ref == ref }?.label ?: ref
}

@Composable
fun NativeWidget(ref: String, modifier: Modifier = Modifier) {
    when (ref) {
        "clock" -> BoxWithConstraints(modifier.fillMaxSize()) {
            val size = (maxHeight.value * 0.55f).coerceIn(44f, 110f)
            BigClock(Modifier.padding(start = 16.dp, top = 4.dp), timeSize = size.sp)
        }
    }
}

/** The time is the biggest thing on the home screen. */
@Composable
fun BigClock(modifier: Modifier = Modifier, timeSize: TextUnit = 96.sp) {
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
                fontSize = timeSize,
                fontWeight = FontWeight.Light,
                color = Color.White,
                letterSpacing = (-timeSize.value / 32f).sp,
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
