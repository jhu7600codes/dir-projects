package com.deragade.game.logic

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/** the music is the clock. beat keeps counting across tempo changes. */
interface BeatClock {
    val beat: Double
    val bpm: Double
    fun setTempo(bpm: Double, atBeat: Double, slow: Boolean = false)
}

enum class Fx { DASH, PERFECT, HIT, SLASH, DEATH, FREEZE, THAW, PICKUP, KILL, MODE, SHIELD_POP, START, WIN, BOMB, UNLOCK, CLICK }

fun interface FxSink { fun fx(e: Fx) }

enum class State { MENU, COUNTDOWN, PLAY, DEAD, WON }
enum class RunKind { ENDLESS, LEVEL, TUTORIAL }

/** anything switched on here turns progression off for the run. */
class Cheats {
    var invincible = false
    var slowWorld = false
    var freeShield = false
    var unlockAll = false
    var startMode = 0
    val any get() = invincible || slowWorld || freeShield || unlockAll || startMode > 0
}

class Game(private val clock: BeatClock, private val sink: FxSink = FxSink {}, seed: Long = System.nanoTime()) {
    companion object {
        const val MODE_BEATS = 64       // 16 bars per endless mode
        const val CARD_BEATS = 4        // title card, nothing spawns
        const val START_BPM = 140.0
        const val BPM_STEP = 8.0
        const val MENU_BPM = 118.0
        const val MAX_HEALTH = 4
        const val REGEN_BEATS = 32      // 8 bars clean = +1 segment
        const val PERFECT_WINDOW = 0.095 // seconds either side of a beat
        const val DASH_IFRAMES = 0.16
        const val DASH_SLIDE = 0.08
        const val DASH_DIST = 0.28      // a bit more than one lane
        const val SCAR_HEAL_BEATS = 16
        const val HIT_INVULN = 1.0
        const val FREEZE_TAPS = 4
        const val SLOW_FACTOR = 0.6
        const val CHEAT_SLOW = 0.75
    }

    var rng = Random(seed)
        private set
    var aspect = 1.5
        set(v) { field = v; player.y = player.y.coerceIn(player.r, v - player.r) }

    var state = State.MENU
    var kind = RunKind.ENDLESS
        private set
    var level: LevelDef? = null
        private set
    val cheats = Cheats()
    var stats = Stats()
        private set

    val player = Player()
    val hazards = ArrayList<Hazard>()
    val pickups = ArrayList<Pickup>()
    val bursts = ArrayList<Burst>()   // drained by the renderer

    // mode-owned state the renderer also reads
    var slasher: Slasher? = null
    val swarm = ArrayList<SwarmBit>()
    val infected = IntArray(LANES)        // 0 clean, 1 about to be infected, 2 infected
    var crown = false
    var jugWarnLane = -1
    var jugWarnUntil = 0.0
    var dark = false
    var mirrorDrag = false
    var flipY = false
    var dirX = 0.0          // last heading, dashes follow it
    var dirY = -1.0
    val decoys = ArrayList<Decoy>()
    var bombHolder = -2                   // -2 no bomb, -1 you, else decoy index
    var bombFuse = 0.0                    // beat it goes off
    var hint = ""                          // tutorial / level text

    var score = 0L
    var best = 0L
    var combo = 0
    var health = MAX_HEALTH
    var slashHits = 0
    var shield = false
    var magnet = 0
    var slowUntil = -1.0
    var shake = 0.0
    var hurtT = 0.0           // red flash on the shard after a hit
    var lastJudge = ""
    var judgeT = 0.0
    var deadT = 0.0
    var paused = false

    var mode: Mode? = null
    var modeIndex = 0
    var modeStart = 0.0
    var modeLen = MODE_BEATS
        private set
    var startBeat = 0.0
    var baseBpm = START_BPM
    private var lastBeat = 0
    private var lastHitBeat = 0.0
    private var lastSlashBeat = 0.0
    private var hitsThisMode = 0
    private val bag = ArrayList<Mode>()

    var curBeat = 0.0   // the whole beat being handled right now
        private set

