package com.deragade.game.logic

/** tiny key-value store so this stays testable without android. */
interface Store {
    fun getLong(k: String, def: Long): Long
    fun putLong(k: String, v: Long)
    fun getBool(k: String, def: Boolean): Boolean
    fun putBool(k: String, v: Boolean)
    fun getString(k: String, def: String): String
    fun putString(k: String, v: String)
}

/** plain text files in the game's own folder (custom levels). names are simple ids. */
interface Files {
    fun list(dir: String): List<String>
    fun read(dir: String, name: String): String?
    fun write(dir: String, name: String, text: String)
    fun delete(dir: String, name: String)
}

class MemFiles : Files {
    private val m = HashMap<String, String>()
    override fun list(dir: String) = m.keys.filter { it.startsWith("$dir/") }.map { it.removePrefix("$dir/") }.sorted()
    override fun read(dir: String, name: String) = m["$dir/$name"]
    override fun write(dir: String, name: String, text: String) { m["$dir/$name"] = text }
    override fun delete(dir: String, name: String) { m.remove("$dir/$name") }
}

class MemStore : Store {
    private val m = HashMap<String, Any>()
    override fun getLong(k: String, def: Long) = m[k] as? Long ?: def
    override fun putLong(k: String, v: Long) { m[k] = v }
    override fun getBool(k: String, def: Boolean) = m[k] as? Boolean ?: def
    override fun putBool(k: String, v: Boolean) { m[k] = v }
    override fun getString(k: String, def: String) = m[k] as? String ?: def
    override fun putString(k: String, v: String) { m[k] = v }
}

class Progress(private val s: Store) {
    val store: Store get() = s
    var difficulty: Difficulty
        get() = Difficulty.entries.getOrElse(s.getLong("difficulty", 1).toInt()) { Difficulty.NORMAL }
        set(v) = s.putLong("difficulty", v.ordinal.toLong())
    /** endless best for the current difficulty (normal keeps the old key) */
    var bestEndless: Long
        get() = s.getLong(bestKey(difficulty), 0)
        set(v) = s.putLong(bestKey(difficulty), v)
    private fun bestKey(d: Difficulty) = if (d == Difficulty.NORMAL) "best" else "best_${d.name.lowercase()}"
    var bestMode: Long
        get() = s.getLong("best_mode", 0)
        set(v) = s.putLong("best_mode", v)
    /** how many levels are beaten, in order. level n is open when n <= levelsCleared */
    var levelsCleared: Int
        get() = s.getLong("levels", 0).toInt()
        set(v) = s.putLong("levels", v.toLong())
    /** story levels cleared in story mode, in order (0..12) */
    var storyCleared: Int
        get() = s.getLong("story", 0).toInt()
        set(v) = s.putLong("story", v.toLong())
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

    fun levelBeatenOn(id: Int, d: Difficulty) = s.getBool("lvl_${d.name.lowercase()}_$id", false)
    fun setLevelBeatenOn(id: Int, d: Difficulty) = s.putBool("lvl_${d.name.lowercase()}_$id", true)

    fun dailyBest(day: Long) = s.getLong("daily_$day", 0)
    fun setDailyBest(day: Long, v: Long) = s.putLong("daily_$day", v)
    var dailiesPlayed: Long
        get() = s.getLong("dailies", 0)
        set(v) = s.putLong("dailies", v)

    // settings
    var sensitivity: Double
        get() = s.getLong("sens", 150) / 100.0
        set(v) = s.putLong("sens", (v * 100).toLong())
    /** 0 = trackpad (relative drag), 1 = follow finger */
    var controlStyle: Int
        get() = s.getLong("ctrl", 0).toInt()
        set(v) = s.putLong("ctrl", v.toLong())
    var haptics: Boolean
        get() = s.getBool("haptics", true)
        set(v) = s.putBool("haptics", v)
    var musicVol: Int
        get() = s.getLong("music_vol", 8).toInt()
        set(v) = s.putLong("music_vol", v.toLong())
    var sfxVol: Int
        get() = s.getLong("sfx_vol", 8).toInt()
        set(v) = s.putLong("sfx_vol", v.toLong())

