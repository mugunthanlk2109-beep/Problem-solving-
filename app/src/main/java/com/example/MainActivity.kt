package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import com.example.ai.MathSolverAiService
import com.example.ai.configureAppCheck
import com.example.data.AxiomDatabase
import com.example.data.MathHistoryRepository
import com.example.ui.AxiomViewModel
import com.example.ui.screens.GraphScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.SolverScreen
import com.example.ui.theme.AxiomTheme

private const val ROUTE_SOLVE = "solve"
private const val ROUTE_GRAPH = "graph"
private const val ROUTE_HISTORY = "history"

private data class NavDestinationItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {

    private val database by lazy {
        Room.databaseBuilder(
            applicationContext,
            AxiomDatabase::class.java,
            "axiom_math.db"
        ).build()
    }

    private val repository by lazy {
        MathHistoryRepository(database.solvedProblemDao())
    }

    private val aiService by lazy {
        MathSolverAiService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            AxiomTheme {
                val viewModel: AxiomViewModel = viewModel(
                    factory = AxiomViewModel.Factory(aiService, repository)
                )
                AxiomAppShell(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun AxiomAppShell(viewModel: AxiomViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_SOLVE

    val destinations = listOf(
        NavDestinationItem(
            route = ROUTE_SOLVE,
            labelRes = R.string.nav_solve,
            selectedIcon = Icons.Filled.Functions,
            unselectedIcon = Icons.Outlined.Functions,
            testTag = "nav_solve"
        ),
        NavDestinationItem(
            route = ROUTE_GRAPH,
            labelRes = R.string.nav_graph,
            selectedIcon = Icons.Filled.ShowChart,
            unselectedIcon = Icons.Outlined.ShowChart,
            testTag = "nav_graph"
        ),
        NavDestinationItem(
            route = ROUTE_HISTORY,
            labelRes = R.string.nav_history,
            selectedIcon = Icons.Filled.History,
            unselectedIcon = Icons.Outlined.History,
            testTag = "nav_history"
        )
    )

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_SOLVE,
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable(ROUTE_SOLVE) {
                        SolverScreen(
                            viewModel = viewModel,
                            onPlotFunctions = { functions ->
                                viewModel.loadFunctionsIntoGraph(functions)
                                navigateTo(ROUTE_GRAPH)
                            }
                        )
                    }
                    composable(ROUTE_GRAPH) {
                        GraphScreen(viewModel = viewModel)
                    }
                    composable(ROUTE_HISTORY) {
                        HistoryScreen(
                            viewModel = viewModel,
                            onOpenSolution = { saved ->
                                viewModel.openSavedSolution(saved)
                                navigateTo(ROUTE_SOLVE)
                            },
                            onPlotSolution = { functions ->
                                viewModel.loadFunctionsIntoGraph(functions)
                                navigateTo(ROUTE_GRAPH)
                            }
                        )
                    }
                }
            }
        }
    }
}