    val beat get() = clock.beat
    val bpm get() = clock.bpm
    val modeBeat get() = beat - modeStart
    val cardShowing get() = state == State.PLAY && kind != RunKind.TUTORIAL && modeBeat < CARD_BEATS
    val countdown get() = if (state == State.COUNTDOWN) ceil(startBeat - beat).toInt() else 0
    val slow get() = beat < slowUntil
    val inRun get() = state == State.COUNTDOWN || state == State.PLAY
    val playerLane get() = laneOf(player.x)
    val totalModes get() = when (kind) {
        RunKind.LEVEL -> level?.segments?.size ?: 1
        else -> 0
    }
    /** 0..1 through the level, for the progress bar */
    val levelProgress: Double get() {
        val l = level ?: return 0.0
        if (kind != RunKind.LEVEL) return 0.0
        val total = l.segments.sumOf { it.bars * 4 }.toDouble()
        val done = l.segments.take(modeIndex).sumOf { it.bars * 4 } + modeBeat.coerceIn(0.0, modeLen.toDouble())
        return (done / total).coerceIn(0.0, 1.0)
    }

    private fun tempo(b: Double) = if (cheats.slowWorld) b * CHEAT_SLOW else b

    // ---------------------------------------------------------------- input

    /** a finger landed anywhere during a run. breaks ice. */
    fun tap() {
        if (state == State.PLAY && player.frozen) mash()
    }

    fun drag(dx0: Double, dy0: Double) {
        if (!inRun || paused) return
        if (player.frozen) return
        val dx = if (mirrorDrag) -dx0 else dx0
        val dy = if (flipY) -dy0 else dy0
        val len = hypot(dx, dy)
        if (len > 1e-5) {
            // smoothed heading, so a dash goes where you were actually heading
            val nx = dirX * 0.5 + dx / len * 0.5
            val ny = dirY * 0.5 + dy / len * 0.5
            val n = hypot(nx, ny)
            if (n > 1e-5) { dirX = nx / n; dirY = ny / n }
        }
        val p = player
        if (p.dashAnim < 1.0) {
            // keep steering mid-dash instead of cancelling it
            p.dashFrom += dx; p.dashTo = (p.dashTo + dx).coerceIn(p.r, 1 - p.r)
            p.dashFromY += dy; p.dashToY = (p.dashToY + dy).coerceIn(p.r, aspect - p.r)
            stats.dragDist += len
            return
        }
        val ox = p.x; val oy = p.y
        p.x = (p.x + dx).coerceIn(p.r, 1 - p.r)
        p.y = (p.y + dy).coerceIn(p.r, aspect - p.r)
        stats.dragDist += hypot(p.x - ox, p.y - oy)
    }

    /** burst along the direction you're moving. */
    fun dash() {
        if (!inRun || paused) return
        if (player.frozen) { mash(); return }
        val p = player
        p.dashFrom = p.x; p.dashFromY = p.y
        p.dashTo = (p.x + dirX * DASH_DIST).coerceIn(p.r, 1 - p.r)
        p.dashToY = (p.y + dirY * DASH_DIST).coerceIn(p.r, aspect - p.r)
        p.dashAnim = 0.0
        player.iframes = DASH_IFRAMES
        if (state != State.PLAY) return
        stats.dashes++
        if (magnet > 0 || onBeat()) {
            if (magnet > 0) magnet--
            combo = min(combo + 1, 64)
            stats.perfects++
            stats.maxCombo = max(stats.maxCombo, combo)
            score += 20L * combo
            lastJudge = "perfect"
            judgeT = 0.4
            sink.fx(Fx.PERFECT)
        } else {
            combo = 0
            lastJudge = ""
            sink.fx(Fx.DASH)
        }
    }

    fun onBeat(): Boolean = beatOffsetSec() <= PERFECT_WINDOW

    fun beatOffsetSec(): Double {
        val b = beat
        return abs(b - b.roundToInt()) * 60.0 / bpm
    }

    private fun mash() {
        player.frozenTaps--
        bursts += Burst(player.x, player.y, 0xFFBFF6FF.toInt(), 6, 0.4)
        if (player.frozenTaps <= 0) {
            player.frozenTaps = 0
            player.invuln = 0.4
            stats.thaws++
            sink.fx(Fx.THAW)
        }
    }

    // ---------------------------------------------------------------- flow

