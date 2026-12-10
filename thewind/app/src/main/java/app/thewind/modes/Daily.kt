package app.thewind.modes

import app.thewind.data.Save
import app.thewind.game.Physics
import app.thewind.game.Session
import app.thewind.game.WorldCfg
import app.thewind.sky.Weather
import app.thewind.sky.WeatherRepo
import java.time.LocalDate

/** one fixed-seed normal run per day with a twist. same city for everyone on the same day. */
data class DailySpec(val day: Long, val name: String, val desc: String, val target: Int, val modifier: Int)

object Daily {
    private val mods = listOf(
        Triple("storm day", "a storm all day, gusts everywhere", 220),
        Triple("tiny bag", "your bag shrank in the wash", 320),
        Triple("pole party", "light poles everywhere, slingshot city", 450),
        Triple("skyscrapers", "taller buildings, more hotels", 220),
        Triple("snow day", "snow weighs on the bag", 260),
        Triple("fog day", "you can barely see the city", 260),
        Triple("plain sky", "clear skies, the classic", 300),
    )

    fun today(): DailySpec {
        val day = LocalDate.now().toEpochDay()
        val i = ((day * 2654435761L) ushr 8).toInt().mod(mods.size)
        val (name, desc, target) = mods[i]
        return DailySpec(day, name, desc, target, i)
    }

    fun create(): Session {
        val d = today()
        val seed = d.day * 7919L + 17
        val base = WorldCfg()
        val (weather, cfg, radius) = when (d.modifier) {
            0 -> Triple(Weather.STORM, base, Physics.BAG_RADIUS)
            1 -> Triple(WeatherRepo.forRun(), base, Physics.BAG_RADIUS * 0.7f)
            2 -> Triple(WeatherRepo.forRun(), base.copy(poleSpacing = 0.45f), Physics.BAG_RADIUS)
            3 -> Triple(WeatherRepo.forRun(), base.copy(buildingScale = 1.2f, hotelChance = 0.45f), Physics.BAG_RADIUS)
            4 -> Triple(Weather.SNOW, base, Physics.BAG_RADIUS)
            5 -> Triple(Weather.FOG, base, Physics.BAG_RADIUS)
            else -> Triple(Weather.CLEAR, base, Physics.BAG_RADIUS)
        }
        return object : NormalSession("daily", weather, seed, cfg, bagRadius = radius, ghostKey = "daily_${d.day}", target = d.target) {
            override fun afterSubmit() {
                super.afterSubmit()
                Save.submitDaily(d.day, score)
                if (stats.dailyTarget) Save.markDailyDone(d.day)
            }
        }
    }
}
