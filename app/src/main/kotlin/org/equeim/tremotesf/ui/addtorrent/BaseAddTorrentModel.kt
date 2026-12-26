// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.ui.addtorrent

import android.app.Application
import androidx.annotation.CallSuper
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.serialization.saved
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.equeim.tremotesf.common.AlphanumericComparator
import org.equeim.tremotesf.rpc.GlobalRpcClient
import org.equeim.tremotesf.rpc.GlobalServers
import org.equeim.tremotesf.rpc.RpcRequestState
import org.equeim.tremotesf.rpc.normalizePath
import org.equeim.tremotesf.rpc.performRecoveringRequestIntoStateFlow
import org.equeim.tremotesf.rpc.requests.getTorrentsList
import org.equeim.tremotesf.ui.Settings
import org.equeim.tremotesf.ui.components.DownloadDirectoryItem
import org.equeim.tremotesf.ui.components.getInitialAllDownloadDirectories
import org.equeim.tremotesf.ui.components.updateAllDownloadDirectories
import org.equeim.tremotesf.ui.utils.SnapshotStateListSaver
import org.equeim.tremotesf.ui.utils.localeChangedEvents
import java.util.Locale

@OptIn(SavedStateHandleSaveableApi::class)
abstract class BaseAddTorrentModel(
    savedStateHandle: SavedStateHandle,
    application: Application
) : AndroidViewModel(application) {
    val initialRpcInputs: StateFlow<RpcRequestState<Any>> =
        GlobalRpcClient.performRecoveringRequestIntoStateFlow(viewModelScope) {
            setInitialState(torrentsDownloadDirectories = getTorrentsList().mapTo(mutableSetOf()) { it.downloadDirectory })
        }

    val downloadDirectory by savedStateHandle.saveable<MutableState<String>> { mutableStateOf("") }
    val allDownloadDirectories by savedStateHandle.saveable<SnapshotStateList<DownloadDirectoryItem>>(
        saver = SnapshotStateListSaver()
    ) { SnapshotStateList() }

    val startAddedTorrents by savedStateHandle.saveable<MutableState<Boolean>> { mutableStateOf(false) }

    protected var alreadySetInitialState: Boolean by savedStateHandle.saved { false }

    private var comparator = AlphanumericComparator(Locale.getDefault())

    init {
        viewModelScope.launch {
            application.localeChangedEvents().collect {
                comparator = AlphanumericComparator(it)
                if (alreadySetInitialState) {
                    allDownloadDirectories.sortWith(compareBy(comparator, DownloadDirectoryItem::directory))
                }
            }
        }
    }

    @CallSuper
    protected open suspend fun setInitialState(torrentsDownloadDirectories: Set<String>) {
        if (!alreadySetInitialState) {
            downloadDirectory.value = getInitialDownloadDirectory()
            allDownloadDirectories.addAll(
                getInitialAllDownloadDirectories(
                    torrentsDownloadDirectories = torrentsDownloadDirectories,
                    comparator = comparator
                )
            )
            startAddedTorrents.value = getInitialStartAfterAdding()
        } else {
            val updated = updateAllDownloadDirectories(
                restoredAllDownloadDirectories = allDownloadDirectories,
                torrentsDownloadDirectories = torrentsDownloadDirectories,
                comparator = comparator
            )
            allDownloadDirectories.clear()
            allDownloadDirectories.addAll(updated)
        }
        alreadySetInitialState = true
    }

    // Empty string means server's default directory
    private suspend fun getInitialDownloadDirectory(): String =
        if (Settings.rememberAddTorrentParameters.get()) {
            GlobalServers.serversState.value.currentServer?.lastDownloadDirectory.orEmpty()
        } else {
            ""
        }

    private suspend fun getInitialStartAfterAdding(): Boolean =
        !Settings.rememberAddTorrentParameters.get() ||
                Settings.lastAddTorrentStartAfterAdding.get() != Settings.StartTorrentAfterAdding.DontStart

    protected fun saveAddTorrentParameters() {
        saveLastDownloadDirectories()
        @OptIn(DelicateCoroutinesApi::class)
        GlobalScope.launch {
            Settings.lastAddTorrentStartAfterAdding.set(
                if (startAddedTorrents.value) {
                    Settings.StartTorrentAfterAdding.Start
                } else {
                    Settings.StartTorrentAfterAdding.DontStart
                }
            )
        }
    }

    private fun saveLastDownloadDirectories() {
        val directories = allDownloadDirectories.mapTo(ArrayList(allDownloadDirectories.size + 1)) {
            it.directory.normalizePath()
        }
        val normalizedDownloadDirectory = downloadDirectory.value.normalizePath()
        if (normalizedDownloadDirectory.isNotEmpty() && !directories.contains(normalizedDownloadDirectory)) {
            directories.add(normalizedDownloadDirectory)
        }
        val currentServer = GlobalServers.serversState.value.currentServer
        if (currentServer != null &&
            (currentServer.lastDownloadDirectories != directories
                    || currentServer.lastDownloadDirectory != normalizedDownloadDirectory)
        ) {
            GlobalServers.addOrReplaceServer(
                currentServer.copy(
                    lastDownloadDirectories = directories,
                    lastDownloadDirectory = normalizedDownloadDirectory
                )
            )
        }
    }
}
