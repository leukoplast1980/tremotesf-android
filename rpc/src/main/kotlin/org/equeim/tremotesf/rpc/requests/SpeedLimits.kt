// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc.requests

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.RequestBody.Companion.toRequestBody
import org.equeim.tremotesf.rpc.RpcClient
import org.equeim.tremotesf.rpc.RpcRequestError

/**
 * Null means that speed is not limited
 */
@Serializable
data class SpeedLimits(
    @SerialName("download_bps")
    val download: TransferRate?,
    @SerialName("upload_bps")
    val upload: TransferRate?,
) {
    companion object {
        /** rqbit stores limits as unsigned 32-bit integers */
        val MAX_LIMIT = TransferRate.fromBytesPerSecond(UInt.MAX_VALUE.toLong())
    }
}

/**
 * @throws RpcRequestError
 */
suspend fun RpcClient.getSpeedLimits(): SpeedLimits = performRequest<SpeedLimits>("torrents/limits").body

/**
 * @throws RpcRequestError
 */
suspend fun RpcClient.setSpeedLimits(limits: SpeedLimits) {
    performRequest<Unit>("torrents/limits", body = Json.encodeToString(limits).toRequestBody(JSON_MEDIA_TYPE))
}
