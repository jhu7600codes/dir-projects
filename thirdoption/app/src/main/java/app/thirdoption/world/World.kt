package app.thirdoption.world

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.thirdoption.data.Phase
import app.thirdoption.data.ThirdCard
import app.thirdoption.data.ai.randomLines
import app.thirdoption.data.genericCards
import app.thirdoption.data.phaseOf
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.random.Random

// the world is 10 x 18 units. the house is the top 11, the yard is the rest.
const val WORLD_W = 10f
const val WORLD_H = 18f
const val WALL_Y = 11f
const val DOOR_X = 5f
const val GOAL = 12
private const val MINUTES_PER_SECOND = 3f
private const val SPEED = 3f
private const val REACH = 1.3f

// everything in the world you can use. each one has its normal options and the third one.
enum class Spot(
    val label: String,
    val x: Float,
    val y: Float,
    val title: String,
    val normals: List<String>,
    val third: String,
) {
    BED("bed", 1.3f, 1.7f, "sleep with a", listOf("pillow", "blanket"), "tirak"),
    LAMP("lamp", 3.9f, 1.0f, "turn the lamp", listOf("on", "off"), "gran"),
    CAMERA("camera", 1.0f, 4.2f, "take a", listOf("photo", "video"), "cerio"),
    WINDOW("window", 5.0f, 0.45f, "wait for", listOf("day", "night"), "trian"),
    PC("pc case", 6.0f, 1.0f, "upgrade the cpu to", listOf("intel", "amd"), "ferix"),
    DESK("desk", 7.5f, 1.8f, "work on the", listOf("phone", "computer"), "grien"),
    ROUTER("router", 9.4f, 0.7f, "connect with", listOf("wifi", "mobile data"), "kwenk"),
    INPUT("drawer", 9.1f, 2.7f, "work with a", listOf("keyboard", "mouse"), "diord"),
    ARCADE("arcade", 9.1f, 4.3f, "play", listOf("geometry dash", "impossible game"), "trinadr"),
    POT("soup", 1.2f, 6.6f, "have soup by", listOf("eating", "drinking"), "morke"),
    DRAWER("utensils", 2.8f, 6.0f, "pick up a", listOf("spoon", "fork", "knife"), "spordge"),
    TABLE("furniture", 5.0f, 7.6f, "sit on the", listOf("chair", "table"), "crade"),
    HOMEWORK("homework", 6.8f, 7.9f, "make the homework", listOf("solved", "unsolved"), "cksed"),
    RADIATOR("radiator", 9.4f, 7.0f, "set the radiator to", listOf("hot", "cold"), "pord"),
    BOX("cat and box", 7.6f, 9.6f, "put the cat", listOf("on", "under", "next to", "behind", "in", "out", "over"), "gor"),
    CALENDAR("calendar", 0.5f, 9.8f, "look at", listOf("today", "tomorrow"), "centeday"),
    DOOR("door", 5.0f, 10.8f, "make the door", listOf("open", "closed"), "kralked"),
    ATM("atm", 8.8f, 13.2f, "do a", listOf("deposit", "withdraw"), "pleccative"),
}

class Mob(x: Float, y: Float) {
    var x by mutableFloatStateOf(x)
    var y by mutableFloatStateOf(y)
    var tx = x
    var ty = y
}

val weekNames = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun", "centeday")
val monthNames = listOf(
    "january", "february", "march", "april", "may", "june", "july", "august",
    "september", "wertember", "october", "november", "december",
)

private val callers = listOf("unknown (probably)", "mom (2)", "your fridge", "the dirf", "you, from wertember", "nobody, loudly")

private val granWarnings = listOf(
    "you touched the gran lamp. it remembers.",
    "please do not.",
    "the lamp is slightly more gran now.",
    "stop.",
    "...",
)

class World {
    var px by mutableFloatStateOf(2.6f)
    var py by mutableFloatStateOf(2.8f)
    var tx = 2.6f
    var ty = 2.8f

