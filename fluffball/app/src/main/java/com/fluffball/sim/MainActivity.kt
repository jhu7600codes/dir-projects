package com.fluffball.sim

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.fluffball.sim.pet.PetViewModel
import com.fluffball.sim.ui.FluffTheme
import com.fluffball.sim.ui.PetScreen
import com.fluffball.sim.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private val vm: PetViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            FluffTheme {
                App(vm)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.onForeground()
    }

    override fun onStop() {
        vm.onBackground()
        super.onStop()
    }
}

@Composable
private fun App(vm: PetViewModel) {
    var inSettings by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = inSettings) { inSettings = false }
    AnimatedContent(
        targetState = inSettings,
        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
        label = "screen",
    ) { settings ->
        if (settings) {
            SettingsScreen(vm, onBack = { inSettings = false })
        } else {
            PetScreen(vm, onOpenSettings = { inSettings = true })
        }
    }
}
