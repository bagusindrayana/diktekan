package com.potadev.diktekan

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch

object NavigationRoutes {
    const val HOME = "home"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: NavigationRoutes.HOME

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = Color.White,
                drawerContentColor = Color.Black
            ) {
                Spacer(Modifier.height(32.dp))
                Text(
                    "DIKTEKAN MENU",
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    color = Color.Black
                )
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = Color.LightGray)
                Spacer(Modifier.height(16.dp))
                
                NavigationDrawerItem(
                    label = { 
                        Text(
                            "HOME", 
                            fontWeight = if (currentRoute == NavigationRoutes.HOME) FontWeight.Bold else FontWeight.Normal,
                            letterSpacing = 1.sp
                        ) 
                    },
                    selected = currentRoute == NavigationRoutes.HOME,
                    onClick = {
                        scope.launch { drawerState.close() }
                        navController.navigate(NavigationRoutes.HOME) {
                            popUpTo(NavigationRoutes.HOME) { inclusive = true }
                        }
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = Color(0xFFF0F0F0),
                        unselectedContainerColor = Color.Transparent,
                        selectedTextColor = Color.Black,
                        unselectedTextColor = Color.DarkGray
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(Modifier.height(8.dp))
                NavigationDrawerItem(
                    label = { 
                        Text(
                            "HISTORY", 
                            fontWeight = if (currentRoute == NavigationRoutes.HISTORY) FontWeight.Bold else FontWeight.Normal,
                            letterSpacing = 1.sp
                        ) 
                    },
                    selected = currentRoute == NavigationRoutes.HISTORY,
                    onClick = {
                        scope.launch { drawerState.close() }
                        navController.navigate(NavigationRoutes.HISTORY)
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = Color(0xFFF0F0F0),
                        unselectedContainerColor = Color.Transparent,
                        selectedTextColor = Color.Black,
                        unselectedTextColor = Color.DarkGray
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(Modifier.height(8.dp))
                NavigationDrawerItem(
                    label = { 
                        Text(
                            "PENGATURAN", 
                            fontWeight = if (currentRoute == NavigationRoutes.SETTINGS) FontWeight.Bold else FontWeight.Normal,
                            letterSpacing = 1.sp
                        ) 
                    },
                    selected = currentRoute == NavigationRoutes.SETTINGS,
                    onClick = {
                        scope.launch { drawerState.close() }
                        navController.navigate(NavigationRoutes.SETTINGS)
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = Color(0xFFF0F0F0),
                        unselectedContainerColor = Color.Transparent,
                        selectedTextColor = Color.Black,
                        unselectedTextColor = Color.DarkGray
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
    ) {
        NavHost(
            navController = navController,
            startDestination = NavigationRoutes.HOME
        ) {
            composable(NavigationRoutes.HOME) {
                SpeechToTextScreen(onOpenDrawer = { scope.launch { drawerState.open() } })
            }
            composable(NavigationRoutes.HISTORY) {
                HistoryScreen(onOpenDrawer = { scope.launch { drawerState.open() } })
            }
            composable(NavigationRoutes.SETTINGS) {
                SettingsScreen(onOpenDrawer = { scope.launch { drawerState.open() } })
            }
        }
    }
}
