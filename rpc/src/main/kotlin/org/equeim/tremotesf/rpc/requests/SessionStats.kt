// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc.requests

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.equeim.tremotesf.rpc.RpcClient
import org.equeim.tremotesf.rpc.RpcRequestError
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * @return Session stats
 * @throws RpcRequestError
 */
suspend fun RpcClient.getSessionStats(): SessionStats = performRequest<SessionStatsResponse>("stats").body.run {
    SessionStats(
        downloadSpeed = downloadSpeed.toTransferRate(),
        uploadSpeed = uploadSpeed.toTransferRate(),
        downloaded = counters.fetchedBytes,
        uploaded = counters.uploadedBytes,
        active = uptimeSeconds.seconds
    )
}

@Immutable
data class SessionStats(
    val downloadSpeed: TransferRate,
    val uploadSpeed: TransferRate,
    val downloaded: FileSize,
    val uploaded: FileSize,
    val active: Duration,
)

@Serializable
private data class SessionStatsResponse(
    @SerialName("download_speed")
    val downloadSpeed: Speed,
    @SerialName("upload_speed")
    val uploadSpeed: Speed,
    @SerialName("counters")
    val counters: Counters,
    @SerialName("uptime_seconds")
    val uptimeSeconds: Long,
) {
    @Serializable
    data class Counters(
        @SerialName("fetched_bytes")
        val fetchedBytes: FileSize,
        @SerialName("uploaded_bytes")
        val uploadedBytes: FileSize,
    )
}