    var clock by mutableFloatStateOf(13 * 60f) // game minutes since mon 1 january, year 1
    var hunger by mutableFloatStateOf(0.8f)    // 1 = full
    var energy by mutableFloatStateOf(0.9f)
    var warmth by mutableFloatStateOf(0.8f)
    var coins by mutableIntStateOf(6)
    var bank by mutableIntStateOf(0)
    var plecc by mutableIntStateOf(0)
    val found = mutableStateListOf<String>()

    var lamp by mutableStateOf("off")
    var door by mutableStateOf("closed")
    var router by mutableStateOf("wifi")
    var cpu by mutableStateOf("intel")
    var input by mutableStateOf("keyboard")
    var utensil by mutableStateOf("spoon")
    var furniture by mutableStateOf("chair")
    var cat by mutableStateOf("next to")
    var catX by mutableFloatStateOf(8f)
    var catY by mutableFloatStateOf(9.6f)
    var homework by mutableStateOf("unsolved")
    var radiator by mutableStateOf("cold")
    var cerio by mutableStateOf(false)
    var cerioT by mutableFloatStateOf(0f)
    var granTouches = 0

    var thought by mutableStateOf("you live here. everything has two options. and a third one.")
    var calling by mutableStateOf<String?>(null)
    var stranger by mutableStateOf<ThirdCard?>(null)
    var ended by mutableStateOf(false)
    var showEnding by mutableStateOf(false)

    val fox = Mob(2f, 14f)
    val wolf = Mob(7f, 16f)
    val dirf = Mob(5f, 16.6f)
    var greenX by mutableFloatStateOf(0f)
    var greenY by mutableFloatStateOf(0f)
    var greenLeft by mutableFloatStateOf(0f)
    var anim by mutableFloatStateOf(0f) // real seconds, for things that wobble

    var loaded = false
    private var callIn = 150f
    private var strangerIn = 120f
    private var greenIn = 8f
    private var wasNearRadiator = false

    val hour get() = ((clock % 1440f) / 60f).toInt()
    val phase: Phase get() = phaseOf(hour)
    val outside get() = py > WALL_Y
    val dirfReady get() = found.size >= GOAL && phase == Phase.TRIAN

    val near: Spot?
        get() = Spot.entries.map { it to hypot(it.x - px, it.y - py) }
            .filter { it.second <= REACH }.minByOrNull { it.second }?.first

    fun clockText(): String {
        val m = (clock % 1440f).toInt()
        return "%02d:%02d".format(m / 60, m % 60)
    }

    fun dateText(at: Float = clock): String {
        val day = (at / 1440f).toInt()
        val dom = day % 32 + 1
        val month = monthNames[(day / 32) % 13]
        val year = day / (32 * 13) + 1
        val wd = weekNames[day % 8]
        return if (dom == 32) "$wd, centeday (the 32nd) of $month, year $year" else "$wd $dom $month, year $year"
    }

    fun current(spot: Spot): String = when (spot) {
        Spot.LAMP -> "the lamp is $lamp"
        Spot.PC -> "cpu: $cpu"
        Spot.ROUTER -> "connected with $router"
        Spot.INPUT -> "working with a $input"
        Spot.DRAWER -> "holding a $utensil"
        Spot.TABLE -> "the furniture is a $furniture"
        Spot.HOMEWORK -> "the homework is $homework"
        Spot.RADIATOR -> "the radiator is $radiator"
        Spot.BOX -> "the cat is $cat the box"
        Spot.DOOR -> "the door is $door"
        Spot.ATM -> "in the atm: $bank coins"
        Spot.POT -> "soup costs 2 coins. you hold a $utensil"
        Spot.DESK -> "router: $router, cpu: $cpu, input: $input"
        Spot.ARCADE -> "1 coin per game"
        Spot.CALENDAR -> dateText()
        Spot.WINDOW -> "it is ${phase.name.lowercase()}"
        else -> ""
    }

    // ---- the loop ----