    var skin: Int
        get() = s.getLong("skin", 0).toInt()
        set(v) = s.putLong("skin", v.toLong())
    fun skinOpen(k: Skin) = k.unlock == null || Achievements.all.firstOrNull { it.id == k.unlock }?.let { has(it) } == true

    fun has(a: Achievement) = s.getBool("ach_${a.id}", false)
    fun unlock(a: Achievement) = s.putBool("ach_${a.id}", true)
}

class Achievement(val id: String, val name: String, val desc: String, val check: (Game, Progress) -> Boolean)

object Achievements {
    private fun inRun(g: Game) = g.state == State.PLAY || g.state == State.DEAD || g.state == State.WON

    val all: List<Achievement> = listOf(
        Achievement("tutorial", "warmed up", "finish the tutorial") { _, p -> p.tutorialDone },
        Achievement("perfect10", "phase shift", "dash through 10 hazards in one run") { g, _ -> inRun(g) && g.stats.phased >= 10 },
        Achievement("combo32", "hair's breadth", "x16 combo of near misses and phase-throughs") { g, _ -> inRun(g) && g.stats.maxCombo >= 16 },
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
        Achievement("score10k", "five digits", "score 10,000 in one run (not on chill)") { g, _ -> inRun(g) && g.difficulty != Difficulty.CHILL && g.score >= 10_000 },
        Achievement("score50k", "big number", "score 50,000 in one run (not on chill)") { g, _ -> inRun(g) && g.difficulty != Difficulty.CHILL && g.score >= 50_000 },
        Achievement("near20", "close call", "20 near misses in one run") { g, _ -> inRun(g) && g.stats.nearMisses >= 20 },
        Achievement("boss1", "butchered", "beat the butcher") { _, p -> p.levelsCleared >= 4 },
        Achievement("boss2", "dethroned", "beat the swarm queen") { _, p -> p.levelsCleared >= 8 },
        Achievement("boss3", "deragaded", "beat the final boss") { _, p -> p.levelsCleared >= 12 },
        Achievement("hard", "no chill", "beat any level on hard") { _, p -> Levels.all.any { p.levelBeatenOn(it.id, Difficulty.HARD) } },
        Achievement("dashless", "who needs dashes", "beat a level without dashing once") { g, _ -> g.state == State.WON && g.kind == RunKind.LEVEL && g.stats.dashes == 0 },
        Achievement("daily", "daily driver", "play a daily challenge") { _, p -> p.dailiesPlayed >= 1 },
        Achievement("daily5", "regular", "play 5 daily challenges") { _, p -> p.dailiesPlayed >= 5 },
        Achievement("level1", "first steps", "beat level 1") { _, p -> p.levelsCleared >= 1 },
        Achievement("level6", "halfway", "beat level 6") { _, p -> p.levelsCleared >= 6 },
        Achievement("flawless", "flawless", "beat a level without getting hit") { _, p -> Levels.all.any { p.levelFlawless(it.id) } },
    )
}

/** glue between a run, saved progress, cheats and achievement popups. */
class Session(val game: Game, val progress: Progress, files: Files = MemFiles()) {
    /** your own levels from the creator, saved as json files */
    val levels = com.deragade.game.editor.LocalLevels(files)
    /** what a custom run was started from, to verify the saved level when you beat it */
    private var playing: com.deragade.game.editor.CustomLevel? = null
    /** set when a custom run ended in a win that verified the level */
    var justVerified = false
        private set
    class Toast(val title: String, val body: String) { var t = 0.0 }

    val toasts = ArrayDeque<Toast>()
    private var recorded = true
    var newBest = false
        private set

    val progressionOn get() = !game.cheats.any

    fun levelOpen(id: Int) = game.cheats.unlockAll || id <= progress.levelsCleared

    fun startEndless() { storyRun = false; prep(); game.startEndless(); recorded = false; newBest = false }
    fun startTutorial() { storyRun = false; prep(); game.startTutorial(); recorded = false; newBest = false }
    fun startCustom(l: com.deragade.game.editor.CustomLevel, from: Double = 0.0, practice: Boolean = false) {
        storyRun = false
        prep()
        playing = l
        justVerified = false
        game.startCustom(l, from, practice)
        recorded = false; newBest = false
    }

    fun startDaily() { storyRun = false; prep(); game.startDaily(today()); recorded = false; newBest = false }

