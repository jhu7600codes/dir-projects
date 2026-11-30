package com.deragade.game.logic

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/** the music is the clock. beat keeps counting across tempo changes. */
interface BeatClock {
    val beat: Double
    val bpm: Double
    fun setTempo(bpm: Double, atBeat: Double, slow: Boolean = false)
}

enum class Fx { DASH, PERFECT, HIT, SLASH, DEATH, FREEZE, THAW, PICKUP, KILL, MODE, SHIELD_POP, START }

fun interface FxSink { fun fx(e: Fx) }

enum class State { MENU, COUNTDOWN, PLAY, DEAD }

class Game(private val clock: BeatClock, private val sink: FxSink = FxSink {}, seed: Long = System.nanoTime()) {
    companion object {
        const val MODE_BEATS = 64       // 16 bars per mode
        const val CARD_BEATS = 4        // title card, nothing spawns
        const val START_BPM = 140.0
        const val BPM_STEP = 8.0
        const val MAX_HEALTH = 4
        const val REGEN_BEATS = 32      // 8 bars clean = +1 segment
        const val PERFECT_WINDOW = 0.095 // seconds either side of a beat
        const val DASH_IFRAMES = 0.16
        const val DASH_SLIDE = 0.07
        const val HIT_INVULN = 1.0
        const val FREEZE_TAPS = 4
        const val SLOW_FACTOR = 0.6
    }

    val rng = Random(seed)
    var aspect = 1.5
        set(v) { field = v; player.y = player.y.coerceIn(player.r, v - player.r) }

    var state = State.MENU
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

    var score = 0L
    var best = 0L
    var combo = 0
    var health = MAX_HEALTH
    var slashHits = 0
    var shield = false
    var magnet = 0
    var slowUntil = -1.0
    var shake = 0.0
    var lastJudge = ""        // "perfect" / "" for the popup
    var judgeT = 0.0
    var deadT = 0.0

    var mode: Mode? = null
    var modeIndex = 0
    var modeStart = 0.0
    var startBeat = 0.0
    var baseBpm = START_BPM
    private var lastBeat = 0
    var curBeat = 0.0   // the whole beat being handled right now
        private set
    private var lastHitBeat = 0.0
    private val bag = ArrayList<Mode>()

    val beat get() = clock.beat
    val bpm get() = clock.bpm
    val modeBeat get() = beat - modeStart
    val cardShowing get() = state == State.PLAY && modeBeat < CARD_BEATS
    val countdown get() = if (state == State.COUNTDOWN) ceil(startBeat - beat).toInt() else 0
    val slow get() = beat < slowUntil

    // ---------------------------------------------------------------- input

    /** any finger down anywhere. starts runs, breaks ice. */
    fun tap() {
        when (state) {
            State.MENU -> start()
            State.DEAD -> if (deadT > 0.8) start()
            else -> if (player.frozen) mash()
        }
    }

    fun drag(dx: Double, dy: Double) {
        if (state != State.PLAY && state != State.COUNTDOWN) return
        if (player.frozen) return
        player.x = (player.x + dx).coerceIn(player.r, 1 - player.r)
        player.y = (player.y + dy).coerceIn(player.r, aspect - player.r)
        player.dashTo = player.x
        player.dashAnim = 1.0
    }

    fun dash(lane: Int) {
        if (state != State.PLAY && state != State.COUNTDOWN) { tap(); return }
        if (player.frozen) { mash(); return }
        player.dashFrom = player.x
        player.dashTo = laneX(lane.coerceIn(0, LANES - 1))
        player.dashAnim = 0.0
        player.iframes = DASH_IFRAMES
        if (state != State.PLAY) return
        if (magnet > 0 || onBeat()) {
            if (magnet > 0) magnet--
            combo = min(combo + 1, 64)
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
            sink.fx(Fx.THAW)
        }
    }

    // ---------------------------------------------------------------- flow

    fun start() {
        hazards.clear(); pickups.clear(); swarm.clear()
        infected.fill(0)
        slasher = null; crown = false; jugWarnLane = -1
        player.x = 0.5; player.y = aspect * 0.8
        player.dashTo = 0.5; player.dashAnim = 1.0
        player.iframes = 0.0; player.invuln = 0.0; player.frozenTaps = 0
        score = 0; combo = 0; health = MAX_HEALTH; slashHits = 0
        shield = false; magnet = 0; slowUntil = -1.0; shake = 0.0
        modeIndex = 0; mode = null; bag.clear()
        baseBpm = START_BPM
        // one bar of count-in on the next bar line
        startBeat = floor(beat / 4.0) * 4.0 + 8.0
        clock.setTempo(baseBpm, startBeat - 4.0)
        lastBeat = floor(beat).toInt()
        state = State.COUNTDOWN
        sink.fx(Fx.START)
    }

