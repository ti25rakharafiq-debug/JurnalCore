@file:OptIn(ExperimentalMaterial3Api::class)

package com.jurnalcore.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.jurnalcore.ai.AppDestination
import com.jurnalcore.ai.VoiceAction
import com.jurnalcore.app.ui.detail.PaperDetailScreen
import com.jurnalcore.app.ui.detail.PaperDetailViewModel
import com.jurnalcore.app.ui.export.ExportScreen
import com.jurnalcore.app.ui.export.ExportViewModel
import com.jurnalcore.app.ui.library.LibraryScreen
import com.jurnalcore.app.ui.library.LibraryViewModel
import com.jurnalcore.app.ui.settings.SettingsScreen
import com.jurnalcore.app.ui.settings.SettingsViewModel
import com.jurnalcore.app.ui.settings.VoiceViewModel
import com.jurnalcore.app.ui.slr.SlrScreen
import com.jurnalcore.app.ui.slr.SlrViewModel
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

object Routes {
    const val LIBRARY = "library"
    const val DETAIL = "detail/{id}"
    const val SLR = "slr"
    const val EXPORT = "export"
    const val SETTINGS = "settings"
    fun detail(id: Long) = "detail/$id"
}

private fun NavHostController.goTo(route: String) {
    navigate(route) {
        launchSingleTop = true
        if (route == Routes.LIBRARY) popUpTo(Routes.LIBRARY) { inclusive = false }
    }
}

@Composable
fun JurnalCoreRoot() {
    val nav = rememberNavController()
    val context = LocalContext.current

    val libraryVm: LibraryViewModel = koinViewModel()
    val exportVm: ExportViewModel = koinViewModel()
    val settingsVm: SettingsViewModel = koinViewModel()
    val voiceVm: VoiceViewModel = koinViewModel()

    var importTrigger by remember { mutableIntStateOf(0) }
    val voiceState by voiceVm.state.collectAsStateWithLifecycle()

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) voiceVm.start() else voiceVm.report("Microphone permission denied")
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        voiceVm.actions.collect { action ->
            when (action) {
                is VoiceAction.Search -> {
                    libraryVm.setText(action.query)
                    nav.goTo(Routes.LIBRARY)
                }
                is VoiceAction.Navigate -> nav.goTo(
                    when (action.destination) {
                        AppDestination.LIBRARY -> Routes.LIBRARY
                        AppDestination.SLR -> Routes.SLR
                        AppDestination.EXPORT -> Routes.EXPORT
                        AppDestination.SETTINGS -> Routes.SETTINGS
                    }
                )
                VoiceAction.StartImport -> {
                    nav.goTo(Routes.LIBRARY)
                    importTrigger++
                }
                is VoiceAction.Export -> {
                    exportVm.setFormat(action.format)
                    nav.goTo(Routes.EXPORT)
                }
                is VoiceAction.SetAiMode -> settingsVm.setMode(action.mode)
                is VoiceAction.Unknown -> voiceVm.report("Command not recognised: ${action.transcript}")
            }
        }
    }

    val startVoice = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            voiceVm.start()
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    NavHost(navController = nav, startDestination = Routes.LIBRARY) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                vm = libraryVm,
                voice = voiceState,
                importTrigger = importTrigger,
                onVoice = { startVoice() },
                onOpen = { nav.navigate(Routes.detail(it)) },
                onNavigate = { nav.goTo(it) }
            )
        }
        composable(Routes.DETAIL, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments?.getLong("id") ?: 0L
            val vm: PaperDetailViewModel = koinViewModel(parameters = { parametersOf(id) })
            PaperDetailScreen(vm = vm, onBack = { nav.popBackStack() })
        }
        composable(Routes.SLR) {
            val vm: SlrViewModel = koinViewModel()
            SlrScreen(vm = vm, onBack = { nav.popBackStack() }, onOpen = { nav.navigate(Routes.detail(it)) })
        }
        composable(Routes.EXPORT) {
            ExportScreen(vm = exportVm, onBack = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(vm = settingsVm, voiceState = voiceState, onVoice = { startVoice() }, onBack = { nav.popBackStack() })
        }
    }
}
