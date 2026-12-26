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
import java.net.HttpURLConnection

@Immutable
data class Peer(
    val address: String,
    val client: String,
    val downloaded: FileSize,
    val uploaded: FileSize,
)

/**
 * @throws RpcRequestError
 */
suspend fun RpcClient.getTorrentPeers(hashString: String): List<Peer> = try {
    performRequest<PeersResponse>("torrents/$hashString/peer_stats").body.peers.map { (address, peer) ->
        Peer(
            address = address,
            client = peer.clientName.orEmpty(),
            downloaded = peer.counters.fetchedBytes,
            uploaded = peer.counters.uploadedBytes
        )
    }
} catch (e: RpcRequestError.UnsuccessfulHttpStatusCode) {
    // rqbit returns this error when torrent is paused or being checked
    if (e.response.code == HttpURLConnection.HTTP_PRECON_FAILED) emptyList() else throw e
}

@Serializable
private data class PeersResponse(
    @SerialName("peers")
    val peers: Map<String, RawPeer>,
) {
    @Serializable
    data class RawPeer(
        @SerialName("client_name")
        val clientName: String? = null,
        @SerialName("counters")
        val counters: Counters,
    )

    @Serializable
    data class Counters(
        @SerialName("fetched_bytes")
        val fetchedBytes: FileSize,
        @SerialName("uploaded_bytes")
        val uploadedBytes: FileSize,
    )
}
