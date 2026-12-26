// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.ui.torrentproperties

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.equeim.tremotesf.R
import org.equeim.tremotesf.common.hasSubscribersDebounced
import org.equeim.tremotesf.rpc.GlobalRpcClient
import org.equeim.tremotesf.rpc.RpcClient
import org.equeim.tremotesf.rpc.RpcRequestError
import org.equeim.tremotesf.rpc.RpcRequestState
import org.equeim.tremotesf.rpc.performPeriodicRequest
import org.equeim.tremotesf.rpc.performPeriodicRequestIntoStateFlow
import org.equeim.tremotesf.rpc.requests.removeTorrents
import org.equeim.tremotesf.rpc.requests.startTorrents
import org.equeim.tremotesf.rpc.requests.pauseTorrents
import org.equeim.tremotesf.rpc.requests.torrentproperties.Peer
import org.equeim.tremotesf.rpc.requests.torrentproperties.TorrentDetails
import org.equeim.tremotesf.rpc.requests.torrentproperties.getTorrentDetails
import org.equeim.tremotesf.rpc.requests.torrentproperties.getTorrentFiles
import org.equeim.tremotesf.rpc.requests.torrentproperties.getTorrentPeers
import org.equeim.tremotesf.ui.Settings
import org.equeim.tremotesf.ui.utils.localeChangedEvents
import timber.log.Timber

class TorrentPropertiesScreenViewModel(
    val torrentHashString: String,
    application: Application,
    private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {
    private val detailsRefreshRequests =
        MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val torrentDetails: StateFlow<RpcRequestState<TorrentDetails>> =
        GlobalRpcClient.performPeriodicRequestIntoStateFlow(viewModelScope, detailsRefreshRequests) {
            getTorrentDetails(torrentHashString)
        }

    val quickReturnEnabled: StateFlow<Boolean> =
        Settings.quickReturn.flow().stateIn(viewModelScope, SharingStarted.Eagerly, false)

    var shouldNavigateUp: Boolean by mutableStateOf(false)
        private set

    val torrentOperations: TorrentOperations = object : TorrentOperations {
        val details: TorrentDetails? get() = (torrentDetails.value as? RpcRequestState.Loaded)?.response

        override fun start() {
            performRequestAndRefresh(
                R.string.torrents_start_error,
                detailsRefreshRequests
            ) { startTorrents(setOf(it.id)) }
        }

        override fun pause() {
            performRequestAndRefresh(
                R.string.torrents_pause_error,
                detailsRefreshRequests
            ) { pauseTorrents(setOf(it.id)) }
        }

        override fun remove(deleteFiles: Boolean) {
            performRequest(R.string.torrents_remove_error) { removeTorrents(listOf(it.hashString), deleteFiles) }
            shouldNavigateUp = true
        }

        private fun performRequest(
            @StringRes errorContext: Int,
            block: suspend RpcClient.(details: TorrentDetails) -> Unit
        ) {
            val details = this.details
            if (details == null) {
                Timber.e("performRequest: torrent details are not loaded")
                return
            }
            GlobalRpcClient.performBackgroundRpcRequest(errorContext) { block(details) }
        }

        private fun performRequestAndRefresh(
            @StringRes errorContext: Int,
            refreshRequests: MutableSharedFlow<Unit>,
            block: suspend RpcClient.(details: TorrentDetails) -> Unit
        ) {
            val details = this.details
            if (details == null) {
                Timber.e("performRequestAndRefresh: torrent details are not loaded")
                return
            }
            viewModelScope.launch {
                val ok = GlobalRpcClient.awaitBackgroundRpcRequest(errorContext) { block(details) }
                if (ok) refreshRequests.emit(Unit)
            }
        }
    }

    val filesTree = RpcTorrentFilesTree(
        torrentHashString = torrentHashString,
        parentScope = viewModelScope,
        localeChangedEvents = application.localeChangedEvents()
    )

    sealed interface FilesTreeState {
        data object Loading : FilesTreeState
        data class Loaded(val torrentHasFiles: Boolean) : FilesTreeState
        data class Error(val error: RpcRequestError) : FilesTreeState
    }

    val filesTreeState: StateFlow<FilesTreeState>
        field = MutableStateFlow<FilesTreeState>(FilesTreeState.Loading)

    val peers: StateFlow<RpcRequestState<List<Peer>>> =
        GlobalRpcClient.performPeriodicRequestIntoStateFlow(viewModelScope) { getTorrentPeers(torrentHashString) }

    init {
        viewModelScope.launch {
            filesTreeState.hasSubscribersDebounced().collectLatest { hasSubscribers ->
                if (!hasSubscribers) return@collectLatest
                GlobalRpcClient.performPeriodicRequest {
                    getTorrentFiles(torrentHashString)
                }.collect { requestState ->
                    when (requestState) {
                        is RpcRequestState.Loading -> {
                            if (filesTreeState.value is FilesTreeState.Error) {
                                filesTreeState.value = FilesTreeState.Loading
                            }
                        }

                        is RpcRequestState.Loaded -> {
                            val files = requestState.response
                            when (val state = filesTreeState.value) {
                                is FilesTreeState.Loading, is FilesTreeState.Error -> {
                                    if (!files.files.isEmpty()) {
                                        filesTree.createTree(
                                            rpcFiles = files,
                                            savedStateHandle = savedStateHandle
                                        )
                                        filesTreeState.value = FilesTreeState.Loaded(torrentHasFiles = true)
                                    } else {
                                        filesTreeState.value = FilesTreeState.Loaded(torrentHasFiles = false)
                                    }
                                }

                                is FilesTreeState.Loaded -> {
                                    if (!state.torrentHasFiles && !files.files.isEmpty()) {
                                        filesTreeState.value = FilesTreeState.Loading
                                        filesTree.createTree(files, savedStateHandle)
                                    } else {
                                        filesTree.updateTree(files)
                                    }
                                }
                            }
                        }

                        is RpcRequestState.Error -> {
                            filesTreeState.value = FilesTreeState.Error(requestState.error)
                            filesTree.reset()
                        }
                    }
                }
            }
        }
    }

}

interface TorrentOperations {
    fun start()
    fun pause()
    fun remove(deleteFiles: Boolean)
}