    fun startEndless() = startRun(RunKind.ENDLESS, null, System.nanoTime())
    fun startLevel(l: LevelDef) = startRun(RunKind.LEVEL, l, l.seed)
    fun startTutorial() = startRun(RunKind.TUTORIAL, null, 1L)

    private fun clearField() {
        mode?.end(this)
        mode = null
        hazards.clear(); pickups.clear(); swarm.clear(); decoys.clear()
        infected.fill(0)
        slasher = null; crown = false; jugWarnLane = -1
        dark = false; mirrorDrag = false; flipY = false
        bombHolder = -2; hint = ""
    }

    private fun startRun(k: RunKind, l: LevelDef?, seed: Long) {
        clearField()
        kind = k
        level = l
        rng = Random(seed)
        stats = Stats()
        player.x = 0.5; player.y = aspect * 0.8
        player.dashAnim = 1.0
        dirX = 0.0; dirY = -1.0
        player.iframes = 0.0; player.invuln = 0.0; player.frozenTaps = 0
        score = 0; combo = 0; health = MAX_HEALTH; slashHits = 0
        shield = false; magnet = 0; slowUntil = -1.0; shake = 0.0; hurtT = 0.0
        paused = false
        bag.clear()
        modeIndex = if (k == RunKind.ENDLESS) cheats.startMode else 0
        baseBpm = bpmFor(modeIndex)
        // one bar of count-in on the next bar line
        startBeat = floor(beat / 4.0) * 4.0 + 8.0
        clock.setTempo(tempo(baseBpm), startBeat - 4.0)
        lastBeat = floor(beat).toInt()
        state = State.COUNTDOWN
        sink.fx(Fx.START)
    }

    /** leave a run (or the results screen) back to the menus. */
    fun quit() {
        clearField()
        state = State.MENU
        paused = false
        clock.setTempo(MENU_BPM, ceil(beat) + 1.0)
    }

    private fun bpmFor(index: Int): Double = when (kind) {
        RunKind.ENDLESS -> START_BPM + BPM_STEP * index
        RunKind.LEVEL -> (level?.bpm ?: START_BPM) + (level?.bpmStep ?: 0.0) * index
        RunKind.TUTORIAL -> 116.0
    }

    private fun lenFor(index: Int): Int = when (kind) {
        RunKind.ENDLESS -> MODE_BEATS
        RunKind.LEVEL -> (level?.segments?.getOrNull(index)?.bars ?: 16) * 4
        RunKind.TUTORIAL -> 1_000_000
    }

    private fun nextMode(): Mode {
        when (kind) {
            RunKind.TUTORIAL -> return TutorialMode()
            RunKind.LEVEL -> return level!!.segments[modeIndex].make()
            RunKind.ENDLESS -> {}
        }
        if (modeIndex % 5 == 4) {
            val pool = Modes.basic().shuffled(rng)
            return ChaosMode(pool[0], pool[1])
        }
        if (bag.isEmpty()) bag += Modes.basic().shuffled(rng)
        return bag.removeAt(0)
    }

    private fun beginMode(at: Double) {
        mode?.end(this)
        val m = nextMode()
        mode = m
        modeStart = at
        modeLen = lenFor(modeIndex)
        slashHits = 0
        hitsThisMode = 0
        if (cheats.freeShield) shield = true
        stats.maxBpm = max(stats.maxBpm, bpm)
        m.start(this)
        if (kind != RunKind.TUTORIAL) { shake += 6.0; sink.fx(Fx.MODE) }
    }

    private fun clearMode() {
        val m = mode ?: return
        stats.modesCleared++
        stats.cleared += m.names
        if (hitsThisMode == 0) { stats.cleanModes++; stats.clearedClean += m.names }
        score += 500L * (modeIndex + 1)
    }

    fun win() {
        if (state != State.PLAY) return
        mode?.end(this)
        mode = null
        state = State.WON
        deadT = 0.0
        hazards.clear()
        bursts += Burst(player.x, player.y, 0xFFFFF27A.toInt(), 60, 1.4)
        if (score > best && kind == RunKind.ENDLESS) best = score
        sink.fx(Fx.WIN)
        clock.setTempo(MENU_BPM, ceil(beat) + 1.0)
    }

