package com.signage.player.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.signage.player.core.config.AppLogger
import com.signage.player.data.remote.SessionRuntimeState
import com.signage.player.domain.model.DeviceSession
import com.signage.player.domain.repository.DeviceConfigRepository
import com.signage.player.domain.repository.PlaylistRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface RootRoute {
    data object Loading : RootRoute
    data object Pairing : RootRoute
    data class Player(val session: DeviceSession) : RootRoute
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val deviceConfigRepository: DeviceConfigRepository,
    private val playlistRepository: PlaylistRepository,
    private val sessionRuntimeState: SessionRuntimeState,
    private val logger: AppLogger,
) : ViewModel() {

    private val _route = MutableStateFlow<RootRoute>(RootRoute.Loading)
    val route: StateFlow<RootRoute> = _route.asStateFlow()

    init {
        viewModelScope.launch {
            deviceConfigRepository.observeSession().collect { session ->
                _route.value = if (session == null) {
                    RootRoute.Pairing
                } else {
                    RootRoute.Player(session)
                }
            }
        }

        viewModelScope.launch {
            sessionRuntimeState.tokenRevokedEvents.collect {
                logger.w(TAG, "SESSION_REVOKED", "Clearing credentials after 401 Unauthorized")
                deviceConfigRepository.clearSession()
                playlistRepository.clearAllManifests()
            }
        }
    }

    private companion object {
        const val TAG = "MainVM"
    }
}