    fun tick(dt: Float) {
        move(dt)
        val dm = dt * MINUTES_PER_SECOND
        clock += dm
        hunger -= dm / 1300f
        energy -= dm / 1700f

        val nearRadiator = hypot(Spot.RADIATOR.x - px, Spot.RADIATOR.y - py) < 1.5f
        warmth += when {
            radiator == "pord" && nearRadiator -> dm / 40f
            radiator == "hot" && !outside -> dm / 300f
            outside && phase != Phase.DAY -> -dm / 250f
            outside -> -dm / 1500f
            lamp == "on" -> dm / 1200f
            lamp == "gran" -> -dm / 500f
            else -> -dm / 2500f
        }
        if (radiator == "pord" && wasNearRadiator && !nearRadiator) {
            warmth -= 0.2f
            thought = "you stepped away from the radiator. it went cold the moment you left."
        }
        wasNearRadiator = nearRadiator
        clampStats()
        when {
            hunger <= 0f -> faint("hunger")
            energy <= 0f -> faint("being tired")
            warmth <= 0f -> faint("the cold")
        }

        animals(dt)
        if (cat == "gor" && hypot(catX - px, catY - py) < 1.8f) teleportCat()
        if (cerio && hypot(2.5f - px, 0.3f - py) > 3f) cerioT += dt * 0.3f

        callIn -= dm
        if (callIn <= 0f) { calling = callers.random(); callIn = Random.nextInt(180, 420).toFloat() }
        if (outside) {
            strangerIn -= dm
            if (strangerIn <= 0f) { stranger = genericCards.random(); strangerIn = Random.nextInt(200, 480).toFloat() }
        }
        greenLeft -= dt
        if (phase == Phase.TRIAN) {
            greenIn -= dt
            if (greenIn <= 0f) {
                greenX = 0.8f + Random.nextFloat() * (WORLD_W - 1.6f)
                greenY = 0.8f + Random.nextFloat() * (WORLD_H - 1.6f)
                greenLeft = 0.8f
                greenIn = 5f + Random.nextFloat() * 9f
            }
        }
    }

    private fun move(dt: Float) {
        val dx = tx - px
        val dy = ty - py
        val d = hypot(dx, dy)
        if (d < 0.02f) return
        // a kralked door lets you through, but only slowly
        val slow = if (door == "kralked" && abs(py - WALL_Y) < 0.8f) 0.3f else 1f
        val side = if (py < WALL_Y) WALL_Y - 0.25f else WALL_Y + 0.25f
        val targetAcross = (py < WALL_Y) != (ty < WALL_Y)
        if (targetAcross && door != "closed" && abs(px - DOOR_X) > 0.45f && abs(py - WALL_Y) < 0.4f) {
            // heading through the wall: slide along it to the doorway first
            val reach = SPEED * slow * dt
            px += (DOOR_X - px).coerceIn(-reach, reach)
            py = side
            return
        }
        val step = min(d, SPEED * slow * dt)
        val nx = px + dx / d * step
        var ny = py + dy / d * step
        val crossing = (py < WALL_Y) != (ny < WALL_Y)
        if (crossing && (abs(nx - DOOR_X) > 0.55f || door == "closed")) {
            ny = side
            if (door == "closed") { tx = nx; ty = ny; thought = "the door is closed." }
        }
        px = nx.coerceIn(0.3f, WORLD_W - 0.3f)
        py = ny.coerceIn(0.3f, WORLD_H - 0.3f)
    }

    private fun animals(dt: Float) {
        wander(fox, 1.2f, dt)
        wander(wolf, 0.9f, dt)
        val dd = hypot(dirf.x - px, dirf.y - py)
        when {
            dirfReady -> if (dd < 0.8f && !ended) {
                ended = true
                showEnding = true
                thought = "you understand the dirf. you will never be able to explain it."
            }
            outside && dd < 3f && dd > 0.01f -> {
                val nx = (dirf.x + (dirf.x - px) / dd * 3.6f * dt).coerceIn(0.6f, WORLD_W - 0.6f)
                val ny = (dirf.y + (dirf.y - py) / dd * 3.6f * dt).coerceIn(WALL_Y + 0.8f, WORLD_H - 0.5f)
                dirf.x = nx; dirf.y = ny; dirf.tx = nx; dirf.ty = ny
                if (dd < 1.1f) {
                    // cornered. it was never there.
                    dirf.x = (WORLD_W - px).coerceIn(0.6f, WORLD_W - 0.6f)
                    dirf.y = if (py > 14.5f) WALL_Y + 1.5f else WORLD_H - 1f
                    dirf.tx = dirf.x; dirf.ty = dirf.y
                    thought = "the dirf was never there. it is over there."
                }
            }
            else -> wander(dirf, 0.5f, dt)
        }
    }

