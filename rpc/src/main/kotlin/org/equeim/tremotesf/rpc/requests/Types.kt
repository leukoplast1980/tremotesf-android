// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc.requests

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@JvmInline
@Serializable
value class FileSize private constructor(val bytes: Long) {
    companion object {
        fun fromBytes(bytes: Long) = FileSize(bytes)
    }
}

@JvmInline
@Serializable
value class TransferRate private constructor(val bytesPerSecond: Long) {
    val kiloBytesPerSecond: Long get() = bytesPerSecond / 1000

    companion object {
        fun fromBytesPerSecond(bytesPerSecond: Long) = TransferRate(bytesPerSecond)
        fun fromKiloBytesPerSecond(kiloBytesPerSecond: Long) = TransferRate(bytesPerSecond = kiloBytesPerSecond * 1000)
    }
}

enum class TorrentStatus {
    Paused,
    Checking,
    Downloading,
    Seeding
}

@Serializable
internal data class TorrentStats(
    @SerialName("state")
    val state: State,
    @SerialName("file_progress")
    val fileProgress: List<Long>,
    @SerialName("error")
    val error: String?,
    @SerialName("progress_bytes")
    val progressBytes: Long,
    @SerialName("uploaded_bytes")
    val uploadedBytes: Long,
    /** Only includes wanted files */
    @SerialName("total_bytes")
    val totalBytes: Long,
    @SerialName("finished")
    val finished: Boolean,
    /** Null when torrent is not in the [State.Live] state */
    @SerialName("live")
    val live: Live?,
) {
    @Serializable
    enum class State {
        @SerialName("initializing")
        Initializing,

        @SerialName("live")
        Live,

        @SerialName("paused")
        Paused,

        @SerialName("error")
        Error
    }

    @Serializable
    data class Live(
        @SerialName("snapshot")
        val snapshot: Snapshot,
        @SerialName("download_speed")
        val downloadSpeed: Speed,
        @SerialName("upload_speed")
        val uploadSpeed: Speed,
        @SerialName("time_remaining")
        val timeRemaining: TimeRemaining?,
    )

    @Serializable
    data class Snapshot(
        @SerialName("fetched_bytes")
        val fetchedBytes: Long,
        @SerialName("peer_stats")
        val peers: Peers,
    )

    @Serializable
    data class Peers(
        @SerialName("live")
        val live: Int,
        @SerialName("seen")
        val seen: Int,
    )

    @Serializable
    data class TimeRemaining(@SerialName("duration") val duration: SerializedDuration) {
        @Serializable
        data class SerializedDuration(@SerialName("secs") val seconds: Long)
    }

    val status: TorrentStatus
        get() = when (state) {
            State.Initializing -> TorrentStatus.Checking
            State.Live -> if (finished) TorrentStatus.Seeding else TorrentStatus.Downloading
            State.Paused, State.Error -> TorrentStatus.Paused
        }

    val eta: Duration? get() = live?.timeRemaining?.duration?.seconds?.seconds
    val downloadSpeed: TransferRate get() = live?.downloadSpeed.toTransferRate()
    val uploadSpeed: TransferRate get() = live?.uploadSpeed.toTransferRate()
}

@Serializable
internal data class Speed(
    /** This is actually MiB/s */
    @SerialName("mbps")
    val mebiBytesPerSecond: Double,
)

internal fun Speed?.toTransferRate(): TransferRate =
    TransferRate.fromBytesPerSecond(((this?.mebiBytesPerSecond ?: 0.0) * 1024 * 1024).toLong())

internal fun makeMagnetLink(infoHash: String): String = "magnet:?xt=urn:btih:$infoHash"
