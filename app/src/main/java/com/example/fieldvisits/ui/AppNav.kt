package com.example.fieldvisits.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.fieldvisits.AppContainer

private const val TODAY = "today"
private const val LOG = "log"

@Composable
fun AppNav(container: AppContainer) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = TODAY) {
        composable(TODAY) {
            val vm: TodayViewModel = viewModel(
                factory = viewModelFactory { initializer { TodayViewModel(container.repository, container.connectivity) } },
            )
            TodayScreen(vm, onLogVisit = { nav.navigate(LOG) })
        }
        composable(LOG) {
            val vm: LogVisitViewModel = viewModel(
                factory = viewModelFactory { initializer { LogVisitViewModel(container.repository) } },
            )
            LogVisitScreen(vm, onBack = { nav.popBackStack() }, onSaved = { nav.popBackStack() })
        }
    }
}
