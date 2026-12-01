package com.deragade.game.logic

/** tiny key-value store so this stays testable without android. */
interface Store {
    fun getLong(k: String, def: Long): Long
    fun putLong(k: String, v: Long)
    fun getBool(k: String, def: Boolean): Boolean
    fun putBool(k: String, v: Boolean)
}

class MemStore : Store {
    private val m = HashMap<String, Any>()
    override fun getLong(k: String, def: Long) = m[k] as? Long ?: def
    override fun putLong(k: String, v: Long) { m[k] = v }
    override fun getBool(k: String, def: Boolean) = m[k] as? Boolean ?: def
    override fun putBool(k: String, v: Boolean) { m[k] = v }
}

class Progress(private val s: Store) {
    var bestEndless: Long
        get() = s.getLong("best", 0)
        set(v) = s.putLong("best", v)
    var bestMode: Long
        get() = s.getLong("best_mode", 0)
        set(v) = s.putLong("best_mode", v)
    /** how many levels are beaten, in order. level n is open when n <= levelsCleared */
    var levelsCleared: Int
        get() = s.getLong("levels", 0).toInt()
        set(v) = s.putLong("levels", v.toLong())
    var tutorialDone: Boolean
        get() = s.getBool("tutorial", false)
        set(v) = s.putBool("tutorial", v)
    var cheatsUnlocked: Boolean
        get() = s.getBool("cheats_unlocked", false)
        set(v) = s.putBool("cheats_unlocked", v)

    fun levelBest(id: Int) = s.getLong("lvl_best_$id", 0)
    fun setLevelBest(id: Int, v: Long) = s.putLong("lvl_best_$id", v)
    fun levelFlawless(id: Int) = s.getBool("lvl_flawless_$id", false)
    fun setLevelFlawless(id: Int) = s.putBool("lvl_flawless_$id", true)

    fun has(a: Achievement) = s.getBool("ach_${a.id}", false)
    fun unlock(a: Achievement) = s.putBool("ach_${a.id}", true)
}

class Achievement(val id: String, val name: String, val desc: String, val check: (Game, Progress) -> Boolean)

object Achievements {
    private fun inRun(g: Game) = g.state == State.PLAY || g.state == State.DEAD || g.state == State.WON

    val all: List<Achievement> = listOf(
        Achievement("tutorial", "warmed up", "finish the tutorial") { _, p -> p.tutorialDone },
        Achievement("perfect10", "on beat", "10 perfect dashes in one run") { g, _ -> inRun(g) && g.stats.perfects >= 10 },
        Achievement("combo32", "metronome", "hit a x32 combo") { g, _ -> inRun(g) && g.stats.maxCombo >= 32 },
        Achievement("clean", "untouchable", "clear a mode without getting hit") { g, _ -> inRun(g) && g.stats.cleanModes >= 1 && g.kind != RunKind.TUTORIAL },
        Achievement("slasher", "still in one piece", "clear slasher without a single slash") { g, _ -> inRun(g) && "slasher" in g.stats.clearedClean },
        Achievement("swarm25", "kingmaker", "lead 25 swarm into the red in one run") { g, _ -> inRun(g) && g.stats.kills >= 25 },
        Achievement("thaw10", "ice breaker", "break out of ice 10 times in one run") { g, _ -> inRun(g) && g.stats.thaws >= 10 },
        Achievement("bomb10", "hot hands", "pass the bomb 10 times in one run") { g, _ -> inRun(g) && g.stats.bombPasses >= 10 },
        Achievement("blackout", "night owl", "clear blackout without getting hit") { g, _ -> inRun(g) && "blackout" in g.stats.clearedClean },
        Achievement("powerups", "greedy", "grab 5 power-ups in one run") { g, _ -> inRun(g) && g.stats.powerups >= 5 },
        Achievement("endless5", "five deep", "reach mode 5 in endless") { g, _ -> inRun(g) && g.kind == RunKind.ENDLESS && g.modeIndex >= 4 },
        Achievement("endless10", "no brakes", "reach mode 10 in endless") { g, _ -> inRun(g) && g.kind == RunKind.ENDLESS && g.modeIndex >= 9 },
        Achievement("bpm200", "overclocked", "survive at 200 bpm") { g, _ -> inRun(g) && g.stats.maxBpm >= 199.0 },
        Achievement("score10k", "five digits", "score 10,000 in one run") { g, _ -> inRun(g) && g.score >= 10_000 },
        Achievement("score50k", "big number", "score 50,000 in one run") { g, _ -> inRun(g) && g.score >= 50_000 },
        Achievement("level1", "first steps", "beat level 1") { _, p -> p.levelsCleared >= 1 },
        Achievement("level4", "halfway", "beat level 4") { _, p -> p.levelsCleared >= 4 },
        Achievement("level8", "deragaded", "beat every level") { _, p -> p.levelsCleared >= Levels.all.size },
        Achievement("flawless", "flawless", "beat a level without getting hit") { _, p -> Levels.all.any { p.levelFlawless(it.id) } },
    )
}

/** glue between a run, saved progress, cheats and achievement popups. */
class Session(val game: Game, val progress: Progress) {
    class Toast(val title: String, val body: String) { var t = 0.0 }

    val toasts = ArrayDeque<Toast>()
    private var recorded = true
    var newBest = false
        private set

    val progressionOn get() = !game.cheats.any

    fun levelOpen(id: Int) = game.cheats.unlockAll || id <= progress.levelsCleared

    fun startEndless() { game.startEndless(); recorded = false; newBest = false }
    fun startTutorial() { game.startTutorial(); recorded = false; newBest = false }
    fun startLevel(id: Int) {
        if (!levelOpen(id)) return
        game.startLevel(Levels.all[id]); recorded = false; newBest = false
    }
    fun retry() {
        when (game.kind) {
            RunKind.ENDLESS -> startEndless()
            RunKind.TUTORIAL -> startTutorial()
            RunKind.LEVEL -> startLevel(game.level?.id ?: 0)
        }
    }
    fun hasNextLevel() = game.kind == RunKind.LEVEL && game.state == State.WON &&
        (game.level?.id ?: 99) + 1 < Levels.all.size

    fun update(dt: Double) {
        game.update(dt)
        if (!recorded && (game.state == State.DEAD || game.state == State.WON)) {
            recorded = true
            if (progressionOn) record()
        }
        if (progressionOn) checkAchievements()
        toasts.firstOrNull()?.let { it.t += dt; if (it.t > 2.6) toasts.removeFirst() }
    }

    private fun record() {
        val g = game
        when (g.kind) {
            RunKind.ENDLESS -> {
                if (g.score > progress.bestEndless) { progress.bestEndless = g.score; newBest = true }
                progress.bestMode = maxOf(progress.bestMode, g.modeIndex.toLong() + 1)
            }
            RunKind.TUTORIAL -> if (g.state == State.WON) progress.tutorialDone = true
            RunKind.LEVEL -> {
                val l = g.level ?: return
                if (g.state == State.WON) {
                    if (l.id + 1 > progress.levelsCleared) progress.levelsCleared = l.id + 1
                    if (g.stats.hitsTaken == 0) progress.setLevelFlawless(l.id)
                }
                if (g.score > progress.levelBest(l.id)) { progress.setLevelBest(l.id, g.score); newBest = g.state == State.WON }
            }
        }
    }

    private fun checkAchievements() {
        for (a in Achievements.all) {
            if (progress.has(a)) continue
            if (a.check(game, progress)) {
                progress.unlock(a)
                toasts += Toast(a.name, a.desc)
                game.fx(Fx.UNLOCK)
            }
        }
    }
}
