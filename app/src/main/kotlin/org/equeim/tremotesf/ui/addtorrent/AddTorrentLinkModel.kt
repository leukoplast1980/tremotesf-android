// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.ui.addtorrent

import android.app.Application
import android.content.ClipboardManager
import android.net.Uri
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.equeim.tremotesf.BuildConfig
import org.equeim.tremotesf.R
import org.equeim.tremotesf.rpc.GlobalRpcClient
import org.equeim.tremotesf.rpc.RpcRequestError
import org.equeim.tremotesf.rpc.requests.addTorrentLink
import org.equeim.tremotesf.rpc.requests.checkIfTorrentsExist
import org.equeim.tremotesf.torrentfile.MagnetLink
import org.equeim.tremotesf.torrentfile.parseMagnetLink
import org.equeim.tremotesf.ui.Settings
import timber.log.Timber
import java.util.concurrent.atomic.AtomicReference

@OptIn(SavedStateHandleSaveableApi::class)
class AddTorrentLinkModel(
    private val initialUris: List<Uri>,
    savedStateHandle: SavedStateHandle,
    application: Application
) :
    BaseAddTorrentModel(savedStateHandle, application), DragAndDropTarget {

    val torrentLinksText by savedStateHandle.saveable<MutableState<String>> { mutableStateOf("") }

    private val _addTorrentState by savedStateHandle.saveable<MutableState<AddTorrentState?>> { mutableStateOf(null) }
    val addTorrentState: State<AddTorrentState?> by ::_addTorrentState

    val showExistingTorrentsMessage: MutableState<ExistingTorrentsMessage?> = mutableStateOf(null)

    private var checkingIfTorrentsExistForInitialLinks: Boolean by savedStateHandle.saveable { mutableStateOf(false) }
    private val checkingIfTorrentsExistForInitialLinksJob = AtomicReference<Job>(null)

    init {
        // Restart coroutines after restoring state
        when {
            _addTorrentState.value is AddTorrentState.CheckingIfTorrentExists -> addTorrent()
            checkingIfTorrentsExistForInitialLinks -> checkIfTorrentsExistForInitialLinks()
        }
    }

    override suspend fun setInitialState(torrentsDownloadDirectories: Set<String>) {
        if (!alreadySetInitialState) {
            torrentLinksText.value = getInitialTorrentLinks().joinToString("\n")
            checkIfTorrentsExistForInitialLinks()
        }
        super.setInitialState(torrentsDownloadDirectories)
    }

    private suspend fun getInitialTorrentLinks(): List<Uri> {
        if (initialUris.isNotEmpty()) return initialUris
        if (!Settings.fillTorrentLinkFromClipboard.get()) {
            Timber.d("Filling torrent link from clipboard is disabled")
            return emptyList()
        }
        Timber.d("Filling torrent link from clipboard")
        val clipboardManager = getApplication<Application>().getSystemService<ClipboardManager>()
        if (clipboardManager == null) {
            Timber.e("ClipboardManager is null")
            return emptyList()
        }
        if (!clipboardManager.hasPrimaryClip()) {
            Timber.d("Clipboard is empty")
            return emptyList()
        }
        if (!TORRENT_LINK_MIME_TYPES.any { clipboardManager.primaryClipDescription?.hasMimeType(it) == true }) {
            Timber.d("Clipboard content has unsupported MIME type")
            return emptyList()
        }
        return clipboardManager
            .primaryClip
            ?.also {
                Timber.d("primaryClip = $it")
            }
            ?.getTorrentUris(getApplication())
            ?.mapNotNull { it.takeIf { it.type == TorrentUri.Type.Link }?.uri }
            .orEmpty()
            .also {
                if (BuildConfig.DEBUG) {
                    Timber.d("Torrent links from clipboard: $it")
                }
            }
    }

    fun addTorrent() {
        Timber.d("addTorrent() called")
        viewModelScope.launch {
            saveAddTorrentParameters()

            checkingIfTorrentsExistForInitialLinksJob.get()?.cancel()
            showExistingTorrentsMessage.value = null

            _addTorrentState.value = AddTorrentState.CheckingIfTorrentExists
            val links = extractTorrentLinksFromText()
            val existingTorrents = getExistingTorrents(links.parseMagnetLinks())
            addTorrentLinks(links - existingTorrents.keys.links())
            _addTorrentState.value = AddTorrentState.Finished(
                if (existingTorrents.isNotEmpty()) {
                    ExistingTorrentsMessage(existingTorrents.values.toList())
                } else {
                    null
                }
            )
        }
    }

    private fun addTorrentLinks(links: Set<String>) {
        for (link in links) {
            GlobalRpcClient.performBackgroundRpcRequest(R.string.add_torrent_error) {
                addTorrentLink(
                    url = link,
                    downloadDirectory = downloadDirectory.value,
                    start = startAddedTorrents.value
                )
            }
        }
    }

    private fun checkIfTorrentsExistForInitialLinks() {
        Timber.d("checkIfTorrentsExistForInitialLinks() called")
        if (checkingIfTorrentsExistForInitialLinksJob.get() != null) {
            return
        }
        viewModelScope.launch {
            val existingTorrents = getExistingTorrents(extractTorrentLinksFromText().parseMagnetLinks())
            if (existingTorrents.isEmpty()) {
                return@launch
            }
            val message = ExistingTorrentsMessage(existingTorrents.values.toList())
            val newText = removeTorrentLinksForExistingTorrents(existingTorrents.keys)
            if (newText.isBlank()) {
                _addTorrentState.value = AddTorrentState.Finished(message)
            } else {
                _addTorrentState.value = null
                torrentLinksText.value = newText
                showExistingTorrentsMessage.value = message
            }
        }.also { job ->
            if (job.isActive) {
                checkingIfTorrentsExistForInitialLinksJob.set(job)
                checkingIfTorrentsExistForInitialLinks = true
                job.invokeOnCompletion {
                    checkingIfTorrentsExistForInitialLinksJob.compareAndSet(job, null)
                    checkingIfTorrentsExistForInitialLinks = false
                }
            }
        }
    }

    private suspend fun getExistingTorrents(magnetLinks: List<MagnetLink>): Map<MagnetLink, String> {
        if (magnetLinks.isEmpty()) return emptyMap()
        val existingTorrents = try {
            GlobalRpcClient.checkIfTorrentsExist(magnetLinks.map { it.infoHashV1 })
        } catch (e: RpcRequestError) {
            Timber.e(e, "Failed to check whether torrents exist")
            return emptyMap()
        }
        Timber.d("Existing torrents:\n ${existingTorrents.joinToString("\n ")}")
        if (existingTorrents.isEmpty()) return emptyMap()
        val magnetLinksToNames = mutableMapOf<MagnetLink, String>()
        for (torrent in existingTorrents) {
            magnetLinks.find { it.infoHashV1 == torrent.hashString }?.let {
                magnetLinksToNames.put(it, torrent.name)
            }
        }
        return magnetLinksToNames
    }

    fun shouldStartDragAndDrop(event: DragAndDropEvent): Boolean {
        val mimeTypes = event.mimeTypes()
        Timber.i("Drag start event mime types = $mimeTypes")
        return TORRENT_LINK_MIME_TYPES.any(mimeTypes::contains)
    }

    override fun onDrop(event: DragAndDropEvent): Boolean {
        val clipData = event.toAndroidDragEvent().clipData
        val torrentLinks = clipData.getTorrentUris(getApplication())
            .mapNotNull { it.takeIf { it.type == TorrentUri.Type.Link }?.uri }
        if (torrentLinks.isNotEmpty()) {
            this.torrentLinksText.value = torrentLinks.joinToString("\n")
            return true
        }
        return false
    }

    private fun extractTorrentLinksFromText(): Set<String> = torrentLinksText.value.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toSet()
        .also {
            Timber.d("Torrents links in text:\n ${it.joinToString("\n ")}")
        }

    private fun removeTorrentLinksForExistingTorrents(existingTorrentsMagnetLinks: Iterable<MagnetLink>): String {
        val text = StringBuilder(torrentLinksText.value)
        for (magnetLink in existingTorrentsMagnetLinks) {
            val link = magnetLink.uri.toString()
            val index = text.indexOf(link)
            if (index != -1) {
                Timber.d("Removing link $link from text")
                text.delete(index, index + link.length)
                if (text.length > index && text[index] == '\n') {
                    text.deleteCharAt(index)
                }
            }
        }
        return text.toString().also {
            Timber.d("New text: $it")
        }
    }

    private companion object {
        private fun Set<String>.parseMagnetLinks(): List<MagnetLink> = mapNotNull {
            try {
                parseMagnetLink(it.toUri())
            } catch (e: IllegalArgumentException) {
                Timber.d(e, "Failed to parse '$it' as a magnet link")
                null
            }
        }.also {
            Timber.d("Magnet links from text:\n ${it.joinToString("\n ")}")
        }

        private fun Set<MagnetLink>.links(): Set<String> = mapTo(mutableSetOf()) { it.uri.toString() }
    }
}