    fun die() {
        if (state != State.PLAY) return
        state = State.DEAD
        deadT = 0.0
        shake = 20.0
        bursts += Burst(player.x, player.y, 0xFFFF2E6E.toInt(), 60, 1.4)
        if (score > best && kind == RunKind.ENDLESS) best = score
        sink.fx(Fx.DEATH)
        clock.setTempo(MENU_BPM, ceil(beat) + 1.0)
        mode?.end(this)
        mode = null
    }

    // ---------------------------------------------------------------- damage

    fun damage(kind: Kind) {
        if (state != State.PLAY || player.safe) return
        if (cheats.invincible) { player.invuln = 0.3; hurtT = 0.2; return }
        val tutorial = this.kind == RunKind.TUTORIAL
        when (kind) {
            Kind.ICE -> {
                if (shield) { popShield(); return }
                if (!player.frozen) {
                    player.frozenTaps = FREEZE_TAPS
                    player.invuln = 0.25
                    bursts += Burst(player.x, player.y, 0xFF9FE8FF.toInt(), 16, 0.6)
                    sink.fx(Fx.FREEZE)
                }
                return
            }
            Kind.SLASH -> {
                // a shield only saves you from the first slash
                if (shield && slashHits == 0) { popShield(); return }
                slashHits++
                lastSlashBeat = beat
                hitsThisMode++
                stats.hitsTaken++
                player.invuln = HIT_INVULN
                combo = 0
                shake = 14.0
                hurtT = 0.6
                bursts += Burst(player.x, player.y, 0xFFFF2E6E.toInt(), 30, 1.0)
                sink.fx(Fx.SLASH)
                if (slashHits >= 2 && !tutorial) die()
                return
            }
            else -> {
                if (shield) { popShield(); return }
                health--
                if (tutorial) health = max(1, health)
                hitsThisMode++
                stats.hitsTaken++
                combo = 0
                player.invuln = HIT_INVULN
                lastHitBeat = beat
                shake = 10.0
                hurtT = 0.5
                bursts += Burst(player.x, player.y, 0xFFFF2E6E.toInt(), 24, 0.9)
                sink.fx(Fx.HIT)
                if (health <= 0) die()
            }
        }
    }

    fun fxKill() = sink.fx(Fx.KILL)
    fun fx(e: Fx) = sink.fx(e)

    private fun popShield() {
        shield = false
        player.invuln = 0.6
        bursts += Burst(player.x, player.y, 0xFF22E5FF.toInt(), 24, 0.8)
        sink.fx(Fx.SHIELD_POP)
    }

    // ---------------------------------------------------------------- spawn helpers for modes

    fun dropBlock(lane: Int = rng.nextInt(LANES), beatsToCross: Double = 2.0, size: Double = 0.12) {
        val x = laneX(lane) - size / 2
        hazards += Box(x, size, size, beat, (aspect + size) / beatsToCross)
    }

    fun dropBar(gapLane: Int, beatsToCross: Double = 2.5) {
        val h = 0.035
        val speed = (aspect + h) / beatsToCross
        val l = gapLane * LANE_W
        if (gapLane > 0) hazards += Box(0.0, l, h, beat, speed)
        if (gapLane < LANES - 1) hazards += Box(l + LANE_W, 1.0 - l - LANE_W, h, beat, speed)
    }

    /** column that goes live exactly [inBeats] after the current whole beat. */
    fun beam(lane: Int, inBeats: Double, length: Double = 0.5, kind: Kind = Kind.NORMAL) {
        val start = curBeat + inBeats
        hazards += Beam(lane, start, start + length, inBeats, kind)
    }

    fun spawnPickup(t: Power, x: Double = laneX(rng.nextInt(LANES)), y: Double = aspect * (0.35 + rng.nextDouble() * 0.45), life: Double = 8.0) {
        pickups += Pickup(t, x, y, beat, life)
    }

    // ---------------------------------------------------------------- tick

