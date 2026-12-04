package com.deragade.desktop

import com.deragade.game.GameHost
import com.deragade.game.Screen
import com.deragade.game.logic.Levels

/** the screens the --shots mode captures */
object ScreenshotScript {
    fun run(host: GameHost, shot: (String, Double, () -> Unit) -> Unit) {
        shot("01-title", 2.0) {}
        shot("01b-title-select", 0.4) { host.ui.key(com.deragade.game.Key.DOWN); host.ui.key(com.deragade.game.Key.DOWN) }
        shot("01c-story", 0.5) { host.session.progress.storyCleared = 5; host.ui.open(Screen.STORY) }
        shot("01d-scene", 3.0) { host.ui.showScene(com.deragade.game.logic.Story.before(7)!!) {} }
        shot("01e-scene2", 2.0) { host.ui.key(com.deragade.game.Key.ENTER); host.ui.key(com.deragade.game.Key.ENTER) }
        host.session.progress.storyCleared = 0
        shot("02-levels", 0.5) { host.ui.open(Screen.LEVELS) }
        shot("03-settings", 0.5) { host.ui.open(Screen.SETTINGS) }
        shot("04-skins", 0.5) { host.ui.open(Screen.SKINS) }
        host.game.cheats.invincible = true
        shot("05-run", 9.0) { host.ui.playNow { host.session.startLevel(0) } }
        shot("06-run-later", 6.0) {}
        shot("07-boss", 14.0) { host.game.cheats.unlockAll = true; host.ui.playNow { host.session.startLevel(Levels.all.indexOfFirst { it.boss }) } }
        shot("08-pause", 0.3) { host.ui.pause() }
        host.ui.leaveRun()
        host.game.cheats.invincible = false; host.game.cheats.unlockAll = false
        shot("09-create-empty", 0.5) { host.ui.open(Screen.CREATE) }
        shot("10-editor", 1.0) { host.ui.editor.newLevel() }
        shot("11-level-settings", 0.5) { host.ui.open(Screen.LEVEL_SETTINGS) }
        shot("12-keyboard", 0.5) { host.ui.entry = com.deragade.game.ui.TextEntry("level name", "my level", 32) {} }
        host.ui.entry = null
        shot("13-create-list", 0.5) { host.ui.open(Screen.CREATE) }
        shot("14-online", 4.0) { host.ui.open(Screen.ONLINE) }
    }
}
