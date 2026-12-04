package com.smarttoolspro.app.features.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smarttoolspro.app.SmartToolsApp
import com.smarttoolspro.app.core.data.AppSettings
import com.smarttoolspro.app.core.data.AppThemeMode
import com.smarttoolspro.app.core.data.FavoriteToolEntity
import com.smarttoolspro.app.core.data.ToolHistoryEntity
import com.smarttoolspro.app.core.domain.ToolItem
import com.smarttoolspro.app.core.domain.ToolRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SmartToolsApp
    private val favoriteDao = app.database.favoriteDao()
    private val historyDao = app.database.historyDao()
    private val settingsRepo = app.settingsRepository

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val favoriteIds: StateFlow<Set<String>> = favoriteDao.observeFavoriteIds()
        .combine(MutableStateFlow(Unit)) { list, _ -> list.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val recentToolIds: StateFlow<List<String>> = historyDao.observeRecentToolIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val historyEntries: StateFlow<List<ToolHistoryEntity>> = historyDao.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredTools: StateFlow<List<ToolItem>> = _searchQuery
        .combine(MutableStateFlow(ToolRegistry.allTools)) { query, all ->
            if (query.isBlank()) all
            else all.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.subtitle.contains(query, ignoreCase = true) ||
                    it.category.title.contains(query, ignoreCase = true)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ToolRegistry.allTools)

    fun updateSearch(query: String) {
        _searchQuery.value = query
    }

    fun toggleFavorite(toolId: String) {
        viewModelScope.launch {
            if (favoriteDao.isFavorite(toolId)) {
                favoriteDao.removeFavorite(toolId)
            } else {
                favoriteDao.addFavorite(FavoriteToolEntity(toolId))
            }
        }
    }

    fun recordToolOpened(tool: ToolItem, details: String = "Opened tool") {
        viewModelScope.launch {
            historyDao.insert(
                ToolHistoryEntity(
                    toolId = tool.id,
                    title = tool.title,
                    details = details
                )
            )
        }
    }

    fun recordToolAction(tool: ToolItem, details: String, outputUri: String? = null) {
        viewModelScope.launch {
            historyDao.insert(
                ToolHistoryEntity(
                    toolId = tool.id,
                    title = tool.title,
                    outputUri = outputUri,
                    details = details
                )
            )
        }
    }

    fun deleteHistory(id: Long) {
        viewModelScope.launch { historyDao.deleteById(id) }
    }

    fun clearHistory() {
        viewModelScope.launch { historyDao.clearAll() }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }

    fun setImageQuality(quality: Int) {
        viewModelScope.launch { settingsRepo.setImageQuality(quality) }
    }

    fun setAutoSaveNotes(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoSaveNotes(enabled) }
    }
}
