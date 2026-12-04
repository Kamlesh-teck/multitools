package com.smarttoolspro.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smarttoolspro.app.core.data.ToolHistoryEntity
import com.smarttoolspro.app.core.domain.ToolCategory
import com.smarttoolspro.app.core.domain.ToolItem
import com.smarttoolspro.app.core.ui.SmartToolsTheme
import com.smarttoolspro.app.features.files.FileToolHost
import com.smarttoolspro.app.features.home.CategoryToolsScreen
import com.smarttoolspro.app.features.home.FavoritesScreen
import com.smarttoolspro.app.features.home.HistoryScreen
import com.smarttoolspro.app.features.home.HomeDashboardScreen
import com.smarttoolspro.app.features.home.MainViewModel
import com.smarttoolspro.app.features.home.SettingsScreen
import com.smarttoolspro.app.features.image.ImageToolHost
import com.smarttoolspro.app.features.pdf.PdfToolHost
import com.smarttoolspro.app.features.scanner.ScannerToolHost
import com.smarttoolspro.app.features.text.TextToolHost

private enum class BottomTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    CATEGORIES("Categories", Icons.Rounded.GridView),
    FAVORITES("Favorites", Icons.Rounded.Star),
    HISTORY("History", Icons.Rounded.History),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MainViewModel = viewModel()
            val settings by vm.settings.collectAsState()
            val searchQuery by vm.searchQuery.collectAsState()
            val filteredTools by vm.filteredTools.collectAsState()
            val favoriteIds by vm.favoriteIds.collectAsState()
            val recentToolIds by vm.recentToolIds.collectAsState()
            val historyEntries by vm.historyEntries.collectAsState()

            var currentTab by remember { mutableStateOf(BottomTab.HOME) }
            var selectedCategory by remember { mutableStateOf(ToolCategory.PDF) }
            var activeTool by remember { mutableStateOf<ToolItem?>(null) }

            BackHandler(enabled = activeTool != null) {
                activeTool = null
            }

            SmartToolsTheme(themeMode = settings.themeMode) {
                Scaffold(
                    topBar = {
                        @OptIn(ExperimentalMaterial3Api::class)
                        TopAppBar(
                            title = { Text(activeTool?.title ?: "Smart Tools Pro") },
                            navigationIcon = {
                                if (activeTool != null) {
                                    IconButton(onClick = { activeTool = null }) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = "Back"
                                        )
                                    }
                                }
                            }
                        )
                    },
                    bottomBar = {
                        if (activeTool == null) {
                            NavigationBar {
                                BottomTab.entries.forEach { tab ->
                                    NavigationBarItem(
                                        selected = currentTab == tab,
                                        onClick = { currentTab = tab },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        val tool = activeTool
                        if (tool != null) {
                            ToolModuleHost(
                                tool = tool,
                                defaultQuality = settings.defaultImageQuality,
                                autoSaveEnabled = settings.autoSaveNotes,
                                historyEntries = historyEntries,
                                onRecordHistory = { details, outputUri ->
                                    vm.recordToolAction(tool, details, outputUri)
                                }
                            )
                        } else {
                            when (currentTab) {
                                BottomTab.HOME -> HomeDashboardScreen(
                                    searchQuery = searchQuery,
                                    onSearchChange = vm::updateSearch,
                                    filteredTools = filteredTools,
                                    favoriteIds = favoriteIds,
                                    recentToolIds = recentToolIds,
                                    onToolClick = {
                                        vm.recordToolOpened(it)
                                        activeTool = it
                                    },
                                    onCategoryClick = {
                                        selectedCategory = it
                                        currentTab = BottomTab.CATEGORIES
                                    },
                                    onToggleFavorite = vm::toggleFavorite
                                )
                                BottomTab.CATEGORIES -> CategoryToolsScreen(
                                    selectedCategory = selectedCategory,
                                    onSelectCategory = { selectedCategory = it },
                                    favoriteIds = favoriteIds,
                                    onToolClick = {
                                        vm.recordToolOpened(it)
                                        activeTool = it
                                    },
                                    onToggleFavorite = vm::toggleFavorite
                                )
                                BottomTab.FAVORITES -> FavoritesScreen(
                                    favoriteIds = favoriteIds,
                                    onToolClick = {
                                        vm.recordToolOpened(it)
                                        activeTool = it
                                    },
                                    onToggleFavorite = vm::toggleFavorite
                                )
                                BottomTab.HISTORY -> HistoryScreen(
                                    entries = historyEntries,
                                    onToolClick = {
                                        vm.recordToolOpened(it)
                                        activeTool = it
                                    },
                                    onDelete = vm::deleteHistory,
                                    onClearAll = vm::clearHistory
                                )
                                BottomTab.SETTINGS -> SettingsScreen(
                                    settings = settings,
                                    onThemeChange = vm::setThemeMode,
                                    onQualityChange = vm::setImageQuality,
                                    onAutoSaveChange = vm::setAutoSaveNotes
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolModuleHost(
    tool: ToolItem,
    defaultQuality: Int,
    autoSaveEnabled: Boolean,
    historyEntries: List<ToolHistoryEntity>,
    onRecordHistory: (String, String?) -> Unit
) {
    when (tool.category) {
        ToolCategory.PDF -> PdfToolHost(
            tool = tool,
            onRecordHistory = onRecordHistory
        )
        ToolCategory.SCANNER -> ScannerToolHost(
            tool = tool,
            onRecordHistory = onRecordHistory
        )
        ToolCategory.IMAGE -> ImageToolHost(
            tool = tool,
            defaultQuality = defaultQuality,
            onRecordHistory = onRecordHistory
        )
        ToolCategory.TEXT -> TextToolHost(
            tool = tool,
            autoSaveEnabled = autoSaveEnabled,
            onRecordHistory = onRecordHistory
        )
        ToolCategory.FILES -> FileToolHost(
            tool = tool,
            historyEntries = historyEntries,
            onRecordHistory = onRecordHistory
        )
        else -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = null,
                    tint = tool.category.accentColor,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(Modifier.height(16.dp))
                Text(tool.title, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Ready to connect ${tool.category.title} engine.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
