package app.themelab.launcher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent

/** Android's HOME role: being its holder is what makes this app replace the stock launcher. */
object HomeRole {

    fun isDefault(context: Context): Boolean {
        val rm = context.getSystemService(RoleManager::class.java) ?: return false
        return rm.isRoleAvailable(RoleManager.ROLE_HOME) && rm.isRoleHeld(RoleManager.ROLE_HOME)
    }

    /** System dialog intent that asks the user to make this app the home app, or null if unavailable. */
    fun requestIntent(context: Context): Intent? {
        val rm = context.getSystemService(RoleManager::class.java) ?: return null
        if (!rm.isRoleAvailable(RoleManager.ROLE_HOME)) return null
        return rm.createRequestRoleIntent(RoleManager.ROLE_HOME)
    }
}
