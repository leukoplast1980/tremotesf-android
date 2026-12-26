// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.ui.torrentproperties

import androidx.annotation.MainThread
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.equeim.tremotesf.BuildConfig
import org.equeim.tremotesf.R
import org.equeim.tremotesf.rpc.GlobalRpcClient
import org.equeim.tremotesf.rpc.requests.torrentproperties.TorrentFiles
import org.equeim.tremotesf.rpc.requests.torrentproperties.setTorrentFilesWanted
import org.equeim.tremotesf.torrentfile.TorrentFilesTree
import org.equeim.tremotesf.torrentfile.buildTorrentFilesTree
import timber.log.Timber
import java.util.Locale

class RpcTorrentFilesTree(
    private val torrentHashString: String,
    parentScope: CoroutineScope,
    localeChangedEvents: Flow<Locale>
) : TorrentFilesTree(parentScope = parentScope, localeChangedEvents = localeChangedEvents) {
    companion object {
        private fun Item.updatedFromIfNeeded(file: TorrentFiles.File): Item? {
            val newCompletedSize = file.completedSize.bytes
            val newWantedState = Item.WantedState.fromBoolean(file.wanted)
            return if (newCompletedSize != completedSize || newWantedState != wantedState) {
                copy(completedSize = newCompletedSize, wantedState = newWantedState)
            } else {
                null
            }
        }
    }

    private var files: List<FileNode> = emptyList()

    val isEmpty: Boolean
        get() = files.isEmpty()

    override fun onSetFilesWanted(ids: List<Int>, wanted: Boolean) {
        GlobalRpcClient.performBackgroundRpcRequest(R.string.set_files_wanted_error) {
            GlobalRpcClient.setTorrentFilesWanted(
                torrentHashString,
                ids,
                wanted
            )
        }
    }

    suspend fun createTree(rpcFiles: TorrentFiles, savedStateHandle: SavedStateHandle) {
        try {
            val coroutineContext = currentCoroutineContext()
            val (rootNode, files) = withContext(dispatcher) {
                buildTorrentFilesTree {
                    for (index in rpcFiles.files.indices) {
                        coroutineContext.ensureActive()

                        val file = rpcFiles.files[index]

                        addFile(
                            fileId = index,
                            path = file.pathSegments,
                            size = file.size.bytes,
                            completedSize = file.completedSize.bytes,
                            wantedState = Item.WantedState.fromBoolean(file.wanted),
                            priority = Item.Priority.Normal
                        )
                    }
                }
            }
            this.files = files
            init(rootNode, savedStateHandle)
        } catch (e: IllegalArgumentException) {
            if (BuildConfig.DEBUG) {
                throw e
            } else {
                Timber.e(e, "Failed to build torrent files tree")
            }
        }
    }

    suspend fun updateTree(rpcFiles: TorrentFiles) = withContext(dispatcher) {
        val files = this@RpcTorrentFilesTree.files
        if (files.size != rpcFiles.files.size) {
            Timber.e("New files have different count")
            return@withContext
        }
        val changedFiles = sequence {
            for (i in files.indices) {
                ensureActive()

                val fileNode = files[i]
                val rpcFile = rpcFiles.files[i]

                val newItem = fileNode.item.updatedFromIfNeeded(rpcFile)
                if (newItem != null) {
                    fileNode.item = newItem
                    yield(fileNode)
                }
            }
        }
        val recalculated = recalculateNodesAndTheirParents(changedFiles)
        if (recalculated.contains(currentNode)) {
            updateItemsWithSorting()
        }
    }

    @MainThread
    override fun reset() {
        super.reset()
        files = emptyList()
    }
}
