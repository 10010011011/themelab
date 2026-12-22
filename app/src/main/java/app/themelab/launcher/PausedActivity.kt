package app.themelab.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.themelab.launcher.ui.LabButton
import app.themelab.launcher.ui.LabDialog
import app.themelab.launcher.ui.ThemeLabTheme

/** Comes up when a paused app is opened from somewhere else than ThemeLab: a notification, a link, the recent apps. */
class PausedActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Lab.init(this)
        val pkg = intent.getStringExtra(EXTRA_PACKAGE) ?: return finish()
        val name = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
        setContent {
            ThemeLabTheme(Lab.theme()) {
                LabDialog("$name is paused", "You paused it for today. It is back at midnight.", onDismiss = ::leave) {
                    LabButton("OK", onClick = ::leave)
                    LabButton("Resume now", filled = true) {
                        Lab.pause.resume(listOf(pkg))
                        packageManager.getLaunchIntentForPackage(pkg)?.let { runCatching { startActivity(it) } }
                        finish()
                    }
                }
            }
        }
    }

    /** Ends on the home screen, never in the paused app that may still lie underneath. */
    private fun leave() {
        runCatching { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        finish()
    }

    companion object {
        private const val EXTRA_PACKAGE = "pkg"
        private const val AGAIN_MS = 1_500L
        private var last = 0L

        /** One opening of an app reports several windows, so this answers only the first. */
        fun show(context: Context, pkg: String): Boolean {
            val now = SystemClock.elapsedRealtime()
            if (now - last < AGAIN_MS) return false
            last = now
            val intent = Intent(context, PausedActivity::class.java).putExtra(EXTRA_PACKAGE, pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            return runCatching { context.startActivity(intent) }.isSuccess
        }
    }
}
