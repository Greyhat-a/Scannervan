package com.scannervan.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scannervan.app.data.AppSettings
import com.scannervan.app.data.ScanLogger
import com.scannervan.app.data.SessionRepository
import com.scannervan.app.data.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    settingsRepo: SettingsRepository,
    private val sessions: SessionRepository,
    @Suppress("unused") private val logger: ScanLogger,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepo.state

    init {
        if (!startupDone) {
            startupDone = true
            viewModelScope.launch {
                try {
                    sessions.closeOrphans()
                    sessions.purgeOlderThanDays(settingsRepo.current.retentionDays, System.currentTimeMillis())
                } catch (_: Exception) {
                    // Housekeeping only; the app works without it.
                }
            }
        }
    }

    private companion object {
        @Volatile var startupDone = false
    }
}
