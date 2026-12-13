package org.dynablocks

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import java.time.LocalDate

/** swaps the launcher icon by month by enabling one activity-alias and disabling the rest */
object SeasonalIcon {
    private val ALL = listOf("plain", "december", "winter", "spring", "summer", "october")

    fun seasonFor(month: Int): String = when (month) {
        12 -> "december"
        1, 2 -> "winter"
        3, 4, 5 -> "spring"
        6, 7, 8 -> "summer"
        10 -> "october"
        else -> "plain" // september, november
    }

    private fun component(ctx: Context, season: String) =
        ComponentName(ctx, "${SeasonalIcon::class.java.`package`!!.name}.Icon_$season")

    /**
     * call when the app goes to the background: some launchers drop the home-screen
     * shortcut or refresh their list when the launcher component changes, so don't do
     * it while the user is looking at the game.
     */
    fun apply(ctx: Context, today: LocalDate = LocalDate.now()) {
        val want = seasonFor(today.monthValue)
        val pm = ctx.packageManager
        fun enabled(s: String): Boolean = when (pm.getComponentEnabledSetting(component(ctx, s))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> s == "plain" // manifest default
        }
        if (enabled(want) && ALL.none { it != want && enabled(it) }) return

        // enable the new one first so there's never a moment with no launcher entry
        pm.setComponentEnabledSetting(
            component(ctx, want),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        for (s in ALL) if (s != want && enabled(s)) {
            pm.setComponentEnabledSetting(
                component(ctx, s),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
