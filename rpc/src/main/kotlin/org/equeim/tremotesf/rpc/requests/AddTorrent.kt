// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc.requests

import android.os.ParcelFileDescriptor
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.equeim.tremotesf.rpc.RpcClient
import org.equeim.tremotesf.rpc.RpcRequestError
import org.equeim.tremotesf.rpc.normalizePath
import org.equeim.tremotesf.rpc.requests.torrentproperties.TorrentFile
import java.io.FileInputStream
import kotlin.time.Duration.Companion.minutes

/**
 * @param downloadDirectory Empty string means server's default directory
 * @param wantedFiles Null means all files
 * @throws RpcRequestError
 */
suspend fun RpcClient.addTorrentFile(
    torrentFile: ParcelFileDescriptor,
    downloadDirectory: String,
    wantedFiles: List<Int>?,
    start: Boolean,
) {
    torrentFile.use {
        addTorrent(TorrentFileRequestBody(it), isUrl = false, downloadDirectory, wantedFiles, start)
    }
}

/**
 * Doesn't return until server receives torrent's metadata from peers, which may take a while for magnet links
 * @param downloadDirectory Empty string means server's default directory
 * @throws RpcRequestError
 */
suspend fun RpcClient.addTorrentLink(url: String, downloadDirectory: String, start: Boolean) =
    addTorrent(url.toRequestBody(), isUrl = true, downloadDirectory, wantedFiles = null, start)

private suspend fun RpcClient.addTorrent(
    body: RequestBody,
    isUrl: Boolean,
    downloadDirectory: String,
    wantedFiles: List<Int>?,
    start: Boolean,
) {
    val query = buildMap {
        put("is_url", isUrl.toString())
        // Same as rqbit's web UI: use existing files, they will be checked
        put("overwrite", "true")
        if (wantedFiles != null) {
            put("only_files", wantedFiles.joinToString(","))
        }
        val directory = downloadDirectory.normalizePath()
        if (directory.isNotEmpty()) {
            // When directory is specified explicitly rqbit doesn't create subdirectory for torrents with multiple files
            val torrent = performRequest<AddTorrentResponse>(
                "torrents",
                query = mapOf("is_url" to isUrl.toString(), "list_only" to "true"),
                body = body,
                timeout = ADD_TORRENT_TIMEOUT
            ).body.torrent
            put(
                "output_folder",
                if (torrent.files.size > 1) "${directory.removeSuffix("/")}/${torrent.name ?: torrent.infoHash}" else directory
            )
        }
    }
    val torrent = performRequest<AddTorrentResponse>("torrents", query, body, ADD_TORRENT_TIMEOUT).body.torrent
    if (!start) {
        pauseTorrentAfterAdding(torrent.infoHash)
    }
}

private suspend fun RpcClient.pauseTorrentAfterAdding(infoHash: String) {
    val torrent = getTorrentsList().find { it.hashString == infoHash } ?: return
    if (torrent.status != TorrentStatus.Paused) {
        performTorrentAction(infoHash, "pause")
    }
}

private class TorrentFileRequestBody(private val torrentFile: ParcelFileDescriptor) : RequestBody() {
    override fun contentType() = TORRENT_MEDIA_TYPE
    override fun contentLength(): Long = torrentFile.statSize
    override fun writeTo(sink: BufferedSink) {
        // Don't close stream since it will also close file descriptor, and this can be called more than once
        val input = FileInputStream(torrentFile.fileDescriptor)
        input.channel.position(0)
        sink.writeAll(input.source())
    }
}

@Serializable
private data class AddTorrentResponse(
    @SerialName("details")
    val torrent: Details,
) {
    @Serializable
    data class Details(
        @SerialName("info_hash")
        val infoHash: String,
        @SerialName("name")
        val name: String?,
        @SerialName("files")
        val files: List<TorrentFile>,
    )
}

// The same as rqbit's own timeout
private val ADD_TORRENT_TIMEOUT = 10.minutes
private val TORRENT_MEDIA_TYPE = "application/x-bittorrent".toMediaType()