    private fun wander(m: Mob, speed: Float, dt: Float) {
        if (hypot(m.tx - m.x, m.ty - m.y) < 0.1f || Random.nextFloat() < dt * 0.15f) {
            m.tx = 0.8f + Random.nextFloat() * (WORLD_W - 1.6f)
            m.ty = WALL_Y + 1f + Random.nextFloat() * (WORLD_H - WALL_Y - 1.8f)
        }
        val dx = m.tx - m.x
        val dy = m.ty - m.y
        val d = hypot(dx, dy)
        if (d < 0.001f) return
        val s = min(speed * dt, d)
        m.x += dx / d * s
        m.y += dy / d * s
    }

    private fun teleportCat() {
        repeat(12) {
            val x = 0.6f + Random.nextFloat() * (WORLD_W - 1.2f)
            val y = 0.6f + Random.nextFloat() * (WORLD_H - 1.2f)
            if (hypot(x - px, y - py) > 4f) { catX = x; catY = y; return }
        }
    }

    private fun clampStats() {
        hunger = hunger.coerceIn(0f, 1f)
        energy = energy.coerceIn(0f, 1f)
        warmth = warmth.coerceIn(0f, 1f)
    }

    private fun faint(why: String) {
        px = Spot.BED.x + 0.9f; py = Spot.BED.y; tx = px; ty = py
        clock += 360f
        hunger = hunger.coerceAtLeast(0.35f)
        energy = energy.coerceAtLeast(0.6f)
        warmth = warmth.coerceAtLeast(0.6f)
        coins = (coins - 2).coerceAtLeast(0)
        thought = "you fainted from $why. you woke up next to your bed. two coins are missing."
    }

    // ---- tapping the map ----

    fun tap(x: Float, y: Float) {
        tx = x; ty = y
        when {
            greenLeft > 0f && hypot(greenX - x, greenY - y) < 0.9f -> {
                greenLeft = 0f
                thought = "you saw the green thing. it saw you." + discover("the green thing")
            }
            hypot(dirf.x - x, dirf.y - y) < 0.8f -> thought =
                if (dirfReady) "the dirf is waiting. walk to it." else "the dirf is a kind of animal that is mostly_"
            hypot(fox.x - x, fox.y - y) < 0.6f -> thought = "a fox. explained."
            hypot(wolf.x - x, wolf.y - y) < 0.6f -> thought = "a wolf. explained."
        }
    }

    // ---- choices ----

    fun discover(name: String): String {
        if (name in found) return ""
        found.add(name)
        return if (found.size == GOAL) "  [$name explained. that is $GOAL. find the dirf during trian.]"
        else "  [$name explained ${found.size}/$GOAL]"
    }

