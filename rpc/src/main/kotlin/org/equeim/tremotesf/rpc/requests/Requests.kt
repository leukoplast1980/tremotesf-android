// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc.requests

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.Response

internal data class RpcResponse<ResponseBody : Any>(
    val body: ResponseBody,
    val httpResponse: Response,
    val requestHeaders: Headers,
)

@Serializable
internal data class ErrorResponse(
    @SerialName("human_readable")
    val message: String,
)

internal val EMPTY_REQUEST_BODY = RequestBody.EMPTY
internal val JSON_MEDIA_TYPE = "application/json".toMediaType()
