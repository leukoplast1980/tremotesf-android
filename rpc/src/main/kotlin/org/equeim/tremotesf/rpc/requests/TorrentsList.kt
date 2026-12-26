// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc.requests

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.equeim.tremotesf.rpc.RpcClient
import org.equeim.tremotesf.rpc.RpcRequestError
import org.equeim.tremotesf.rpc.normalizePath
import kotlin.time.Duration

/**
 * @throws RpcRequestError
 */
suspend fun RpcClient.getTorrentsList(): List<Torrent> =
    performRequest<TorrentsListResponse>("torrents", query = mapOf("with_stats" to "true"))
        .body.torrents.map { it.toTorrent() }

@Immutable
data class Torrent(
    val id: Int,
    val hashString: String,
    val name: String,
    val status: TorrentStatus,
    val errorString: String?,
    val downloadDirectory: String,
    val percentDone: Double,
    val eta: Duration?,
    val isFinished: Boolean,
    /** Only includes wanted files */
    val sizeWhenDone: FileSize,
    val completedSize: FileSize,
    /** Since the torrent was last started */
    val totalUploaded: FileSize,
    val downloadSpeed: TransferRate,
    val uploadSpeed: TransferRate,
    val peersCount: Int,
) {
    val magnetLink: String get() = makeMagnetLink(hashString)
    val isStalled: Boolean get() = peersCount == 0

    /**
     * rqbit doesn't know whether torrent is finished while it is checking files (which happens on every restart)
     * or after an error
     */
    val isFinishedStateKnown: Boolean get() = status != TorrentStatus.Checking && errorString == null
}

@Serializable
private data class TorrentsListResponse(
    @SerialName("torrents")
    val torrents: List<TorrentsListItem>,
)

@Serializable
private data class TorrentsListItem(
    @SerialName("id")
    val id: Int,
    @SerialName("info_hash")
    val infoHash: String,
    @SerialName("name")
    val name: String?,
    @SerialName("output_folder")
    val outputFolder: String,
    @SerialName("stats")
    val stats: TorrentStats,
) {
    fun toTorrent() = Torrent(
        id = id,
        hashString = infoHash,
        name = name ?: infoHash,
        status = stats.status,
        errorString = stats.error,
        // Torrents with multiple files are downloaded to the subdirectory with torrent's name
        downloadDirectory = outputFolder.normalizePath().removeSuffix("/$name").ifEmpty { "/" },
        percentDone = if (stats.totalBytes > 0) {
            stats.progressBytes.toDouble() / stats.totalBytes.toDouble()
        } else {
            0.0
        },
        eta = stats.eta,
        isFinished = stats.finished,
        sizeWhenDone = FileSize.fromBytes(stats.totalBytes),
        completedSize = FileSize.fromBytes(stats.progressBytes),
        totalUploaded = FileSize.fromBytes(stats.uploadedBytes),
        downloadSpeed = stats.downloadSpeed,
        uploadSpeed = stats.uploadSpeed,
        peersCount = stats.live?.snapshot?.peers?.live ?: 0,
    )
}