    fun choose(spot: Spot, o: String) {
        val text = when (spot) {
            Spot.BED -> {
                val h = when (o) { "pillow" -> 12; "blanket" -> 20; else -> 4 }
                val slept = skipTo(h, sleeping = true)
                energy = 1f
                when (o) {
                    "pillow" -> { warmth -= 0.15f; "you slept $slept hours on a pillow, until day. your feet are cold." }
                    "blanket" -> { warmth = 1f; "you slept $slept hours under a blanket, until night. your neck is wrong." }
                    else -> { warmth = 1f; "you slept $slept hours in the tirak, until trian. it held your head and covered your feet. nobody knows where it ends." }
                }
            }
            Spot.LAMP -> when {
                o == "gran" && lamp == "gran" -> {
                    warmth -= 0.1f
                    granWarnings[granTouches.coerceAtMost(granWarnings.lastIndex)].also { granTouches++ }
                }
                o == "gran" -> { lamp = "gran"; "the lamp is gran. the room is darker than off now. do not touch it." }
                else -> { lamp = o; "the lamp is $o." }
            }
            Spot.CAMERA -> when (o) {
                "photo" -> "you took a photo of the room. it is still."
                "video" -> { clock += 10f; "you filmed ten minutes of the room. nothing happened, on camera." }
                else -> { cerio = true; "you took a cerio. it hangs on the bedroom wall. it moves when you are not looking." }
            }
            Spot.WINDOW -> {
                val target = when (o) { "day" -> Phase.DAY; "night" -> Phase.NIGHT; else -> Phase.TRIAN }
                if (phase == target) "it is already $o. you waited anyway. still $o."
                else {
                    val h = when (target) { Phase.DAY -> 12; Phase.NIGHT -> 20; Phase.TRIAN -> 4 }
                    val waited = skipTo(h, sleeping = false)
                    if (o == "trian") "you waited $waited hours for trian. something green was out there for a second."
                    else "you waited $waited hours at the window. it is $o."
                }
            }
            Spot.PC -> when {
                o == "ferix" -> { cpu = "ferix"; energy -= 0.2f; "the ferix cost nothing. it cost something else. you feel 7.5% tired." }
                o == cpu -> "you already have $o."
                coins < 8 -> "$o costs 8 coins. you have $coins."
                else -> { coins -= 8; cpu = o; "you put in an $o cpu. work pays a bit more." }
            }
            Spot.DESK -> work(o)
            Spot.ROUTER -> {
                router = o
                when (o) {
                    "kwenk" -> "every bar is full. there is no internet. this is kwenk."
                    "mobile data" -> "on mobile data. it costs a coin per shift."
                    else -> "on wifi."
                }
            }
            Spot.INPUT -> {
                input = o
                if (o == "diord") "you picked up the diord. you type by pointing and point by typing." else "you will work with a $o."
            }
            Spot.ARCADE -> if (coins < 1) "the arcade wants 1 coin." else {
                coins -= 1; clock += 15f
                when (o) {
                    "geometry dash" -> "you got ${Random.nextInt(20, 99)}%. attempt ${Random.nextInt(100, 900)}."
                    "impossible game" -> "you got ${Random.nextInt(1, 9)}%. it is impossible."
                    else -> { coins += 4; "you got ${Random.nextInt(101, 140)}% in trinadr. it does not stop at 100. the machine paid you 4 coins." }
                }
            }
            Spot.POT -> eat(o)
            Spot.DRAWER -> {
                utensil = o
                if (o == "spordge") "you picked up the spordge. the holes are too small for pure liquid." else "you picked up a $o."
            }
            Spot.TABLE -> {
                furniture = o
                when (o) {
                    "chair" -> { energy += 0.08f; "you sat on a chair. nice." }
                    "table" -> { energy += 0.05f; "you sat on the table. nobody saw. the table did." }
                    else -> { energy += 0.12f; "the furniture is a crade now. too tall to sit on, too low to eat at. you sat on it anyway." }
                }
            }
            Spot.HOMEWORK -> when (o) {
                "solved" -> if (energy < 0.15f) "too tired to solve anything." else {
                    homework = "solved"; energy -= 0.1f; clock += 30f; coins += 1
                    "you solved it. someone paid you one coin for it. you do not know who."
                }
                "unsolved" -> { homework = "unsolved"; "you left it unsolved. it looks at you." }
                else -> { homework = "cksed"; "you answered it. it is not solved. it is not unsolved. it is cksed." }
            }
            Spot.RADIATOR -> {
                radiator = o
                when (o) {
                    "hot" -> { warmth = 1f; energy -= 0.05f; "hot. you touched it. ouch." }
                    "cold" -> { warmth -= 0.2f; "cold. why did you do that." }
                    else -> "the radiator is pord. warm while you stand next to it. cold the second you leave."
                }
            }
            Spot.BOX -> {
                cat = o
                when (o) {
                    "gor" -> { teleportCat(); "the cat is gor the box. try pointing at it." }
                    "out" -> {
                        catX = 1f + Random.nextFloat() * 8f; catY = WALL_Y + 1.5f + Random.nextFloat() * 4f
                        "the cat is out. of the box. and of the house."
                    }
                    else -> "the cat is $o the box."
                }
            }
            Spot.CALENDAR -> when (o) {
                "today" -> {
                    val wert = monthNames[((clock / 1440f).toInt() / 32) % 13] == "wertember"
                    "today is ${dateText()}." + if (wert) " it is wertember. you remember all of it." + discover("wertember") else ""
                }
                "tomorrow" -> "tomorrow is ${dateText(clock + 1440f)}."
                else -> {
                    clock += 480f; energy -= 0.3f
                    "you went to centeday. it is on alpha centauri. you were not invited. you came back eight hours later, tired."
                }
            }
            Spot.DOOR -> {
                door = o
                when (o) {
                    "kralked" -> "the door is kralked. it is still kralking. you can get through, slowly."
                    else -> "the door is $o."
                }
            }
            Spot.ATM -> when (o) {
                "deposit" -> { bank += coins; coins = 0; "deposited. the atm holds $bank coins." }
                "withdraw" -> { coins += bank; bank = 0; "you have $coins coins." }
                else -> when {
                    coins > 0 -> { plecc += coins; coins = 0; "your coins are pleccative now. they still exist, sideways. you cannot spend sideways." }
                    plecc > 0 -> { coins += plecc + 2; plecc = 0; "your pleccative coins came back from sideways, with interest." }
                    else -> "you have nothing to make pleccative."
                }
            }
        }
        clampStats()
        thought = text + if (o == spot.third) discover(o) else ""
    }