    /** yyyymmdd, the daily seed */
    fun today(): Long {
        val d = java.time.LocalDate.now()
        return d.year * 10000L + d.monthValue * 100 + d.dayOfMonth
    }

    private fun prep() { game.difficulty = progress.difficulty; game.tierBoost = if (progress.difficulty == Difficulty.HARD) 1 else 0 }
    /** true while the current run is part of story mode */
    var storyRun = false
        private set

    fun startLevel(id: Int) {
        if (!levelOpen(id)) return
        storyRun = false
        prep(); game.startLevel(Levels.all[id]); recorded = false; newBest = false
    }

    /** story levels open one at a time, whatever the level list says */
    fun storyOpen(id: Int) = game.cheats.unlockAll || id <= progress.storyCleared
    fun startStoryLevel(id: Int) {
        if (id !in 0 until Story.size || !storyOpen(id)) return
        prep(); game.startLevel(Levels.all[id]); recorded = false; newBest = false
        storyRun = true
    }
    fun retry() {
        when (game.kind) {
            RunKind.ENDLESS -> startEndless()
            RunKind.TUTORIAL -> startTutorial()
            RunKind.LEVEL -> if (storyRun) startStoryLevel(game.level?.id ?: 0) else startLevel(game.level?.id ?: 0)
            RunKind.DAILY -> startDaily()
            RunKind.CUSTOM -> playing?.let { startCustom(it, game.customFrom, game.practice) }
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
            RunKind.CUSTOM -> {
                // beat it from the start, no practice, no cheats: it's verified and can go online
                val l = playing
                if (g.state == State.WON && !g.practice && l != null && l.onlineId.isEmpty()) {
                    val saved = levels.load(l.id)
                    if (saved != null && !saved.verified && levels.sameContent(saved, l)) {
                        saved.verified = true
                        levels.save(saved)
                        l.verified = true
                        justVerified = true
                    }
                }
            }
            RunKind.DAILY -> {
                progress.dailiesPlayed = progress.dailiesPlayed + 1
                if (g.score > progress.dailyBest(g.dailySeed)) { progress.setDailyBest(g.dailySeed, g.score); newBest = true }
            }
            RunKind.LEVEL -> {
                val l = g.level ?: return
                if (g.state == State.WON) {
                    if (storyRun && l.id + 1 > progress.storyCleared) progress.storyCleared = l.id + 1
                    if (l.id + 1 > progress.levelsCleared) progress.levelsCleared = l.id + 1
                    if (g.stats.hitsTaken == 0) progress.setLevelFlawless(l.id)
                    progress.setLevelBeatenOn(l.id, g.difficulty)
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

enum class Shape { DIAMOND, CIRCLE, TRIANGLE, STAR, SQUARE }

/** shard looks. [unlock] is an achievement id, null = always open. */
class Skin(val id: Int, val name: String, val color: Int, val shape: Shape, val unlock: String?)

object Skins {
    val all = listOf(
        Skin(0, "shard", 0xFFFFF27A.toInt(), Shape.DIAMOND, null),
        Skin(1, "mint", 0xFF7CFFB0.toInt(), Shape.DIAMOND, "tutorial"),
        Skin(2, "dot", 0xFF22E5FF.toInt(), Shape.CIRCLE, "perfect10"),
        Skin(3, "dart", 0xFFFF7A2E.toInt(), Shape.TRIANGLE, "level1"),
        Skin(4, "block", 0xFFB0A8FF.toInt(), Shape.SQUARE, "clean"),
        Skin(5, "star", 0xFFFFC23A.toInt(), Shape.STAR, "near20"),
        Skin(6, "blood", 0xFFFF2E4A.toInt(), Shape.TRIANGLE, "boss1"),
        Skin(7, "royal", 0xFFFFD700.toInt(), Shape.STAR, "boss2"),
        Skin(8, "void", 0xFFE040FF.toInt(), Shape.DIAMOND, "boss3"),
        Skin(9, "ice", 0xFFBFF6FF.toInt(), Shape.SQUARE, "thaw10"),
        Skin(10, "daily", 0xFF4AF2C8.toInt(), Shape.CIRCLE, "daily5"),
        Skin(11, "hardcore", 0xFFFFFFFF.toInt(), Shape.STAR, "hard"),
    )
}
