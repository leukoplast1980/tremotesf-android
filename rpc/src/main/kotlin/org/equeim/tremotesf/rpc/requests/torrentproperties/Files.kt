// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc.requests.torrentproperties

import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.RequestBody.Companion.toRequestBody
import org.equeim.tremotesf.rpc.RpcClient
import org.equeim.tremotesf.rpc.RpcRequestError
import org.equeim.tremotesf.rpc.requests.FileSize
import org.equeim.tremotesf.rpc.requests.JSON_MEDIA_TYPE

/**
 * @throws RpcRequestError
 */
suspend fun RpcClient.getTorrentFiles(hashString: String): TorrentFiles {
    val details = getRawTorrentDetails(hashString)
    val stats = getTorrentStats(hashString)
    val rootDirectory = if (details.files.size > 1) listOf(details.name ?: details.infoHash) else emptyList()
    return TorrentFiles(details.files.mapIndexed { index, file ->
        TorrentFiles.File(
            pathSegments = rootDirectory + file.pathSegments,
            size = file.size,
            // This list is empty when torrent is being checked
            completedSize = FileSize.fromBytes(stats.fileProgress.getOrElse(index) { 0 }),
            wanted = file.wanted
        )
    })
}

data class TorrentFiles(val files: List<File>) {
    data class File(
        val pathSegments: List<String>,
        val size: FileSize,
        val completedSize: FileSize,
        val wanted: Boolean,
    )
}

/**
 * @throws RpcRequestError
 */
suspend fun RpcClient.setTorrentFilesWanted(hashString: String, fileIndices: List<Int>, wanted: Boolean) {
    wantedFilesMutex.withLock {
        val wantedFiles = getRawTorrentDetails(hashString).files.indices(TorrentFile::wanted).toMutableSet()
        if (wanted) wantedFiles.addAll(fileIndices) else wantedFiles.removeAll(fileIndices.toSet())
        performRequest<Unit>(
            "torrents/$hashString/update_only_files",
            body = Json.encodeToString(UpdateOnlyFilesRequest(wantedFiles.sorted())).toRequestBody(JSON_MEDIA_TYPE)
        )
    }
}

private inline fun <T> List<T>.indices(predicate: (T) -> Boolean): List<Int> = indices.filter { predicate(this[it]) }

@Serializable
private data class UpdateOnlyFilesRequest(
    @SerialName("only_files")
    val wantedFiles: List<Int>,
)