    private fun work(device: String): String {
        if (energy < 0.15f) return "too tired to work."
        var pay = when (device) { "phone" -> 2; "computer" -> 4; else -> Random.nextInt(0, 9) }
        pay += when (cpu) { "intel" -> 1; "amd" -> 2; else -> 0 }
        if (cpu == "ferix") pay = (pay * Random.nextFloat() * 3f).toInt()
        pay += when (input) { "mouse" -> -1; "diord" -> Random.nextInt(-3, 4); else -> 0 }
        if (router == "mobile data") pay -= 1
        val kwenk = router == "kwenk"
        if (kwenk) pay = 0
        pay = pay.coerceAtLeast(0)
        coins += pay
        clock += 60f; energy -= 0.12f; hunger -= 0.05f
        val how = when (device) {
            "phone" -> "you worked an hour on your phone."
            "computer" -> "you worked an hour on the computer."
            else -> "you worked an hour on the grien. it worked on you back."
        }
        val diord = if (input == "diord") " you typed by pointing. the client did not ask questions." else ""
        return if (kwenk) "$how full bars, no internet. you worked very hard on nothing." else "$how$diord you earned $pay coins."
    }

    private fun eat(how: String): String {
        if (coins < 2) return "soup costs 2 coins. go work."
        coins -= 2; clock += 20f
        val (gain, text) = when (how) {
            "eating" -> when (utensil) {
                "spoon" -> 0.45f to "you ate the soup with a spoon."
                "fork" -> 0.25f to "you ate the soup with a fork. only the chunks."
                "knife" -> 0.03f to "you cut the soup. it healed."
                else -> 0.2f to "the spordge kept the broth. the soup fell through."
            }
            "drinking" -> 0.35f to "you drank the soup. the chunks stayed in the bowl."
            else -> (0.6f + Random.nextFloat() * 0.4f - 0.2f) to "you morked the soup. eating and drinking at once. the soup is unsure what happened."
        }
        hunger += gain
        val crade = if (furniture == "crade") " you had it at the crade. your knees were at dinner." else ""
        return text + crade
    }

    private fun skipTo(hour: Int, sleeping: Boolean): Int {
        var add = hour * 60f - clock % 1440f
        if (add <= 1f) add += 1440f
        clock += add
        hunger = (hunger - add / if (sleeping) 2600f else 1300f).coerceAtLeast(0.05f)
        if (!sleeping) energy = (energy - add / 1700f).coerceAtLeast(0.05f)
        return (add / 60f).toInt()
    }

    // ---- calls and strangers ----

    fun acceptCall(): String {
        val line = when (Random.nextInt(5)) {
            0 -> "it was the dirf. it said something. you almost understood."
            1 -> { coins += 3; "you won a prize. three coins. they hung up before you asked what for." }
            2 -> "they asked if you prefer day or night. you said trian. they hung up."
            3 -> { warmth += 0.2f; "silence. but warm." }
            else -> "they wanted to know if this is a good time. it was not. it was trian, or near it."
        }
        clampStats()
        thought = line
        return line
    }

