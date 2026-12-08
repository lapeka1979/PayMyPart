package de.paymypart.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.paymypart.app.ui.AssignScreen
import de.paymypart.app.ui.BalanceScreen
import de.paymypart.app.ui.BillsScreen
import de.paymypart.app.ui.FeesScreen
import de.paymypart.app.ui.ItemsScreen
import de.paymypart.app.ui.MainViewModel
import de.paymypart.app.ui.PayMyPartTheme
import de.paymypart.app.ui.PeopleScreen
import de.paymypart.app.ui.ResultScreen
import de.paymypart.app.ui.Screen
import de.paymypart.app.ui.StartScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PayMyPartTheme {
                val vm: MainViewModel = viewModel()
                val state by vm.state.collectAsStateWithLifecycle()
                BackHandler(enabled = state.screen != Screen.START) { vm.back() }
                AnimatedContent(
                    targetState = state.screen,
                    transitionSpec = {
                        val forward = targetState.ordinal > initialState.ordinal && initialState.ordinal <= Screen.RESULT.ordinal
                        (slideInHorizontally { w -> if (forward) w / 4 else -w / 4 } + fadeIn()) togetherWith
                            (slideOutHorizontally { w -> if (forward) -w / 4 else w / 4 } + fadeOut())
                    },
                    label = "seite",
                ) { screen ->
                    when (screen) {
                        Screen.START -> StartScreen(state, vm)
                        Screen.ITEMS -> ItemsScreen(state, vm)
                        Screen.PEOPLE -> PeopleScreen(state, vm)
                        Screen.ASSIGN -> AssignScreen(state, vm)
                        Screen.FEES -> FeesScreen(state, vm)
                        Screen.RESULT -> ResultScreen(state, vm)
                        Screen.BILLS -> BillsScreen(state, vm)
                        Screen.BALANCE -> BalanceScreen(state, vm)
                    }
                }
            }
        }
    }
}
