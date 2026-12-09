package app.thirdoption.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.thirdoption.data.CustomStore
import app.thirdoption.data.ThirdCard
import app.thirdoption.data.builtInCards
import app.thirdoption.data.genericCards
import app.thirdoption.sims.*
import app.thirdoption.world.TriplWorldScreen
import kotlinx.coroutines.launch

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val context = LocalContext.current
    val store = remember { CustomStore(context.applicationContext) }
    val custom by store.cards.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val back: () -> Unit = { nav.popBackStack() }

    NavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                custom = custom,
                onOpen = { nav.navigate("sim/${it.id}") },
                onAdd = { nav.navigate("add") },
                onTrian = { nav.navigate("trian_egg") },
                onWorld = { nav.navigate("world") },
            )
        }
        composable("add") {
            AddYourOwnSim(
                custom = custom,
                onSave = { a, b, c -> scope.launch { store.add(a, b, c) } },
                onDelete = { id -> scope.launch { store.remove(id) } },
                onBack = back,
            )
        }
        composable("trian_egg") { TrianEggSim(back) }
        composable("world") { TriplWorldScreen(back) }
        composable("sim/{id}") { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            val card: ThirdCard? = (builtInCards + genericCards + custom).find { it.id == id }
            SimFor(id, card, back)
        }
    }
}

@Composable
private fun SimFor(id: String, card: ThirdCard?, back: () -> Unit) {
    when (id) {
        "trian" -> DayNightTrianSim(back)
        "week" -> WeekSim(back)
        "months" -> MonthsSim(back)
        "sicnorp" -> SicnorpSim(back)
        "sicnorping" -> SicnorpingSim(back)
        "kwenk" -> KwenkSim(back)
        "grien" -> GrienSim(back)
        "pord" -> PordSim(back)
        "spordge" -> SpordgeSim(back)
        "morke" -> MorkeSim(back)
        "kralked" -> KralkedSim(back)
        "gor" -> GorSim(back)
        "gran" -> GranSim(back)
        "crade" -> CradeSim(back)
        "cksed" -> CksedSim(back)
        "pleccative" -> PleccativeSim(back)
        "cerio" -> CerioSim(back)
        "diord" -> DiordSim(back)
        "tirak" -> TirakSim(back)
        "ferix" -> FerixSim(back)
        "trinadr" -> TrinadrSim(back)
        "dirf" -> DirfSim(back)
        else -> if (card != null) GenericSim(card, back) else GoneSim(back)
    }
}
