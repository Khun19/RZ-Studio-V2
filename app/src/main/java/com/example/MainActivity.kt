package com.example

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.privacy.configureAppCheck
import com.example.ui.StudioViewModel
import com.example.ui.components.CloudAiConsentModal
import com.example.ui.components.StudioTopBar
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StringsRepository
import com.example.ui.screens.AiCoverMixScreen
import com.example.ui.screens.LocalLibraryScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.screens.VocalCoachScreen
import com.example.ui.screens.AiSettingsScreen
import com.example.ui.theme.LocalStudioColors
import com.example.ui.theme.RzStudioTheme

const val ROUTE_STUDIO = "studio"
const val ROUTE_AI_COVER_MIX = "ai_cover_mix"
const val ROUTE_VOCAL_COACH = "vocal_coach"
const val ROUTE_LIBRARY = "local_library"
const val ROUTE_AI_SETTINGS = "ai_settings"

private data class StudioNavTab(
    val route: String,
    val icon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {

    private val viewModel: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModel calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val language by viewModel.language.collectAsStateWithLifecycle()
            val orientationLocked by viewModel.orientationLocked.collectAsStateWithLifecycle()
            val consentRequest by viewModel.pendingConsentRequest.collectAsStateWithLifecycle()
            val statusToast by viewModel.statusToast.collectAsStateWithLifecycle()

            LaunchedEffect(orientationLocked) {
                requestedOrientation = if (orientationLocked) {
                    ActivityInfo.SCREEN_ORIENTATION_LOCKED
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }

            val isBurmese = language == AppLanguage.BURMESE
            val strings = remember(language) { StringsRepository.get(language) }
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(statusToast) {
                statusToast?.let { msg ->
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearStatusToast()
                }
            }

            RzStudioTheme(themeMode = themeMode, isBurmese = isBurmese) {
                val ext = LocalStudioColors.current
                val navController = rememberNavController()
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route ?: ROUTE_STUDIO

                val tabs = remember {
                    listOf(
                        StudioNavTab(ROUTE_STUDIO, Icons.Default.Mic, "nav_tab_studio"),
                        StudioNavTab(ROUTE_AI_COVER_MIX, Icons.Default.AutoAwesome, "nav_tab_ai_cover"),
                        StudioNavTab(ROUTE_VOCAL_COACH, Icons.Default.GraphicEq, "nav_tab_vocal_coach"),
                        StudioNavTab(ROUTE_LIBRARY, Icons.Default.LibraryMusic, "nav_tab_library"),
                        StudioNavTab(ROUTE_AI_SETTINGS, Icons.Default.Settings, "nav_tab_ai_settings")
                    )
                }

                fun tabLabel(route: String): String = when (route) {
                    ROUTE_STUDIO -> strings.tabStudio
                    ROUTE_AI_COVER_MIX -> strings.tabAiCoverMix
                    ROUTE_VOCAL_COACH -> strings.tabVocalCoach
                    ROUTE_LIBRARY -> strings.tabLibrary
                    else -> if (isBurmese) "AI ဆက်တင်" else "AI Settings"
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ext.backgroundGradient)
                ) {
                    val isWideScreen = maxWidth >= 600.dp

                    Scaffold(
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            StudioTopBar(
                                strings = strings,
                                language = language,
                                themeMode = themeMode,
                                orientationLocked = orientationLocked,
                                capabilities = viewModel.capabilities,
                                onToggleLanguage = { viewModel.toggleLanguage() },
                                onSelectTheme = { viewModel.selectTheme(it) },
                                onToggleOrientationLock = { viewModel.toggleOrientationLock() }
                            )
                        },
                        bottomBar = {
                            if (!isWideScreen) {
                                NavigationBar(
                                    windowInsets = WindowInsets.navigationBars,
                                    containerColor = ext.glassSurface
                                ) {
                                    tabs.forEach { tab ->
                                        NavigationBarItem(
                                            selected = currentRoute == tab.route,
                                            onClick = {
                                                navController.navigate(tab.route) {
                                                    popUpTo(ROUTE_STUDIO) { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            icon = {
                                                Icon(
                                                    imageVector = tab.icon,
                                                    contentDescription = tabLabel(tab.route)
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = tabLabel(tab.route),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            modifier = Modifier.testTag(tab.testTag)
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
                            if (isWideScreen) {
                                NavigationRail(
                                    containerColor = ext.glassSurface,
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .windowInsetsPadding(WindowInsets.navigationBars)
                                ) {
                                    tabs.forEach { tab ->
                                        NavigationRailItem(
                                            selected = currentRoute == tab.route,
                                            onClick = {
                                                navController.navigate(tab.route) {
                                                    popUpTo(ROUTE_STUDIO) { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            icon = {
                                                Icon(
                                                    imageVector = tab.icon,
                                                    contentDescription = tabLabel(tab.route)
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = tabLabel(tab.route),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            modifier = Modifier.testTag(tab.testTag)
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                NavHost(
                                    navController = navController,
                                    startDestination = ROUTE_STUDIO
                                ) {
                                    composable(ROUTE_STUDIO) {
                                        StudioScreen(
                                            viewModel = viewModel,
                                            strings = strings,
                                            language = language,
                                            isWideScreen = isWideScreen
                                        )
                                    }
                                    composable(ROUTE_AI_COVER_MIX) {
                                        AiCoverMixScreen(
                                            viewModel = viewModel,
                                            strings = strings,
                                            language = language
                                        )
                                    }
                                    composable(ROUTE_VOCAL_COACH) {
                                        VocalCoachScreen(
                                            viewModel = viewModel,
                                            strings = strings,
                                            language = language
                                        )
                                    }
                                    composable(ROUTE_LIBRARY) {
                                        LocalLibraryScreen(
                                            viewModel = viewModel,
                                            strings = strings,
                                            language = language
                                        )
                                    }
                                    composable(ROUTE_AI_SETTINGS) {
                                        AiSettingsScreen(language = language)
                                    }
                                }
                            }
                        }
                    }

                    consentRequest?.let { req ->
                        CloudAiConsentModal(
                            request = req,
                            strings = strings,
                            isBurmese = isBurmese,
                            onDismiss = { viewModel.dismissConsentModal() }
                        )
                    }
                }
            }
        }
    }
}
