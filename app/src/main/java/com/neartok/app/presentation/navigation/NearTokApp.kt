package com.neartok.app.presentation.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.neartok.app.presentation.feed.FeedScreen
import com.neartok.app.presentation.feed.FeedViewModel
import com.neartok.app.presentation.feed.WebFeedScreen
import com.neartok.app.presentation.figures.AiFiguresScreen
import com.neartok.app.presentation.messages.MessagesScreen
import com.neartok.app.presentation.plugins.PluginsScreen
import com.neartok.app.presentation.sessions.LoginWebViewScreen
import com.neartok.app.presentation.sessions.SessionsScreen
import com.neartok.app.presentation.settings.SettingsScreen
import com.neartok.app.presentation.theme.NearTokTheme

private data class Tab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val icon: ImageVector,
)

private val tabs = listOf(
    Tab("feed", "Лента", Icons.Filled.Home, Icons.Outlined.Home),
    Tab("figures", "Фигуры", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    Tab("plugins", "Плагины", Icons.Filled.Extension, Icons.Outlined.Extension),
    Tab("accounts", "Аккаунты", Icons.Filled.Person, Icons.Outlined.Person),
    Tab("settings", "Настройки", Icons.Filled.Settings, Icons.Outlined.Settings),
)

@Composable
fun NearTokApp(rootViewModel: RootViewModel = hiltViewModel()) {
    val config by rootViewModel.config.collectAsStateWithLifecycle()
    val palettes by rootViewModel.palettes.collectAsStateWithLifecycle()
    val pluginPalette = config.pluginThemeId?.let { palettes[it] }

    NearTokTheme(config = config, pluginPalette = pluginPalette) {
        val navController = rememberNavController()
        val backStack by navController.currentBackStackEntryAsState()
        val currentRoute = backStack?.destination?.route ?: "feed"
        val showBar = tabs.any { it.route == currentRoute }

        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            NavHost(
                navController = navController,
                startDestination = "feed",
                modifier = Modifier.fillMaxSize(),
                enterTransition = {
                    fadeIn(animationSpec = spring(stiffness = 380f)) +
                        slideInVertically(
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                            initialOffsetY = { it / 26 },
                        )
                },
                exitTransition = { fadeOut(animationSpec = androidx.compose.animation.core.tween(160)) },
                popEnterTransition = { fadeIn(animationSpec = spring(stiffness = 380f)) },
                popExitTransition = {
                    fadeOut(animationSpec = androidx.compose.animation.core.tween(140)) +
                        slideOutVertically(
                            animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
                            targetOffsetY = { it / 26 },
                        )
                },
            ) {
                composable("feed") {
                    FeedScreen(
                        viewModel = hiltViewModel<FeedViewModel>(),
                        playerManager = rootViewModel.playerManager,
                        onOpenSettings = { navigateTab(navController, "settings") },
                        onOpenFigures = { navigateTab(navController, "figures") },
                        onOpenAccounts = { navigateTab(navController, "accounts") },
                        onOpenWebFeed = { navController.navigate("webfeed") },
                    )
                }
                composable("figures") { AiFiguresScreen() }
                composable("plugins") { PluginsScreen() }
                composable("webfeed") {
                    WebFeedScreen(onClose = { navController.popBackStack() })
                }
                composable("accounts") {
                    SessionsScreen(onLogin = { navController.navigate("login") })
                }
                composable("settings") {
                    SettingsScreen(
                        onOpenArchive = { navController.navigate("archive") },
                        onOpenAccounts = { navigateTab(navController, "accounts") },
                    )
                }
                composable("login") {
                    LoginWebViewScreen(
                        onClose = { navController.popBackStack() },
                        onDone = { navController.popBackStack() },
                    )
                }
                composable("archive") {
                    MessagesScreen(onBack = { navController.popBackStack() })
                }
            }

            AnimatedVisibility(
                visible = showBar,
                enter = fadeIn() + slideInVertically(
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f),
                    initialOffsetY = { it },
                ),
                exit = fadeOut() + slideOutVertically(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
                    targetOffsetY = { it },
                ),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f),
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    NavigationBar(
                        containerColor = Color.Transparent,
                        tonalElevation = 0.dp,
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTab(navController, tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.icon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun navigateTab(navController: NavHostController, route: String) {
    navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