    fun update(dt: Double) {
        shake = (shake - dt * 40).coerceAtLeast(0.0)
        judgeT = (judgeT - dt).coerceAtLeast(0.0)
        hurtT = (hurtT - dt).coerceAtLeast(0.0)
        if (state == State.DEAD || state == State.WON) { deadT += dt; return }
        if (state == State.MENU || paused) return

        val p = player
        p.iframes = (p.iframes - dt).coerceAtLeast(0.0)
        p.invuln = (p.invuln - dt).coerceAtLeast(0.0)
        if (p.dashAnim < 1.0) {
            p.dashAnim = min(1.0, p.dashAnim + dt / DASH_SLIDE)
            val e = 1 - (1 - p.dashAnim) * (1 - p.dashAnim)
            p.x = p.dashFrom + (p.dashTo - p.dashFrom) * e
            p.y = p.dashFromY + (p.dashToY - p.dashFromY) * e
        }

        if (state == State.COUNTDOWN) {
            if (beat >= startBeat) {
                state = State.PLAY
                lastBeat = floor(startBeat).toInt() - 1
                lastHitBeat = startBeat
                beginMode(startBeat)
            } else return
        }

        // whole beats crossed this frame
        val nowBeat = floor(beat).toInt()
        while (lastBeat < nowBeat && state == State.PLAY) {
            lastBeat++
            curBeat = lastBeat.toDouble()
            onWholeBeat(lastBeat)
        }
        if (state != State.PLAY) return

        mode?.update(this, dt)
        if (state != State.PLAY) return

        val b = beat
        for (h in hazards) {
            if (h.hits(p.x, p.y, p.r, b)) { damage(h.kind); if (state != State.PLAY) return }
        }
        hazards.removeAll { it.gone(b, aspect) }

        val it = pickups.iterator()
        while (it.hasNext()) {
            val k = it.next()
            if (b > k.spawn + k.life) { it.remove(); continue }
            if (hypot(k.x - p.x, k.y - p.y) < p.r + 0.035) {
                it.remove()
                collect(k)
            }
        }

        if (b - lastHitBeat > REGEN_BEATS && health < MAX_HEALTH) {
            health++
            lastHitBeat = b
            bursts += Burst(p.x, p.y, 0xFF7CFF9B.toInt(), 14, 0.5)
        }
    }

    private fun onWholeBeat(b: Int) {
        val mb = b - modeStart.toInt()
        val isLast = kind == RunKind.LEVEL && modeIndex >= totalModes - 1
        // queue the next tempo a bar before the switch so the synth is ready
        if (mb == modeLen - 4 && !isLast) {
            clock.setTempo(tempo(bpmFor(modeIndex + 1)), modeStart + modeLen)
        }
        if (mb >= modeLen) {
            clearMode()
            if (isLast) { win(); return }
            modeIndex++
            baseBpm = bpmFor(modeIndex)
            beginMode(modeStart + modeLen)
            return
        }
        score += 5L * (modeIndex + 1)
        if (slowUntil > 0 && b.toDouble() >= slowUntil) slowUntil = -1.0
        if (slashHits > 0 && b - lastSlashBeat >= SCAR_HEAL_BEATS) {
            slashHits--
            lastSlashBeat = b.toDouble()
            bursts += Burst(player.x, player.y, 0xFF7CFF9B.toInt(), 10, 0.4)
        }
        val card = if (kind == RunKind.TUTORIAL) 0 else CARD_BEATS
        if (mb >= card) {
            mode?.onBeat(this, mb)
            if (kind != RunKind.TUTORIAL && mb % 16 == 8 && mb < modeLen - 16) spawnPower()
        }
    }

    private fun spawnPower() {
        val t = when (rng.nextInt(3)) { 0 -> Power.SHIELD; 1 -> Power.SLOWMO; else -> Power.MAGNET }
        spawnPickup(t)
    }

    private fun collect(k: Pickup) {
        sink.fx(Fx.PICKUP)
        bursts += Burst(k.x, k.y, 0xFFFFF27A.toInt(), 18, 0.6)
        score += 50
        if (k.type != Power.CURE) stats.powerups++
        when (k.type) {
            Power.SHIELD -> shield = true
            Power.MAGNET -> magnet = 8
            Power.SLOWMO -> {
                val at = ceil(beat)
                slowUntil = at + 4.0
                clock.setTempo(tempo(baseBpm) * SLOW_FACTOR, at, slow = true)
                clock.setTempo(tempo(baseBpm), at + 4.0)
            }
            Power.CURE -> {
                val lane = laneOf(k.x)
                infected[lane] = 0
                bursts += Burst(k.x, k.y, 0xFF7CFF9B.toInt(), 30, 1.0)
            }
        }
    }
}
