// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc.requests.torrentproperties

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.equeim.tremotesf.rpc.RpcClient
import org.equeim.tremotesf.rpc.RpcRequestError
import org.equeim.tremotesf.rpc.requests.FileSize
import org.equeim.tremotesf.rpc.requests.RpcResponse
import org.equeim.tremotesf.rpc.requests.TorrentStats
import org.equeim.tremotesf.rpc.requests.TorrentStatus
import org.equeim.tremotesf.rpc.requests.TransferRate
import org.equeim.tremotesf.rpc.requests.makeMagnetLink
import java.net.HttpURLConnection
import kotlin.time.Duration

/**
 * @throws RpcRequestError
 */
suspend fun RpcClient.getTorrentDetails(hashString: String): TorrentDetails {
    val details = getRawTorrentDetails(hashString)
    val stats = getTorrentStats(hashString)
    return TorrentDetails(
        id = details.id,
        hashString = details.infoHash,
        name = details.name ?: details.infoHash,
        status = stats.status,
        location = details.outputFolder,
        eta = stats.eta,
        totalSize = FileSize.fromBytes(details.files.sumOf { it.size.bytes }),
        completedSize = FileSize.fromBytes(stats.progressBytes),
        totalDownloaded = FileSize.fromBytes(stats.live?.snapshot?.fetchedBytes ?: 0),
        totalUploaded = FileSize.fromBytes(stats.uploadedBytes),
        downloadSpeed = stats.downloadSpeed,
        uploadSpeed = stats.uploadSpeed,
        peersCount = stats.live?.snapshot?.peers?.live ?: 0,
    )
}

@Immutable
data class TorrentDetails(
    val id: Int,
    val hashString: String,
    val name: String,
    val status: TorrentStatus,
    val location: String,
    val eta: Duration?,
    val totalSize: FileSize,
    val completedSize: FileSize,
    /** Since the torrent was last started */
    val totalDownloaded: FileSize,
    /** Since the torrent was last started */
    val totalUploaded: FileSize,
    val downloadSpeed: TransferRate,
    val uploadSpeed: TransferRate,
    val peersCount: Int,
) {
    val magnetLink: String get() = makeMagnetLink(hashString)
}

@Serializable
internal data class RawTorrentDetails(
    @SerialName("id")
    val id: Int,
    @SerialName("info_hash")
    val infoHash: String,
    @SerialName("name")
    val name: String?,
    @SerialName("output_folder")
    val outputFolder: String,
    @SerialName("files")
    val files: List<TorrentFile>,
)

@Serializable
internal data class TorrentFile(
    @SerialName("components")
    val pathSegments: List<String>,
    @SerialName("length")
    val size: FileSize,
    @SerialName("included")
    val wanted: Boolean,
)

internal suspend fun RpcClient.getRawTorrentDetails(hashString: String): RawTorrentDetails =
    throwIfTorrentNotFound { performRequest<RawTorrentDetails>("torrents/$hashString") }.body

internal suspend fun RpcClient.getTorrentStats(hashString: String): TorrentStats =
    throwIfTorrentNotFound { performRequest<TorrentStats>("torrents/$hashString/stats/v1") }.body

private inline fun <T : Any> throwIfTorrentNotFound(performRequest: () -> RpcResponse<T>): RpcResponse<T> = try {
    performRequest()
} catch (e: RpcRequestError.UnsuccessfulHttpStatusCode) {
    throw if (e.response.code == HttpURLConnection.HTTP_NOT_FOUND) {
        TorrentNotFound(e.response, e.requestHeaders)
    } else {
        e
    }
}

class TorrentNotFound(
    response: okhttp3.Response,
    requestHeaders: okhttp3.Headers
) : RpcRequestError.RequestSpecificError(
    response = response,
    requestHeaders = requestHeaders,
    message = "Torrent not found"
)