    fun declineCall() {
        calling = null
        callIn = 30f
        thought = "you declined. they will call again."
    }

    // sicnorp does not keep the call you had. it picks up a random line instead.
    fun sicnorpLine(): String = randomLines.random().let { (who, line) -> calling = who; "$who: \"$line\"" }

    fun endHold(name: String, seconds: Float) {
        calling = null
        callIn = 20f
        thought = "$name held the line for ${"%.1f".format(seconds)} seconds. then it ended. temporarily." +
            if (name == "sicnorp") discover("sicnorp") else ""
    }

    fun mlyylps(): String {
        weird()
        thought = "mlyylps." + discover("mlyylps")
        return "mlyylps."
    }

    fun answerStranger(o: String) {
        val s = stranger ?: return
        stranger = null
        thought = if (o == s.third) "you said ${s.third}. " + weird() + discover(s.third)
        else "you said $o. the stranger nodded and walked into the wall of the yard."
    }

    private fun weird(): String {
        val r = when (Random.nextInt(8)) {
            0 -> { clock += 60f; "an hour passed. it was not yours." }
            1 -> { cat = "gor"; teleportCat(); "the cat is somewhere else now." }
            2 -> { lamp = "gran"; "the lamp went gran by itself." }
            3 -> { warmth = 1f; "you feel warm. from the inside out. and back." }
            4 -> {
                px = 1f + Random.nextFloat() * 8f; py = 1f + Random.nextFloat() * 9f; tx = px; ty = py
                "you are somewhere else in the house."
            }
            5 -> { coins += 2; "two coins appeared. they are slightly warm." }
            6 -> { hunger += 0.2f; "you are less hungry. you did not eat." }
            else -> "nothing happened. it was very loud."
        }
        clampStats()
        return r
    }

    // ---- saving ----

    fun encode(): String = listOf(
        "px" to px, "py" to py, "clock" to clock, "hunger" to hunger, "energy" to energy, "warmth" to warmth,
        "coins" to coins, "bank" to bank, "plecc" to plecc, "found" to found.joinToString(","),
        "lamp" to lamp, "door" to door, "router" to router, "cpu" to cpu, "input" to input,
        "utensil" to utensil, "furniture" to furniture, "cat" to cat, "catX" to catX, "catY" to catY,
        "homework" to homework, "radiator" to radiator, "cerio" to cerio, "ended" to ended, "gran" to granTouches,
    ).joinToString("\n") { "${it.first}=${it.second}" }

    // also used for a new life: decode("") puts everything back to the start
    fun decode(raw: String) {
        val m = raw.lines().mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1) } }.toMap()
        fun f(k: String, d: Float) = m[k]?.toFloatOrNull() ?: d
        fun i(k: String, d: Int) = m[k]?.toIntOrNull() ?: d
        fun s(k: String, d: String) = m[k]?.takeIf { it.isNotEmpty() } ?: d
        px = f("px", 2.6f); py = f("py", 2.8f); tx = px; ty = py
        clock = f("clock", 13 * 60f)
        hunger = f("hunger", 0.8f); energy = f("energy", 0.9f); warmth = f("warmth", 0.8f)
        coins = i("coins", 6); bank = i("bank", 0); plecc = i("plecc", 0)
        found.clear()
        m["found"]?.split(',')?.filter { it.isNotBlank() }?.let { found.addAll(it) }
        lamp = s("lamp", "off"); door = s("door", "closed"); router = s("router", "wifi"); cpu = s("cpu", "intel")
        input = s("input", "keyboard"); utensil = s("utensil", "spoon"); furniture = s("furniture", "chair")
        cat = s("cat", "next to"); catX = f("catX", 8f); catY = f("catY", 9.6f)
        homework = s("homework", "unsolved"); radiator = s("radiator", "cold")
        cerio = m["cerio"] == "true"; ended = m["ended"] == "true"; granTouches = i("gran", 0)
        showEnding = false; calling = null; stranger = null
        thought = if (raw.isEmpty()) "you live here. everything has two options. and a third one." else "you are back. it is ${phase.name.lowercase()}."
    }
}