    private fun nextMode(): Mode {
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
        slashHits = 0
        m.start(this)
        shake += 6.0
        sink.fx(Fx.MODE)
    }

    fun die() {
        if (state != State.PLAY) return
        state = State.DEAD
        deadT = 0.0
        shake = 20.0
        bursts += Burst(player.x, player.y, 0xFFFF2E6E.toInt(), 60, 1.4)
        if (score > best) best = score
        sink.fx(Fx.DEATH)
        clock.setTempo(120.0, ceil(beat) + 1.0)
        mode?.end(this)
        mode = null
    }

    // ---------------------------------------------------------------- damage

    fun damage(kind: Kind) {
        if (state != State.PLAY || player.safe) return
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
                player.invuln = HIT_INVULN
                combo = 0
                shake = 14.0
                bursts += Burst(player.x, player.y, 0xFFFF2E6E.toInt(), 30, 1.0)
                sink.fx(Fx.SLASH)
                if (slashHits >= 2) die()
                return
            }
            else -> {
                if (shield) { popShield(); return }
                health--
                combo = 0
                player.invuln = HIT_INVULN
                lastHitBeat = beat
                shake = 10.0
                bursts += Burst(player.x, player.y, 0xFFFF2E6E.toInt(), 24, 0.9)
                sink.fx(Fx.HIT)
                if (health <= 0) die()
            }
        }
    }

    fun fxKill() = sink.fx(Fx.KILL)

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

    val playerLane get() = laneOf(player.x)

    // ---------------------------------------------------------------- tick

    fun update(dt: Double) {
        shake = (shake - dt * 40).coerceAtLeast(0.0)
        judgeT = (judgeT - dt).coerceAtLeast(0.0)
        if (state == State.DEAD) { deadT += dt; return }
        if (state == State.MENU) return

        val p = player
        p.iframes = (p.iframes - dt).coerceAtLeast(0.0)
        p.invuln = (p.invuln - dt).coerceAtLeast(0.0)
        if (p.dashAnim < 1.0) {
            p.dashAnim = min(1.0, p.dashAnim + dt / DASH_SLIDE)
            val e = 1 - (1 - p.dashAnim) * (1 - p.dashAnim)
            p.x = p.dashFrom + (p.dashTo - p.dashFrom) * e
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

        if (state == State.PLAY && b - lastHitBeat > REGEN_BEATS && health < MAX_HEALTH) {
            health++
            lastHitBeat = b
            bursts += Burst(p.x, p.y, 0xFF7CFF9B.toInt(), 14, 0.5)
        }
    }

    private fun onWholeBeat(b: Int) {
        val mb = b - modeStart.toInt()
        // queue the next tempo a bar before the switch so the synth is ready
        if (mb == MODE_BEATS - 4) {
            clock.setTempo(baseBpm + BPM_STEP, modeStart + MODE_BEATS)
        }
        if (mb >= MODE_BEATS) {
            score += 500L * (modeIndex + 1)
            modeIndex++
            baseBpm += BPM_STEP
            beginMode(modeStart + MODE_BEATS)
            return
        }
        score += 5L * (modeIndex + 1)
        if (slowUntil > 0 && b.toDouble() >= slowUntil) {
            slowUntil = -1.0
        }
        if (mb >= CARD_BEATS) {
            mode?.onBeat(this, mb)
            if (mb % 16 == 8 && mb < MODE_BEATS - 16) spawnPower()
        }
    }

    private fun spawnPower() {
        val t = when (rng.nextInt(3)) { 0 -> Power.SHIELD; 1 -> Power.SLOWMO; else -> Power.MAGNET }
        val lane = rng.nextInt(LANES)
        pickups += Pickup(t, laneX(lane), aspect * (0.35 + rng.nextDouble() * 0.45), beat)
    }

    private fun collect(k: Pickup) {
        sink.fx(Fx.PICKUP)
        bursts += Burst(k.x, k.y, 0xFFFFF27A.toInt(), 18, 0.6)
        score += 50
        when (k.type) {
            Power.SHIELD -> shield = true
            Power.MAGNET -> magnet = 8
            Power.SLOWMO -> {
                val at = ceil(beat)
                slowUntil = at + 4.0
                clock.setTempo(baseBpm * SLOW_FACTOR, at, slow = true)
                clock.setTempo(baseBpm, at + 4.0)
            }
            Power.CURE -> {
                val lane = laneOf(k.x)
                infected[lane] = 0
                bursts += Burst(k.x, k.y, 0xFF7CFF9B.toInt(), 30, 1.0)
            }
        }
    }
}
