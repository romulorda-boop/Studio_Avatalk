package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.core.firebase.configureAppCheck
import com.example.ui.AuraViewModel
import com.example.ui.screens.ConversationScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.Aura3DTheme

object AppRoutes {
  const val CONVERSATION = "conversation"
  const val SETTINGS = "settings"
  const val HISTORY = "history"
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureAppCheck(this, intent)
    enableEdgeToEdge()
    setContent {
      Aura3DTheme {
        val navController = rememberNavController()
        val viewModel: AuraViewModel = viewModel()

        NavHost(
          navController = navController,
          startDestination = AppRoutes.CONVERSATION,
        ) {
          composable(AppRoutes.CONVERSATION) {
            ConversationScreen(
              viewModel = viewModel,
              onOpenSettings = { navController.navigate(AppRoutes.SETTINGS) },
              onOpenHistory = { navController.navigate(AppRoutes.HISTORY) },
            )
          }
          composable(AppRoutes.SETTINGS) {
            SettingsScreen(
              viewModel = viewModel,
              onBack = { navController.popBackStack() },
              onOpenHistory = { navController.navigate(AppRoutes.HISTORY) },
            )
          }
          composable(AppRoutes.HISTORY) {
            HistoryScreen(
              viewModel = viewModel,
              onBack = { navController.popBackStack() },
            )
          }
        }
      }
    }
  }
}
