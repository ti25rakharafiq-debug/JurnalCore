package com.jurnalcore.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.jurnalcore.di.AppContainer
import com.jurnalcore.ui.components.ExportResultBanner
import com.jurnalcore.ui.screens.CitationScreen
import com.jurnalcore.ui.screens.LibraryScreen
import com.jurnalcore.ui.screens.MatrixSynthesisScreen
import com.jurnalcore.ui.screens.PaperDetailScreen
import com.jurnalcore.ui.screens.PrismaScreen
import com.jurnalcore.ui.screens.SettingsScreen
import com.jurnalcore.ui.theme.JurnalCoreTheme

private data class NavTab(val label: String, val icon: ImageVector)

@Composable
fun JurnalCoreRoot(container: AppContainer) {
    val settings by container.settings.state.collectAsState()
    val papers by container.papers.papers.collectAsState()
    val activePaperId by container.activePaperId.collectAsState()
    val exportState by container.exporter.state.collectAsState()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    val tabs = listOf(
        NavTab("Pustaka", Icons.AutoMirrored.Filled.MenuBook),
        NavTab("Matriks", Icons.Default.TableChart),
        NavTab("PRISMA", Icons.Default.AccountTree),
        NavTab("Sitasi", Icons.Default.FormatQuote),
        NavTab("Pengaturan", Icons.Default.Settings)
    )

    JurnalCoreTheme(mode = settings.themeMode) {
        val activePaper = activePaperId?.let { id -> papers.firstOrNull { it.id == id } }
        if (activePaper != null) {
            BackHandler { container.activePaperId.value = null }
            PaperDetailScreen(
                paper = activePaper,
                container = container,
                onBack = { container.activePaperId.value = null }
            )
        } else {
            Scaffold(
                bottomBar = {
                    NavigationBar {
                        tabs.forEachIndexed { index, tab ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    ExportResultBanner(
                        state = exportState,
                        controller = container.exporter,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        when (selectedTab) {
                            0 -> LibraryScreen(container = container)
                            1 -> MatrixSynthesisScreen(container = container)
                            2 -> PrismaScreen(container = container)
                            3 -> CitationScreen(container = container)
                            4 -> SettingsScreen(container = container)
                        }
                    }
                }
            }
        }
    }
}
